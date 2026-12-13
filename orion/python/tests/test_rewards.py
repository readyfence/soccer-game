"""Tests for the intelligent ORION reward system."""

from __future__ import annotations

import unittest

from brain.rewards import (
    EXIT_REWARD,
    INACTIVITY_PENALTY,
    NEW_CELL_BONUS,
    PROGRESS_BONUS,
    REPEAT_PENALTY,
    WALL_PENALTY,
    RewardTracker,
    score_transition,
)


class RewardSystemTests(unittest.TestCase):
    def test_exit_gives_100(self) -> None:
        t = RewardTracker()
        t.best_distance = 3
        b = score_transition(
            bumped=False,
            at_exit=True,
            is_new_cell=True,
            action="FORWARD",
            x=5,
            y=5,
            exit_x=5,
            exit_y=5,
            tracker=t,
        )
        self.assertEqual(b.exit_bonus, EXIT_REWARD)
        self.assertGreaterEqual(b.total, 100)

    def test_new_cell_gives_3(self) -> None:
        t = RewardTracker()
        t.best_distance = 10
        b = score_transition(
            bumped=False,
            at_exit=False,
            is_new_cell=True,
            action="FORWARD",
            x=1,
            y=1,
            exit_x=5,
            exit_y=5,
            tracker=t,
        )
        self.assertEqual(b.new_cell, NEW_CELL_BONUS)

    def test_wall_gives_minus_10(self) -> None:
        t = RewardTracker()
        t.best_distance = 10
        b = score_transition(
            bumped=True,
            at_exit=False,
            is_new_cell=False,
            action="FORWARD",
            x=1,
            y=1,
            exit_x=5,
            exit_y=5,
            tracker=t,
        )
        self.assertEqual(b.wall, WALL_PENALTY)

    def test_progress_only_on_new_best_distance(self) -> None:
        t = RewardTracker()
        t.best_distance = 8
        closer = score_transition(
            bumped=False,
            at_exit=False,
            is_new_cell=False,
            action="FORWARD",
            x=2,
            y=2,
            exit_x=5,
            exit_y=5,
            tracker=t,
        )
        self.assertEqual(closer.progress, PROGRESS_BONUS)
        # Same or worse distance afterward should not pay again.
        same = score_transition(
            bumped=False,
            at_exit=False,
            is_new_cell=False,
            action="FORWARD",
            x=2,
            y=2,
            exit_x=5,
            exit_y=5,
            tracker=t,
        )
        self.assertEqual(same.progress, 0.0)

    def test_progress_oscillation_cannot_farm(self) -> None:
        t = RewardTracker()
        t.best_distance = 6
        # Move to distance 4 → bonus
        score_transition(
            bumped=False, at_exit=False, is_new_cell=False, action="FORWARD",
            x=3, y=3, exit_x=5, exit_y=5, tracker=t,
        )
        # Move farther (distance 8)
        score_transition(
            bumped=False, at_exit=False, is_new_cell=False, action="FORWARD",
            x=1, y=1, exit_x=5, exit_y=5, tracker=t,
        )
        # Move closer again to 4 — not a NEW best (best is already 4) → no bonus
        again = score_transition(
            bumped=False, at_exit=False, is_new_cell=False, action="FORWARD",
            x=3, y=3, exit_x=5, exit_y=5, tracker=t,
        )
        self.assertEqual(again.progress, 0.0)

    def test_two_turns_not_punished(self) -> None:
        t = RewardTracker()
        t.best_distance = 10
        score_transition(
            bumped=False, at_exit=False, is_new_cell=False, action="TURN_LEFT",
            x=1, y=1, exit_x=5, exit_y=5, tracker=t,
        )
        second = score_transition(
            bumped=False, at_exit=False, is_new_cell=False, action="TURN_RIGHT",
            x=1, y=1, exit_x=5, exit_y=5, tracker=t,
        )
        self.assertEqual(second.inactivity, 0.0)

    def test_third_turn_is_inactivity(self) -> None:
        t = RewardTracker()
        t.best_distance = 10
        for _ in range(2):
            score_transition(
                bumped=False, at_exit=False, is_new_cell=False, action="TURN_LEFT",
                x=1, y=1, exit_x=5, exit_y=5, tracker=t,
            )
        third = score_transition(
            bumped=False, at_exit=False, is_new_cell=False, action="TURN_LEFT",
            x=1, y=1, exit_x=5, exit_y=5, tracker=t,
        )
        self.assertEqual(third.inactivity, INACTIVITY_PENALTY)

    def test_stop_before_exit_is_inactivity(self) -> None:
        t = RewardTracker()
        t.best_distance = 10
        b = score_transition(
            bumped=False, at_exit=False, is_new_cell=False, action="STOP",
            x=1, y=1, exit_x=5, exit_y=5, tracker=t,
        )
        self.assertEqual(b.inactivity, INACTIVITY_PENALTY)

    def test_oscillation_gets_repeat_penalty(self) -> None:
        t = RewardTracker()
        t.best_distance = 20
        # Build A-B-A-B pattern
        path = [(1, 1), (2, 1), (1, 1), (2, 1)]
        last = None
        for cell in path:
            last = score_transition(
                bumped=False,
                at_exit=False,
                is_new_cell=False,
                action="FORWARD",
                x=cell[0],
                y=cell[1],
                exit_x=9,
                exit_y=9,
                tracker=t,
            )
        assert last is not None
        self.assertEqual(last.repeat, REPEAT_PENALTY)

    def test_new_cell_cap_prevents_infinite_farm(self) -> None:
        t = RewardTracker()
        t.best_distance = 100
        t.max_new_cell_awards = 2
        a = score_transition(
            bumped=False, at_exit=False, is_new_cell=True, action="FORWARD",
            x=0, y=0, exit_x=50, exit_y=50, tracker=t,
        )
        b = score_transition(
            bumped=False, at_exit=False, is_new_cell=True, action="FORWARD",
            x=1, y=0, exit_x=50, exit_y=50, tracker=t,
        )
        c = score_transition(
            bumped=False, at_exit=False, is_new_cell=True, action="FORWARD",
            x=2, y=0, exit_x=50, exit_y=50, tracker=t,
        )
        self.assertEqual(a.new_cell, NEW_CELL_BONUS)
        self.assertEqual(b.new_cell, NEW_CELL_BONUS)
        self.assertEqual(c.new_cell, 0.0)


if __name__ == "__main__":
    unittest.main()
