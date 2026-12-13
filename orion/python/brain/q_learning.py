"""
Tabular Q-learning for ORION — a classic reinforcement learning algorithm.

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

import json
import random
from collections import defaultdict
from pathlib import Path


ACTIONS = ("FORWARD", "TURN_LEFT", "TURN_RIGHT")  # VACUUM removed (v5-no-items)


class QLearningAgent:
    def __init__(
        self,
        alpha: float = 0.45,
        gamma: float = 0.95,
        epsilon: float = 0.35,
        epsilon_decay: float = 0.95,
        epsilon_min: float = 0.05,
    ) -> None:
        self.alpha = alpha
        self.gamma = gamma
        self.epsilon = epsilon
        self.epsilon_decay = epsilon_decay
        self.epsilon_min = epsilon_min
        # q[state][action] -> value
        self.q: dict[str, dict[str, float]] = defaultdict(lambda: {a: 0.0 for a in ACTIONS})
        self.updates = 0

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
        self.updates += 1

    def decay_epsilon(self) -> None:
        self.epsilon = max(self.epsilon_min, self.epsilon * self.epsilon_decay)

    def state_count(self) -> int:
        return len(self.q)

    def best_action(self, state: str) -> str:
        table = self.q[state]
        best_value = max(table.values())
        best = [a for a, v in table.items() if v == best_value]
        return random.choice(best)

    def save(self, path: str | Path) -> None:
        path = Path(path)
        path.parent.mkdir(parents=True, exist_ok=True)
        payload = {
            "alpha": self.alpha,
            "gamma": self.gamma,
            "epsilon": self.epsilon,
            "epsilon_decay": self.epsilon_decay,
            "epsilon_min": self.epsilon_min,
            "updates": self.updates,
            "q": {state: dict(actions) for state, actions in self.q.items()},
        }
        path.write_text(json.dumps(payload, indent=2), encoding="utf-8")

    def load(self, path: str | Path) -> bool:
        path = Path(path)
        if not path.exists():
            return False
        payload = json.loads(path.read_text(encoding="utf-8"))
        self.alpha = float(payload.get("alpha", self.alpha))
        self.gamma = float(payload.get("gamma", self.gamma))
        self.epsilon = float(payload.get("epsilon", self.epsilon))
        self.epsilon_decay = float(payload.get("epsilon_decay", self.epsilon_decay))
        self.epsilon_min = float(payload.get("epsilon_min", self.epsilon_min))
        self.updates = int(payload.get("updates", 0))
        self.q = defaultdict(lambda: {a: 0.0 for a in ACTIONS})
        for state, actions in payload.get("q", {}).items():
            row = {a: 0.0 for a in ACTIONS}
            for action, value in actions.items():
                if action in ACTIONS:
                    row[action] = float(value)
            self.q[state] = row
        return True
