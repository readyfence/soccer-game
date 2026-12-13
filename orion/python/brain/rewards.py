"""
Reward function for ORION.

A reward is a number that tells the learner "was that move good?"
  - small negative each step          → finish sooner
  - bigger negative when bumping wall → avoid walls
  - bonus the first time we visit a cell → encourage exploration
  - large positive at the exit        → that is the goal
"""

from __future__ import annotations


STEP_COST = -1.0
BUMP_PENALTY = -10.0
NEW_CELL_BONUS = 0.5
EXIT_REWARD = 100.0


def score_transition(
    *,
    bumped: bool,
    at_exit: bool,
    is_new_cell: bool,
) -> float:
    """Compute the reward for arriving in the current situation after an action."""
    reward = STEP_COST
    if bumped:
        reward += BUMP_PENALTY
    if is_new_cell:
        reward += NEW_CELL_BONUS
    if at_exit:
        reward += EXIT_REWARD
    return reward
