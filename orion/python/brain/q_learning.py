"""
Tabular Q-learning for ORION.

Plain-English idea:
  For each situation (state) and each possible action, store a number Q.
  Q means "how good is this action in this situation, based on past rewards?"

Update rule after taking action in state and seeing reward + next_state:

  Q(state, action) ← Q + alpha * (reward + gamma * max Q(next_state) - Q)

  alpha (learning rate): how strongly we trust the new experience
  gamma (discount): how much we care about future rewards
  epsilon: chance of trying a random action (exploration)
"""

from __future__ import annotations

import random
from collections import defaultdict


ACTIONS = ("FORWARD", "TURN_LEFT", "TURN_RIGHT")


class QLearningAgent:
    def __init__(
        self,
        alpha: float = 0.3,
        gamma: float = 0.95,
        epsilon: float = 0.25,
        epsilon_decay: float = 0.98,
        epsilon_min: float = 0.05,
    ) -> None:
        self.alpha = alpha
        self.gamma = gamma
        self.epsilon = epsilon
        self.epsilon_decay = epsilon_decay
        self.epsilon_min = epsilon_min
        # q[state][action] -> value
        self.q: dict[str, dict[str, float]] = defaultdict(lambda: {a: 0.0 for a in ACTIONS})

    def choose_action(self, state: str, valid_actions: list[str] | None = None) -> str:
        actions = list(valid_actions) if valid_actions else list(ACTIONS)
        if not actions:
            return "STOP"

        # Epsilon-greedy: sometimes explore at random.
        if random.random() < self.epsilon:
            return random.choice(actions)

        table = self.q[state]
        best_value = max(table[a] for a in actions)
        best = [a for a in actions if table[a] == best_value]
        return random.choice(best)

    def update(self, state: str, action: str, reward: float, next_state: str, done: bool) -> None:
        if action not in ACTIONS:
            return
        old = self.q[state][action]
        if done:
            target = reward
        else:
            next_best = max(self.q[next_state].values())
            target = reward + self.gamma * next_best
        self.q[state][action] = old + self.alpha * (target - old)

    def decay_epsilon(self) -> None:
        self.epsilon = max(self.epsilon_min, self.epsilon * self.epsilon_decay)

    def state_count(self) -> int:
        return len(self.q)
