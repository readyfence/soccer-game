"""
Decision helpers for ORION.

Builds a compact state key and chooses an action.

Memory rules:
  - Never walk onto a cell already visited unless backtracking out of a dead end.
  - Never walk onto a remembered pit (learned only after a hit — no foresight).
  - If the camera recognizes a landmark already tagged as leading to a dead end,
    do not FORWARD deeper into it (turn / backtrack instead).
  - Prefer vacuuming known crumbs before racing to the exit.
  - Backtracking is only allowed when the current cell is a dead end
    (no open unvisited / non-trap options left).
"""

from __future__ import annotations

from .memory import Memory
from .q_learning import QLearningAgent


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


def _heading_toward(x: int, y: int, tx: int, ty: int) -> str | None:
    """Preferred compass heading to move closer to (tx, ty)."""
    dx = tx - x
    dy = ty - y
    if abs(dx) >= abs(dy) and dx != 0:
        return "E" if dx > 0 else "W"
    if dy != 0:
        return "S" if dy > 0 else "N"
    return None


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
    - Offer VACUUM when debris is underfoot or facing.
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

    # Vacuum when crumbs are underfoot or right in front.
    if observation.get("item_here") or observation.get("item_ahead"):
        actions.insert(0, "VACUUM")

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

    known_dead_ends = memory.dead_ends if memory is not None else set()

    # Soft bias: allow revisiting a cell that still holds known uncollected debris.
    target = memory.nearest_uncollected(x, y) if memory is not None else None
    debris_goal: tuple[int, int] | None = (target.x, target.y) if target is not None else None

    if "FORWARD" in actions:
        ahead = (nx, ny)
        # Never step into a remembered pit — turn and route around it.
        # (ORION does not see pits ahead of time; only memory after a hit.)
        if ahead in known_traps:
            actions = [a for a in actions if a != "FORWARD"]

        # Don't walk forward into a cell already marked as a dead-end tip / spur end.
        # (Camera album tags are informational; blocking uses cell memory, not a
        # blanket "I'm on a tagged landmark so never FORWARD" rule — that trapped
        # ORION on through-path landmarks like level2's top corridor.)
        if ahead in known_dead_ends and "FORWARD" in actions:
            prev = memory.previous_cell() if memory is not None else None
            if prev is None or ahead != prev:
                # Exception: still walk into a known dead-end tip if debris sits there.
                if debris_goal is None or ahead != debris_goal:
                    actions = [a for a in actions if a != "FORWARD"]

        if avoid_revisits and "FORWARD" in actions and ahead in visited_set:
            # Allow revisit toward known uncollected debris (vacuum chore).
            if debris_goal is not None and ahead == debris_goal:
                pass
            else:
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


def prefer_debris_action(observation: dict, actions: list[str], memory: Memory | None) -> str | None:
    """If crumbs remain, nudge toward / vacuum them before racing to the exit."""
    if memory is None:
        return None
    if observation.get("item_here") and "VACUUM" in actions:
        return "VACUUM"
    if observation.get("item_ahead") and "VACUUM" in actions:
        return "VACUUM"

    remaining = int(observation.get("items_remaining", len(memory.uncollected_debris())))
    if remaining <= 0 and not memory.uncollected_debris():
        return None

    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    heading = str(observation.get("heading", "N")).upper()
    target = memory.nearest_uncollected(x, y)
    if target is None:
        return None

    want = _heading_toward(x, y, target.x, target.y)
    if want is None:
        # Already on the debris cell — vacuum.
        return "VACUUM" if "VACUUM" in actions else None
    if heading == want and "FORWARD" in actions:
        return "FORWARD"
    # Turn toward the crumb.
    order = "NESW"
    if heading not in order or want not in order:
        return None
    # Prefer the shorter turn.
    hi = order.index(heading)
    wi = order.index(want)
    diff = (wi - hi) % 4
    if diff == 1 and "TURN_RIGHT" in actions:
        return "TURN_RIGHT"
    if diff == 3 and "TURN_LEFT" in actions:
        return "TURN_LEFT"
    if diff == 2:
        return "TURN_LEFT" if "TURN_LEFT" in actions else "TURN_RIGHT"
    return None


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
    # While crumbs remain, bias toward vacuuming them before the exit.
    at_exit = bool(observation.get("at_exit", False))
    remaining = int(observation.get("items_remaining", 0))
    chore = prefer_debris_action(observation, actions, memory)
    if chore is not None and (remaining > 0 or (memory is not None and memory.uncollected_debris())):
        # Soft override most of the time so Q-learning still explores a little.
        if at_exit or observation.get("item_here") or observation.get("item_ahead"):
            return chore
        if agent.epsilon < 0.55:
            return chore
    return agent.choose_action(state, actions)
