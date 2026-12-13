"""Tests for honest grading, trap memory, and dead-end backtracking."""

from __future__ import annotations

import unittest

from brain.decisions import suggest_actions
from brain.grading import grade_clear
from brain.memory import Memory
from brain.rewards import TRAP_PENALTY, RewardTracker, score_transition


class GradingTests(unittest.TestCase):
    def test_perfect_clear_is_100(self) -> None:
        g = grade_clear(steps=12, shortest=12, wasted_revisits=0, trap_hits=0)
        self.assertEqual(g.score, 100)
        self.assertEqual(g.base, 100)
        self.assertEqual(g.trap_penalty, 0)

    def test_traps_cost_10_each(self) -> None:
        g = grade_clear(steps=12, shortest=12, wasted_revisits=0, trap_hits=3)
        self.assertEqual(g.trap_penalty, 30)
        self.assertEqual(g.score, 70)

    def test_score_floors_at_zero(self) -> None:
        g = grade_clear(steps=200, shortest=10, wasted_revisits=20, trap_hits=20)
        self.assertEqual(g.score, 0)

    def test_inefficiency_lowers_base(self) -> None:
        g = grade_clear(steps=24, shortest=12, wasted_revisits=0, trap_hits=0)
        self.assertLess(g.base, 100)
        self.assertEqual(g.score, g.base)


class TrapRewardTests(unittest.TestCase):
    def test_trap_penalty_in_rl(self) -> None:
        t = RewardTracker()
        t.best_distance = 5
        b = score_transition(
            bumped=False,
            at_exit=False,
            is_new_cell=False,
            action="FORWARD",
            x=2,
            y=2,
            exit_x=5,
            exit_y=5,
            tracker=t,
            on_trap=True,
        )
        self.assertEqual(b.trap, TRAP_PENALTY)


class MemoryTrapTests(unittest.TestCase):
    def test_trap_remembered_and_avoided(self) -> None:
        mem = Memory()
        mem.mark_visited(1, 1)
        mem.note_trap(2, 1)
        obs = {"x": 1, "y": 1, "heading": "E", "front": 2, "left": 1, "right": 1}
        actions = suggest_actions(obs, memory=mem, avoid_revisits=True)
        self.assertNotIn("FORWARD", actions)

    def test_never_steps_into_known_pit_even_in_dead_end(self) -> None:
        mem = Memory()
        mem.mark_visited(1, 1)
        mem.note_trap(2, 1)
        # Dead-end corridor facing the remembered pit — must turn, not walk in again.
        obs = {"x": 1, "y": 1, "heading": "E", "front": 1, "left": 0, "right": 0}
        actions = suggest_actions(obs, memory=mem, avoid_revisits=True)
        self.assertNotIn("FORWARD", actions)
        self.assertTrue(actions)

    def test_dead_end_allows_backtrack_to_previous(self) -> None:
        mem = Memory()
        mem.mark_visited(1, 1)
        mem.mark_visited(2, 1)
        # Now at (2,1); previous is (1,1). Face west into previous (dead end).
        mem.mark_dead_end(2, 1)
        obs = {"x": 2, "y": 1, "heading": "W", "front": 1, "left": 0, "right": 0}
        actions = suggest_actions(obs, memory=mem, avoid_revisits=True)
        self.assertIn("FORWARD", actions)

    def test_wasted_revisit_counted(self) -> None:
        mem = Memory()
        mem.mark_visited(1, 1)
        mem.mark_visited(2, 1)
        # Jump back to (1,1) without backtrack flag → waste.
        mem.mark_visited(1, 1, is_backtrack=False)
        self.assertEqual(mem.wasted_revisits, 1)


if __name__ == "__main__":
    unittest.main()
