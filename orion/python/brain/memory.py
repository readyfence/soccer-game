"""
Memory for ORION.

Tracks:
  - which (x, y) cells we have stood on this episode (with visit counts)
  - dead-end cells (no remaining unexplored open branches)
  - known pit cells (remembered only after ORION steps on one — never sensed ahead)
  - a path stack used for true backtracking
  - a simple history of (state, action, reward) for debugging
"""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any


@dataclass
class Memory:
    visited: set[tuple[int, int]] = field(default_factory=set)
    visit_counts: dict[tuple[int, int], int] = field(default_factory=dict)
    dead_ends: set[tuple[int, int]] = field(default_factory=set)
    known_traps: set[tuple[int, int]] = field(default_factory=set)
    path_stack: list[tuple[int, int]] = field(default_factory=list)
    history: list[dict[str, Any]] = field(default_factory=list)
    episode: int = 0
    wasted_revisits: int = 0
    trap_hits: int = 0
    backtracking: bool = False

    def reset(self, episode: int) -> None:
        # Keep known_traps across episodes so ORION remembers hazards on the same layout.
        self.visited.clear()
        self.visit_counts.clear()
        self.dead_ends.clear()
        self.path_stack.clear()
        self.history.clear()
        self.episode = episode
        self.wasted_revisits = 0
        self.trap_hits = 0
        self.backtracking = False

    def clear_traps(self) -> None:
        """Call when the maze layout changes (new seed / level)."""
        self.known_traps.clear()

    def mark_visited(self, x: int, y: int, *, is_backtrack: bool = False) -> bool:
        """
        Record standing on (x, y).

        Returns True if this cell is new this episode.
        Counts wasted revisits when we re-enter a cell without backtracking.
        """
        key = (x, y)
        count = self.visit_counts.get(key, 0) + 1
        self.visit_counts[key] = count
        is_new = key not in self.visited
        if is_new:
            self.visited.add(key)
        else:
            if not is_backtrack:
                self.wasted_revisits += 1

        # Maintain path stack: push on new cells; pop when backtracking to previous.
        if is_new:
            self.path_stack.append(key)
            self.backtracking = False
        elif self.path_stack and len(self.path_stack) >= 2 and self.path_stack[-2] == key:
            self.path_stack.pop()
            self.backtracking = True
        elif not self.path_stack:
            self.path_stack.append(key)

        return is_new

    def mark_dead_end(self, x: int, y: int) -> None:
        self.dead_ends.add((x, y))

    def is_dead_end(self, x: int, y: int) -> bool:
        return (x, y) in self.dead_ends

    def note_trap(self, x: int, y: int) -> None:
        key = (x, y)
        if key not in self.known_traps:
            self.known_traps.add(key)
        self.trap_hits += 1

    def is_known_trap(self, x: int, y: int) -> bool:
        return (x, y) in self.known_traps

    def previous_cell(self) -> tuple[int, int] | None:
        if len(self.path_stack) >= 2:
            return self.path_stack[-2]
        return None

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
