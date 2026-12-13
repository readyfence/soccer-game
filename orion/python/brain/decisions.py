"""
Decision helpers for ORION.

Builds a compact state key and chooses an action.

Memory rules:
  - Never walk onto a cell already visited unless backtracking out of a dead end.
  - Never walk onto a remembered pit (learned only after a hit — no foresight).
  - If the camera recognizes a landmark already tagged as leading to a dead end,
    do not FORWARD deeper into it (turn / backtrack instead).
  - Backtracking is only allowed when the current cell is a dead end
    (no open unvisited / non-trap options left).
"""

from __future__ import annotations

from .memory import Memory
from .q_learning import ACTIONS, QLearningAgent


def make_state(observation: dict) -> str:
    """
    Turn sensor + pose info into a short key for the Q-table.

    Distance buckets:
      0  -> "0"
      1  -> "1"
      2+ -> "2+"
    """

    def bucket(distance: int) -> str:
        if distance <= 0:
            return "0"
        if distance == 1:
            return "1"
        return "2+"

    level = str(observation.get("level", "default"))
    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    heading = str(observation.get("heading", "N"))
    front = bucket(int(observation.get("front", 0)))
    left = bucket(int(observation.get("left", 0)))
    right = bucket(int(observation.get("right", 0)))
    return f"{level}|{x},{y},{heading},F{front},L{left},R{right}"


def cell_ahead(x: int, y: int, heading: str) -> tuple[int, int]:
    heading = heading.upper()
    if heading == "N":
        return x, y - 1
    if heading == "E":
        return x + 1, y
    if heading == "S":
        return x, y + 1
    if heading == "W":
        return x - 1, y
    return x, y


def _turn_heading(heading: str, turn: str) -> str:
    order = "NESW"
    heading = heading.upper()
    if heading not in order:
        return heading
    idx = order.index(heading)
    if turn == "TURN_LEFT":
        return order[(idx - 1) % 4]
    if turn == "TURN_RIGHT":
        return order[(idx + 1) % 4]
    return heading


def suggest_actions(
    observation: dict,
    visited: set[tuple[int, int]] | None = None,
    *,
    avoid_revisits: bool = True,
    memory: Memory | None = None,
) -> list[str]:
    """
    Candidate actions for this observation.

    - Never FORWARD into a sensed wall (front == 0).
    - Prefer not FORWARD into an already-visited cell.
    - Prefer not FORWARD into a known trap.
    - Only re-allow FORWARD into a visited cell when this cell is a dead end
      (left and right walls, or memory says dead-end) so ORION can backtrack.
    """
    actions: list[str] = ["TURN_LEFT", "TURN_RIGHT"]
    front = int(observation.get("front", 0))
    if front > 0:
        actions.insert(0, "FORWARD")

    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    heading = str(observation.get("heading", "N"))
    left = int(observation.get("left", 0))
    right = int(observation.get("right", 0))
    nx, ny = cell_ahead(x, y, heading)

    visited_set = visited if visited is not None else (memory.visited if memory else set())
    known_traps = memory.known_traps if memory is not None else set()
    at_dead_end = False
    if memory is not None:
        at_dead_end = memory.is_dead_end(x, y)
    # Sensor dead-end: only forward is open (or nothing).
    sensor_dead_end = front > 0 and left <= 0 and right <= 0
    if sensor_dead_end:
        at_dead_end = True
        if memory is not None:
            memory.mark_dead_end(x, y)

    # Camera recognition: standing on a known dead-end landmark → don't go deeper.
    landmark_sig = observation.get("landmark_signature") or observation.get("landmark_sig")
    at_dead_end_landmark = bool(
        memory is not None and memory.is_dead_end_landmark(str(landmark_sig) if landmark_sig else None)
    )

    if "FORWARD" in actions:
        ahead = (nx, ny)
        # Never step into a remembered pit — turn and route around it.
        # (ORION does not see pits ahead of time; only memory after a hit.)
        if ahead in known_traps:
            actions = [a for a in actions if a != "FORWARD"]

        if at_dead_end_landmark and "FORWARD" in actions:
            prev = memory.previous_cell() if memory is not None else None
            # Only allow FORWARD when it is true backtracking out of the spur.
            if prev is None or ahead != prev:
                actions = [a for a in actions if a != "FORWARD"]

        if avoid_revisits and "FORWARD" in actions and ahead in visited_set:
            # Only allow revisit when backtracking out of a dead end.
            prev = memory.previous_cell() if memory is not None else None
            is_backtrack_target = prev is not None and ahead == prev
            if at_dead_end and is_backtrack_target:
                pass  # keep FORWARD for legitimate backtrack
            elif at_dead_end and left <= 0 and right <= 0:
                # Dead end with only visited ahead — must backtrack even if stack drifted.
                pass
            else:
                actions = [a for a in actions if a != "FORWARD"]

    if not actions:
        actions = ["TURN_LEFT"]
    return actions


def maybe_mark_dead_end(observation: dict, memory: Memory) -> None:
    """If every open sensor direction is visited or a trap, mark this cell as a dead end."""
    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    heading = str(observation.get("heading", "N"))
    front = int(observation.get("front", 0))
    left = int(observation.get("left", 0))
    right = int(observation.get("right", 0))

    candidates: list[tuple[int, int]] = []
    if front > 0:
        candidates.append(cell_ahead(x, y, heading))
    if left > 0:
        candidates.append(cell_ahead(x, y, _turn_heading(heading, "TURN_LEFT")))
    if right > 0:
        candidates.append(cell_ahead(x, y, _turn_heading(heading, "TURN_RIGHT")))

    if not candidates:
        memory.mark_dead_end(x, y)
        return

    useful = [
        c
        for c in candidates
        if c not in memory.visited and c not in memory.known_traps
    ]
    if not useful:
        memory.mark_dead_end(x, y)
        # Tag camera landmark so recognition can avoid this spur later.
        sig = observation.get("landmark_signature") or observation.get("landmark_sig")
        if sig:
            memory.dead_end_landmark_sigs.add(str(sig))
            entry = memory.landmark_album.get(str(sig))
            if entry is not None:
                entry.dead_end = True


def decide(
    agent: QLearningAgent,
    observation: dict,
    visited: set[tuple[int, int]] | None = None,
    *,
    avoid_revisits: bool = True,
    memory: Memory | None = None,
) -> str:
    if memory is not None:
        maybe_mark_dead_end(observation, memory)
    state = make_state(observation)
    actions = suggest_actions(
        observation,
        visited if visited is not None else (memory.visited if memory else None),
        avoid_revisits=avoid_revisits,
        memory=memory,
    )
    return agent.choose_action(state, actions)
