"""Quick checks for the ORION Python brain (stdlib unittest)."""

from __future__ import annotations

import unittest

from brain.decisions import make_state
from brain.memory import Memory
from brain.q_learning import QLearningAgent
from brain.rewards import score_transition
from brain.server import BrainSession


class BrainTests(unittest.TestCase):
    def test_reward_exit_is_large(self) -> None:
        reward = score_transition(bumped=False, at_exit=True, is_new_cell=True)
        self.assertGreater(reward, 50)

    def test_revisit_is_worse_than_new_cell(self) -> None:
        fresh = score_transition(bumped=False, at_exit=False, is_new_cell=True)
        again = score_transition(bumped=False, at_exit=False, is_new_cell=False)
        self.assertGreater(fresh, again)

    def test_memory_marks_new_cells(self) -> None:
        mem = Memory()
        self.assertTrue(mem.mark_visited(1, 1))
        self.assertFalse(mem.mark_visited(1, 1))
        self.assertEqual(mem.visited_count(), 1)

    def test_q_learning_updates(self) -> None:
        agent = QLearningAgent(epsilon=0.0)
        before = agent.q["s"]["FORWARD"]
        agent.update("s", "FORWARD", 10.0, "s2", done=True)
        self.assertGreater(agent.q["s"]["FORWARD"], before)

    def test_state_key_stable(self) -> None:
        obs = {"x": 1, "y": 2, "heading": "E", "front": 0, "left": 3, "right": 1}
        self.assertEqual(make_state(obs), "1,2,E,F0,L2+,R1")

    def test_session_reaches_stop_on_exit(self) -> None:
        session = BrainSession()
        session.handle({"type": "reset", "episode": 1})
        first = session.handle(
            {
                "type": "observation",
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
        self.assertIn(first["command"], {"FORWARD", "TURN_LEFT", "TURN_RIGHT"})
        done = session.handle(
            {
                "type": "observation",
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


if __name__ == "__main__":
    unittest.main()
