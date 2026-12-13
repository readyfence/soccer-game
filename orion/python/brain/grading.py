"""
Honest school grading for ORION clears.

100 is hard: needs a shortest-path clear, no wasted revisits, no pits,
no dead-end re-entries, and a clean vacuum job.
Pits cost 10 points each. Dead-end re-entries cost 5 each (cap 25).
Vacuum (all-or-nothing): +10 if every crumb is collected, else −5 flat.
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
    items_collected: int
    items_total: int
    item_bonus: int
    item_miss_penalty: int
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
            f"deadend -{self.dead_end_penalty} | "
            f"items {self.items_collected}/{self.items_total} "
            f"(+{self.item_bonus}/-{self.item_miss_penalty})"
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
    collected = max(0, int(items_collected))
    total = max(0, int(items_total))
    # All-or-nothing vacuum chore: clean sweep +10, anything left −5 flat.
    if total <= 0:
        item_bonus = 0
        item_miss_penalty = 0
    elif collected >= total:
        item_bonus = 10
        item_miss_penalty = 0
    else:
        item_bonus = 0
        item_miss_penalty = 5
    score = max(
        0,
        min(100, base - revisit_penalty - trap_penalty - dead_end_penalty + item_bonus - item_miss_penalty),
    )
    return SchoolGrade(
        base=base,
        revisit_penalty=revisit_penalty,
        trap_hits=trap_hits_i,
        trap_penalty=trap_penalty,
        dead_end_reentries=dead_n,
        dead_end_penalty=dead_end_penalty,
        items_collected=collected,
        items_total=total,
        item_bonus=item_bonus,
        item_miss_penalty=item_miss_penalty,
        score=score,
        steps=safe_steps,
        shortest=safe_shortest,
        wasted_revisits=max(0, int(wasted_revisits)),
    )
