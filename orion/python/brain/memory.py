"""
Memory for ORION.

Tracks:
  - which (x, y) cells we have stood on this episode (with visit counts)
  - dead-end cells (no remaining unexplored open branches)
  - known pit cells (remembered only after ORION steps on one — never sensed ahead)
  - landmark photo album (camera snapshots) + which landmarks lead to dead ends
  - debris map (seen crumbs / dust) + which ones are already vacuumed
  - a path stack used for true backtracking
  - a simple history of (state, action, reward) for debugging
"""

from __future__ import annotations

import json
from dataclasses import dataclass, field
from typing import Any


@dataclass
class LandmarkEntry:
    id: str
    signature: str
    symbol: str
    color: str
    x: int
    y: int
    dead_end: bool = False


@dataclass
class DebrisEntry:
    id: str
    kind: str
    x: int
    y: int
    collected: bool = False


@dataclass
class Memory:
    visited: set[tuple[int, int]] = field(default_factory=set)
    visit_counts: dict[tuple[int, int], int] = field(default_factory=dict)
    dead_ends: set[tuple[int, int]] = field(default_factory=set)
    known_traps: set[tuple[int, int]] = field(default_factory=set)
    path_stack: list[tuple[int, int]] = field(default_factory=list)
    history: list[dict[str, Any]] = field(default_factory=list)
    # signature -> album entry (kept across episodes on the same layout)
    landmark_album: dict[str, LandmarkEntry] = field(default_factory=dict)
    dead_end_landmark_sigs: set[str] = field(default_factory=set)
    last_landmark_sig: str | None = None
    # Debris map: kept across episodes on the same layout (collected resets each episode).
    debris_map: dict[str, DebrisEntry] = field(default_factory=dict)
    items_collected: int = 0
    items_total: int = 0
    episode: int = 0
    wasted_revisits: int = 0
    trap_hits: int = 0
    dead_end_reentries: int = 0
    backtracking: bool = False

    def reset(self, episode: int) -> None:
        # Keep pits + landmark album + debris locations across episodes on the same layout.
        self.visited.clear()
        self.visit_counts.clear()
        self.dead_ends.clear()
        self.path_stack.clear()
        self.history.clear()
        self.episode = episode
        self.wasted_revisits = 0
        self.trap_hits = 0
        self.dead_end_reentries = 0
        self.backtracking = False
        self.last_landmark_sig = None
        self.items_collected = 0
        for entry in self.debris_map.values():
            entry.collected = False

    def clear_traps(self) -> None:
        """Call when the maze layout changes (new seed / level)."""
        self.known_traps.clear()

    def clear_landmarks(self) -> None:
        """Call when the maze layout changes (new seed / level)."""
        self.landmark_album.clear()
        self.dead_end_landmark_sigs.clear()
        self.last_landmark_sig = None

    def clear_debris(self) -> None:
        """Call when the maze layout changes (new seed / level)."""
        self.debris_map.clear()
        self.items_collected = 0
        self.items_total = 0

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

    def note_landmark(
        self,
        *,
        landmark_id: str,
        signature: str,
        symbol: str,
        color: str,
        x: int,
        y: int,
        is_backtrack: bool = False,
    ) -> LandmarkEntry:
        """Store / refresh a camera photo in the album. Count dead-end re-entries."""
        existing = self.landmark_album.get(signature)
        if existing is None:
            entry = LandmarkEntry(
                id=landmark_id,
                signature=signature,
                symbol=symbol,
                color=color,
                x=x,
                y=y,
                dead_end=signature in self.dead_end_landmark_sigs,
            )
            self.landmark_album[signature] = entry
        else:
            entry = existing
            entry.x, entry.y = x, y
            if signature in self.dead_end_landmark_sigs:
                entry.dead_end = True

        # Re-entering a known dead-end landmark (not backtracking) is a grade penalty.
        if entry.dead_end and not is_backtrack:
            self.dead_end_reentries += 1

        self.last_landmark_sig = signature
        return entry

    def mark_dead_end(self, x: int, y: int) -> None:
        self.dead_ends.add((x, y))
        # Tag only landmarks on this tip or on the immediate approach cell — never a
        # distant "last photo" on the through-path (that falsely blocked exits).
        for entry in self.landmark_album.values():
            dist = abs(entry.x - x) + abs(entry.y - y)
            if dist <= 1:
                entry.dead_end = True
                self.dead_end_landmark_sigs.add(entry.signature)

    def is_dead_end(self, x: int, y: int) -> bool:
        return (x, y) in self.dead_ends

    def is_dead_end_landmark(self, signature: str | None) -> bool:
        if not signature:
            return False
        return signature in self.dead_end_landmark_sigs

    def note_trap(self, x: int, y: int) -> None:
        key = (x, y)
        if key not in self.known_traps:
            self.known_traps.add(key)
        self.trap_hits += 1

    def is_known_trap(self, x: int, y: int) -> bool:
        return (x, y) in self.known_traps

    def note_debris_sighting(
        self,
        *,
        item_id: str,
        kind: str,
        x: int,
        y: int,
        collected: bool = False,
    ) -> DebrisEntry:
        """Remember where a crumb/dust pile was seen (or confirm a pickup)."""
        existing = self.debris_map.get(item_id)
        if existing is None:
            entry = DebrisEntry(id=item_id, kind=kind, x=x, y=y, collected=collected)
            self.debris_map[item_id] = entry
            if collected:
                self.items_collected += 1
        else:
            entry = existing
            entry.x, entry.y = x, y
            if collected and not entry.collected:
                entry.collected = True
                self.items_collected += 1
            elif collected:
                entry.collected = True
        self.items_total = max(self.items_total, len(self.debris_map))
        return entry

    def mark_debris_collected(self, item_id: str, *, kind: str = "debris", x: int = 0, y: int = 0) -> None:
        entry = self.debris_map.get(item_id)
        if entry is None:
            entry = DebrisEntry(id=item_id, kind=kind, x=x, y=y, collected=True)
            self.debris_map[item_id] = entry
            self.items_collected += 1
        elif not entry.collected:
            entry.collected = True
            self.items_collected += 1
        self.items_total = max(self.items_total, len(self.debris_map))

    def sync_item_counts(self, collected: int, total: int) -> None:
        """Prefer Java's authoritative vacuum counts when present."""
        if total >= 0:
            self.items_total = max(self.items_total, int(total))
        if collected >= 0:
            self.items_collected = max(self.items_collected, int(collected))

    def uncollected_debris(self) -> list[DebrisEntry]:
        return [e for e in self.debris_map.values() if not e.collected]

    def nearest_uncollected(self, x: int, y: int) -> DebrisEntry | None:
        best: DebrisEntry | None = None
        best_d = 10**9
        for entry in self.uncollected_debris():
            d = abs(entry.x - x) + abs(entry.y - y)
            if d < best_d:
                best_d = d
                best = entry
        return best

    def debris_list(self) -> list[dict[str, Any]]:
        rows = []
        for entry in sorted(self.debris_map.values(), key=lambda e: e.id):
            rows.append(
                {
                    "id": entry.id,
                    "kind": entry.kind,
                    "x": entry.x,
                    "y": entry.y,
                    "collected": entry.collected,
                }
            )
        return rows

    def previous_cell(self) -> tuple[int, int] | None:
        if len(self.path_stack) >= 2:
            return self.path_stack[-2]
        return None

    def album_list(self) -> list[dict[str, Any]]:
        rows = []
        for entry in sorted(self.landmark_album.values(), key=lambda e: e.id):
            rows.append(
                {
                    "id": entry.id,
                    "signature": entry.signature,
                    "symbol": entry.symbol,
                    "color": entry.color,
                    "x": entry.x,
                    "y": entry.y,
                    "dead_end": entry.dead_end,
                }
            )
        return rows

    def write_album_file(self, path: str = "/tmp/orion-photo-album.json") -> None:
        """Best-effort album dump for the canvas scoreboard refresh."""
        try:
            from pathlib import Path

            Path(path).write_text(
                json.dumps({"photos": self.album_list()}, separators=(",", ":")),
                encoding="utf-8",
            )
        except OSError:
            pass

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
