"""
Memory for ORION.

Keeps track of:
  - which (x, y) cells we have stood on this episode
  - a simple history of (state, action, reward) for debugging
"""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any


@dataclass
class Memory:
    visited: set[tuple[int, int]] = field(default_factory=set)
    history: list[dict[str, Any]] = field(default_factory=list)
    episode: int = 0

    def reset(self, episode: int) -> None:
        self.visited.clear()
        self.history.clear()
        self.episode = episode

    def mark_visited(self, x: int, y: int) -> bool:
        """Return True if this cell is new this episode."""
        key = (x, y)
        if key in self.visited:
            return False
        self.visited.add(key)
        return True

    def record(self, state: str, action: str, reward: float, next_state: str | None = None) -> None:
        self.history.append(
            {
                "state": state,
                "action": action,
                "reward": reward,
                "next_state": next_state,
            }
        )

    def visited_count(self) -> int:
        return len(self.visited)
