"""Lots of checks for the ORION Python brain (stdlib unittest)."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from brain.decisions import cell_ahead, decide, make_state, suggest_actions
from brain.memory import Memory
from brain.q_learning import ACTIONS, QLearningAgent
from brain.rewards import (
    BUMP_PENALTY,
    EXIT_REWARD,
    NEW_CELL_BONUS,
    REVISIT_PENALTY,
    STEP_COST,
    score_transition,
)
from brain.server import BrainSession


class RewardTests(unittest.TestCase):
    def test_exit_reward_is_large(self) -> None:
        reward = score_transition(bumped=False, at_exit=True, is_new_cell=True)
        self.assertGreater(reward, 50)
        self.assertEqual(reward, STEP_COST + EXIT_REWARD)

    def test_bump_hurts(self) -> None:
        clear = score_transition(bumped=False, at_exit=False, is_new_cell=True)
        bumped = score_transition(bumped=True, at_exit=False, is_new_cell=True)
        self.assertLess(bumped, clear)
        self.assertLess(bumped, STEP_COST + NEW_CELL_BONUS + BUMP_PENALTY + 1)

    def test_revisit_worse_than_new_cell(self) -> None:
        fresh = score_transition(bumped=False, at_exit=False, is_new_cell=True)
        again = score_transition(bumped=False, at_exit=False, is_new_cell=False)
        self.assertGreater(fresh, again)
        self.assertEqual(again, STEP_COST + REVISIT_PENALTY)


class MemoryTests(unittest.TestCase):
    def test_marks_new_cells(self) -> None:
        mem = Memory()
        self.assertTrue(mem.mark_visited(1, 1))
        self.assertFalse(mem.mark_visited(1, 1))
        self.assertEqual(mem.visited_count(), 1)

    def test_reset_clears(self) -> None:
        mem = Memory()
        mem.mark_visited(2, 2)
        mem.reset(3)
        self.assertEqual(mem.visited_count(), 0)
        self.assertEqual(mem.episode, 3)

    def test_record_history(self) -> None:
        mem = Memory()
        mem.record("s", "FORWARD", -1.0, "s2")
        self.assertEqual(len(mem.history), 1)


class QLearningTests(unittest.TestCase):
    def test_update_increases_on_positive_reward(self) -> None:
        agent = QLearningAgent(epsilon=0.0)
        before = agent.q["s"]["FORWARD"]
        agent.update("s", "FORWARD", 10.0, "s2", done=True)
        self.assertGreater(agent.q["s"]["FORWARD"], before)
        self.assertEqual(agent.updates, 1)

    def test_epsilon_greedy_exploits_when_epsilon_zero(self) -> None:
        agent = QLearningAgent(epsilon=0.0)
        agent.q["s"]["TURN_LEFT"] = 5.0
        agent.q["s"]["FORWARD"] = 1.0
        agent.q["s"]["TURN_RIGHT"] = 0.0
        self.assertEqual(agent.choose_action("s"), "TURN_LEFT")

    def test_decay_epsilon_floors(self) -> None:
        agent = QLearningAgent(epsilon=0.05, epsilon_decay=0.5, epsilon_min=0.02)
        agent.decay_epsilon()
        self.assertGreaterEqual(agent.epsilon, 0.02)

    def test_save_and_load_roundtrip(self) -> None:
        agent = QLearningAgent(epsilon=0.2)
        agent.update("L1|1,1,E,F1,L0,R2+", "FORWARD", 3.0, "next", done=False)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "q.json"
            agent.save(path)
            loaded = QLearningAgent()
            self.assertTrue(loaded.load(path))
            self.assertEqual(loaded.q["L1|1,1,E,F1,L0,R2+"]["FORWARD"], agent.q["L1|1,1,E,F1,L0,R2+"]["FORWARD"])
            self.assertAlmostEqual(loaded.epsilon, 0.2)

    def test_actions_constant(self) -> None:
        self.assertEqual(set(ACTIONS), {"FORWARD", "TURN_LEFT", "TURN_RIGHT"})


class DecisionTests(unittest.TestCase):
    def test_state_includes_level(self) -> None:
        obs = {
            "level": "level1-open",
            "x": 1,
            "y": 2,
            "heading": "E",
            "front": 0,
            "left": 3,
            "right": 1,
        }
        self.assertEqual(make_state(obs), "level1-open|1,2,E,F0,L2+,R1")

    def test_state_buckets_distances(self) -> None:
        obs = {"level": "x", "x": 0, "y": 0, "heading": "N", "front": 5, "left": 1, "right": 0}
        self.assertIn("F2+", make_state(obs))
        self.assertIn("L1", make_state(obs))
        self.assertIn("R0", make_state(obs))

    def test_suggest_actions_blocks_wall(self) -> None:
        obs = {"x": 1, "y": 1, "heading": "E", "front": 0, "left": 1, "right": 1}
        self.assertNotIn("FORWARD", suggest_actions(obs, visited=set()))

    def test_suggest_actions_avoids_visited_ahead(self) -> None:
        obs = {"x": 1, "y": 1, "heading": "E", "front": 2, "left": 1, "right": 1}
        visited = {(2, 1)}  # cell ahead
        actions = suggest_actions(obs, visited=visited)
        self.assertNotIn("FORWARD", actions)
        self.assertIn("TURN_LEFT", actions)

    def test_suggest_actions_allows_backtrack_in_dead_end(self) -> None:
        obs = {"x": 1, "y": 1, "heading": "E", "front": 2, "left": 0, "right": 0}
        visited = {(2, 1)}
        actions = suggest_actions(obs, visited=visited)
        self.assertIn("FORWARD", actions)

    def test_cell_ahead(self) -> None:
        self.assertEqual(cell_ahead(1, 1, "E"), (2, 1))
        self.assertEqual(cell_ahead(1, 1, "N"), (1, 0))

    def test_decide_returns_valid_action(self) -> None:
        agent = QLearningAgent(epsilon=1.0)
        cmd = decide(
            agent,
            {"level": "l", "x": 1, "y": 1, "heading": "E", "front": 2, "left": 1, "right": 1},
            visited=set(),
        )
        self.assertIn(cmd, ACTIONS)


class SessionTests(unittest.TestCase):
    def test_session_stops_on_exit(self) -> None:
        session = BrainSession(persist=False)
        session.handle({"type": "reset", "episode": 1, "level": "level1-open"})
        first = session.handle(
            {
                "type": "observation",
                "level": "level1-open",
                "x": 1,
                "y": 1,
                "heading": "E",
                "front": 2,
                "left": 0,
                "right": 1,
                "at_exit": False,
                "bumped": False,
                "step": 1,
            }
        )
        self.assertIn(first["command"], ACTIONS)
        done = session.handle(
            {
                "type": "observation",
                "level": "level1-open",
                "x": 2,
                "y": 1,
                "heading": "E",
                "front": 1,
                "left": 0,
                "right": 0,
                "at_exit": True,
                "bumped": False,
                "step": 2,
            }
        )
        self.assertEqual(done["command"], "STOP")
        self.assertTrue(done["done"])
        self.assertGreater(done["total_reward"], 0)

    def test_first_observation_has_zero_reward(self) -> None:
        session = BrainSession(persist=False)
        session.handle({"type": "reset", "episode": 1, "level": "level1-open"})
        first = session.handle(
            {
                "type": "observation",
                "level": "level1-open",
                "x": 1,
                "y": 1,
                "heading": "E",
                "front": 1,
                "left": 0,
                "right": 0,
                "at_exit": False,
                "bumped": False,
                "step": 1,
            }
        )
        self.assertEqual(first["reward"], 0.0)

    def test_level_change_bumps_epsilon(self) -> None:
        session = BrainSession(persist=False)
        session.agent.epsilon = 0.1
        session.current_level = "level1-open"
        session.memory.episode = 1
        reply = session.handle({"type": "reset", "episode": 2, "level": "level2-easy"})
        self.assertGreaterEqual(reply["epsilon"], 0.1)


class SimulatedClearTests(unittest.TestCase):
    """Tiny grid clear: prove the learner can reach exit on a trivial path."""

    def test_greedy_agent_can_be_taught_short_path(self) -> None:
        agent = QLearningAgent(epsilon=0.0, alpha=0.8, gamma=0.9)
        # Teach: from start, FORWARD is best, then FORWARD again to exit.
        s0 = "level1-open|1,1,E,F2+,L0,R1"
        s1 = "level1-open|2,1,E,F1,L0,R0"
        s2 = "level1-open|3,1,E,F0,L0,R0"
        for _ in range(20):
            agent.update(s0, "FORWARD", -0.5, s1, done=False)
            agent.update(s1, "FORWARD", 99.0, s2, done=True)
        self.assertEqual(agent.choose_action(s0), "FORWARD")
        self.assertEqual(agent.choose_action(s1), "FORWARD")


if __name__ == "__main__":
    unittest.main()
