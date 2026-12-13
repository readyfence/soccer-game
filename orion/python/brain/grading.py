"""
Honest school grading for ORION clears.

100 is hard: needs a shortest-path clear, no wasted revisits, no pits,
and no dead-end re-entries.
Pits cost 10 points each. Dead-end re-entries cost 5 each (cap 25).
Grading era v5-no-items: vacuum/items scoring removed.
"""

from __future__ import annotations

from dataclasses import dataclass


@dataclass(frozen=True)
class SchoolGrade:
    base: int
    revisit_penalty: int
    trap_hits: int
    trap_penalty: int
    dead_end_reentries: int
    dead_end_penalty: int
    items_collected: int  # always 0 in v5
    items_total: int  # always 0 in v5
    item_bonus: int  # always 0 in v5
    item_miss_penalty: int  # always 0 in v5
    score: int
    steps: int
    shortest: int
    wasted_revisits: int

    def as_dict(self) -> dict:
        return {
            "base": self.base,
            "revisit_penalty": self.revisit_penalty,
            "trap_hits": self.trap_hits,
            "trap_penalty": self.trap_penalty,
            "dead_end_reentries": self.dead_end_reentries,
            "dead_end_penalty": self.dead_end_penalty,
            "items_collected": self.items_collected,
            "items_total": self.items_total,
            "item_bonus": self.item_bonus,
            "item_miss_penalty": self.item_miss_penalty,
            "score": self.score,
            "steps": self.steps,
            "shortest": self.shortest,
            "wasted_revisits": self.wasted_revisits,
        }

    def log_line(self) -> str:
        return (
            f"score {self.score}/100 | base {self.base} | "
            f"revisit -{self.revisit_penalty} | traps {self.trap_hits}x-10 | "
            f"deadend -{self.dead_end_penalty}"
        )


def grade_clear(
    *,
    steps: int,
    shortest: int,
    wasted_revisits: int,
    trap_hits: int,
    dead_end_reentries: int = 0,
    items_collected: int = 0,
    items_total: int = 0,
) -> SchoolGrade:
    # items_* ignored in v5-no-items (kept in signature for call-site compatibility).
    _ = (items_collected, items_total)
    safe_steps = max(int(steps), 1)
    safe_shortest = max(int(shortest), 1)
    ratio = min(1.0, safe_shortest / safe_steps)
    base = int(round(100.0 * (ratio**1.25)))
    if safe_steps > safe_shortest and base >= 100:
        base = 99
    base = max(0, min(100, base))
    revisit_penalty = min(40, max(0, int(wasted_revisits)) * 3)
    trap_hits_i = max(0, int(trap_hits))
    trap_penalty = trap_hits_i * 10
    dead_n = max(0, int(dead_end_reentries))
    dead_end_penalty = min(25, dead_n * 5)
    score = max(
        0,
        min(100, base - revisit_penalty - trap_penalty - dead_end_penalty),
    )
    return SchoolGrade(
        base=base,
        revisit_penalty=revisit_penalty,
        trap_hits=trap_hits_i,
        trap_penalty=trap_penalty,
        dead_end_reentries=dead_n,
        dead_end_penalty=dead_end_penalty,
        items_collected=0,
        items_total=0,
        item_bonus=0,
        item_miss_penalty=0,
        score=score,
        steps=safe_steps,
        shortest=safe_shortest,
        wasted_revisits=max(0, int(wasted_revisits)),
    )
