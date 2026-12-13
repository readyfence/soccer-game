"""
Reward function for ORION (reinforcement learning signal).

A reward is feedback that teaches the Q-learning brain:
  - small negative each step            → finish sooner
  - bigger negative when bumping wall   → avoid walls
  - bonus the first time we visit a cell → explore
  - small penalty for revisiting a cell → stop spinning in place
  - large positive at the exit          → that is the goal
"""

from __future__ import annotations


STEP_COST = -1.0
BUMP_PENALTY = -12.0
NEW_CELL_BONUS = 1.0
REVISIT_PENALTY = -0.4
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
    if at_exit:
        reward += EXIT_REWARD
    elif is_new_cell:
        reward += NEW_CELL_BONUS
    else:
        reward += REVISIT_PENALTY
    return reward
