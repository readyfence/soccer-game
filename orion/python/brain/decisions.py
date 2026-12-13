"""
Decision helpers for ORION.

Builds a compact state key and chooses an action.

Rule beginners asked for: do not walk onto a cell ORION already visited,
unless every useful forward option is already visited (then backtrack).
"""

from __future__ import annotations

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


def suggest_actions(
    observation: dict,
    visited: set[tuple[int, int]] | None = None,
    *,
    avoid_revisits: bool = True,
) -> list[str]:
    """
    Candidate actions for this observation.

    - Never FORWARD into a sensed wall (front == 0).
    - Prefer not FORWARD into an already-visited cell.
    - If that would leave only turning forever with no new ground,
      allow FORWARD into a visited cell so ORION can backtrack out of a dead end.
    """
    actions: list[str] = ["TURN_LEFT", "TURN_RIGHT"]
    front = int(observation.get("front", 0))
    if front > 0:
        actions.insert(0, "FORWARD")

    if not avoid_revisits or visited is None or "FORWARD" not in actions:
        return actions

    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    heading = str(observation.get("heading", "N"))
    nx, ny = cell_ahead(x, y, heading)

    if (nx, ny) in visited:
        # Drop FORWARD so we don't revisit — unless we'd be stuck with nowhere new.
        filtered = [a for a in actions if a != "FORWARD"]
        # If front is open but visited, turning is still useful to seek new cells.
        # Only re-allow FORWARD when there is no open unvisited alternative:
        # i.e. left and right are also walls (front was the only move).
        left = int(observation.get("left", 0))
        right = int(observation.get("right", 0))
        if left <= 0 and right <= 0:
            # Dead end: must backtrack through a visited cell.
            return actions
        return filtered or ["TURN_LEFT"]

    return actions


def decide(
    agent: QLearningAgent,
    observation: dict,
    visited: set[tuple[int, int]] | None = None,
    *,
    avoid_revisits: bool = True,
) -> str:
    state = make_state(observation)
    actions = suggest_actions(observation, visited, avoid_revisits=avoid_revisits)
    return agent.choose_action(state, actions)
