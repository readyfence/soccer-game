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

    def test_items_bonus_and_miss_penalty(self) -> None:
        clean = grade_clear(
            steps=12, shortest=12, wasted_revisits=0, trap_hits=0,
            items_collected=3, items_total=3,
        )
        self.assertEqual(clean.item_bonus, 15)
        self.assertEqual(clean.item_miss_penalty, 0)
        self.assertEqual(clean.score, 100)  # 100+15 capped
        missed = grade_clear(
            steps=12, shortest=12, wasted_revisits=0, trap_hits=0,
            items_collected=1, items_total=3,
        )
        self.assertEqual(missed.item_bonus, 5)
        self.assertEqual(missed.item_miss_penalty, 16)
        self.assertEqual(missed.score, 89)  # 100+5-16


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

    def test_pit_memory_survives_reset_same_layout(self) -> None:
        mem = Memory()
        mem.note_trap(3, 3)
        mem.reset(episode=2)
        self.assertTrue(mem.is_known_trap(3, 3))
        mem.clear_traps()
        self.assertFalse(mem.is_known_trap(3, 3))


class LandmarkCameraTests(unittest.TestCase):
    def test_dead_end_landmark_reentry_penalized(self) -> None:
        mem = Memory()
        mem.note_landmark(
            landmark_id="L1",
            signature="L1|★|coral|2,1",
            symbol="★",
            color="coral",
            x=2,
            y=1,
        )
        mem.mark_dead_end(3, 1)  # tags last landmark as dead-end spur
        self.assertTrue(mem.is_dead_end_landmark("L1|★|coral|2,1"))
        # Re-enter the tagged landmark without backtracking → grade hit.
        mem.note_landmark(
            landmark_id="L1",
            signature="L1|★|coral|2,1",
            symbol="★",
            color="coral",
            x=2,
            y=1,
            is_backtrack=False,
        )
        self.assertEqual(mem.dead_end_reentries, 1)
        g = grade_clear(
            steps=20, shortest=10, wasted_revisits=0, trap_hits=0, dead_end_reentries=1
        )
        self.assertEqual(g.dead_end_penalty, 5)
        self.assertEqual(g.score, g.base - 5)

    def test_nav_avoids_forward_into_known_dead_end_cell(self) -> None:
        mem = Memory()
        mem.mark_visited(1, 1)
        mem.mark_dead_end(2, 1)  # tip ahead
        obs = {
            "x": 1,
            "y": 1,
            "heading": "E",
            "front": 2,
            "left": 1,
            "right": 1,
        }
        actions = suggest_actions(obs, memory=mem, avoid_revisits=True)
        self.assertNotIn("FORWARD", actions)
        self.assertTrue(actions)

    def test_through_path_landmark_not_falsely_tagged(self) -> None:
        mem = Memory()
        mem.note_landmark(
            landmark_id="L2",
            signature="sig-path",
            symbol="●",
            color="sky",
            x=5,
            y=1,
        )
        # Dead end far away must not tag the through-path landmark.
        mem.mark_dead_end(1, 3)
        self.assertFalse(mem.is_dead_end_landmark("sig-path"))
        obs = {
            "x": 5,
            "y": 1,
            "heading": "S",
            "front": 2,
            "left": 1,
            "right": 0,
            "landmark_signature": "sig-path",
        }
        actions = suggest_actions(obs, memory=mem, avoid_revisits=True)
        self.assertIn("FORWARD", actions)

    def test_landmark_album_survives_episode_reset(self) -> None:
        mem = Memory()
        mem.note_landmark(
            landmark_id="L2",
            signature="sig-keep",
            symbol="●",
            color="sky",
            x=4,
            y=2,
        )
        mem.reset(episode=3)
        self.assertIn("sig-keep", mem.landmark_album)
        mem.clear_landmarks()
        self.assertEqual(len(mem.landmark_album), 0)


class VacuumDebrisTests(unittest.TestCase):
    def test_debris_map_tracks_seen_and_collected(self) -> None:
        mem = Memory()
        mem.note_debris_sighting(item_id="D1", kind="dust", x=3, y=2)
        mem.note_debris_sighting(item_id="D2", kind="crumb", x=5, y=4)
        self.assertEqual(len(mem.uncollected_debris()), 2)
        mem.mark_debris_collected("D1", kind="dust", x=3, y=2)
        self.assertEqual(mem.items_collected, 1)
        self.assertEqual(len(mem.uncollected_debris()), 1)
        nearest = mem.nearest_uncollected(4, 4)
        self.assertIsNotNone(nearest)
        self.assertEqual(nearest.id, "D2")

    def test_vacuum_offered_when_item_here(self) -> None:
        mem = Memory()
        mem.mark_visited(1, 1)
        obs = {
            "x": 1,
            "y": 1,
            "heading": "E",
            "front": 2,
            "left": 0,
            "right": 0,
            "item_here": True,
        }
        actions = suggest_actions(obs, memory=mem, avoid_revisits=True)
        self.assertIn("VACUUM", actions)

    def test_debris_locations_survive_reset(self) -> None:
        mem = Memory()
        mem.note_debris_sighting(item_id="D9", kind="debris", x=2, y=2)
        mem.mark_debris_collected("D9")
        mem.reset(episode=4)
        self.assertIn("D9", mem.debris_map)
        self.assertFalse(mem.debris_map["D9"].collected)
        self.assertEqual(mem.items_collected, 0)


if __name__ == "__main__":
    unittest.main()
