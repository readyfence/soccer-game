"""
Honest school grading for ORION clears.

100 is hard: needs a shortest-path clear, no wasted revisits, no traps.
Traps cost 10 points each (stackable, floor at 0).
"""

from __future__ import annotations

from dataclasses import dataclass


@dataclass(frozen=True)
class SchoolGrade:
    base: int
    revisit_penalty: int
    trap_hits: int
    trap_penalty: int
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
            "score": self.score,
            "steps": self.steps,
            "shortest": self.shortest,
            "wasted_revisits": self.wasted_revisits,
        }

    def log_line(self) -> str:
        return (
            f"score {self.score}/100 | base {self.base} | "
            f"revisit -{self.revisit_penalty} | traps {self.trap_hits}x-10"
        )


def grade_clear(
    *,
    steps: int,
    shortest: int,
    wasted_revisits: int,
    trap_hits: int,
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
    score = max(0, base - revisit_penalty - trap_penalty)
    return SchoolGrade(
        base=base,
        revisit_penalty=revisit_penalty,
        trap_hits=trap_hits_i,
        trap_penalty=trap_penalty,
        score=score,
        steps=safe_steps,
        shortest=safe_shortest,
        wasted_revisits=max(0, int(wasted_revisits)),
    )
