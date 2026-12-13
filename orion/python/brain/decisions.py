"""
Decision helpers for ORION.

Builds a compact "state" string from an observation and optionally
filters unsafe actions (for example: do not FORWARD into a wall that
the sensor already sees at distance 0 — unless we want the learner to
discover bumps itself).

We still allow FORWARD into a sensed wall sometimes during early learning
because bump penalties teach the Q-table. A light filter reduces wasted steps.
"""

from __future__ import annotations

from .q_learning import ACTIONS, QLearningAgent


def make_state(observation: dict) -> str:
    """
    Turn sensor + pose info into a short key for the Q-table.

    We bucket distances so similar situations share learning:
      0      -> "0"
      1      -> "1"
      2+     -> "2+"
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
    # Include level + x,y so each maze keeps its own learned routes.
    return f"{level}|{x},{y},{heading},F{front},L{left},R{right}"


def suggest_actions(observation: dict, allow_bump_learning: bool = True) -> list[str]:
    """Return candidate actions for this observation."""
    actions = list(ACTIONS)
    if allow_bump_learning:
        return actions
    # Safer mode: never try FORWARD when front distance is 0.
    if int(observation.get("front", 0)) <= 0 and "FORWARD" in actions:
        actions.remove("FORWARD")
    return actions or ["TURN_LEFT"]


def decide(agent: QLearningAgent, observation: dict) -> str:
    state = make_state(observation)
    actions = suggest_actions(observation, allow_bump_learning=True)
    return agent.choose_action(state, actions)
