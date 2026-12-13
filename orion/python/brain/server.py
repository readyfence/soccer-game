"""
ORION decision server — Q-learning brain with an intelligent reward system.

Protocol: one JSON object per line (see BrainClient on the Java side).
"""

from __future__ import annotations

import argparse
import json
import socket
import traceback
from pathlib import Path
from typing import Any

from .decisions import decide, make_state
from .memory import Memory
from .q_learning import QLearningAgent
from .rewards import RewardTracker, manhattan, score_transition


DEFAULT_HOST = "127.0.0.1"
DEFAULT_PORT = 8765
DEFAULT_Q_PATH = Path(__file__).resolve().parent.parent / "data" / "q_table.json"


class BrainSession:
    """One connected Java client / training run."""

    def __init__(self, q_path: Path | None = None, persist: bool = True) -> None:
        self.memory = Memory()
        self.agent = QLearningAgent()
        self.tracker = RewardTracker()
        self.q_path = q_path or DEFAULT_Q_PATH
        self.persist = persist
        self.total_reward = 0.0
        self.lifetime_reward = 0.0
        self.successful_completions = 0
        self.last_state: str | None = None
        self.last_action: str | None = None
        self.last_x: int | None = None
        self.last_y: int | None = None
        self.steps = 0
        self.episode_results: list[dict[str, Any]] = []
        self.current_level = "default"
        self.episode_finished = True
        self.fail_streak = 0

        if self.persist and self.agent.load(self.q_path):
            print(
                f"[brain] Loaded Q-table from {self.q_path} "
                f"({self.agent.state_count()} states, epsilon={self.agent.epsilon:.3f})"
            )
        else:
            print("[brain] Starting fresh Q-table (reinforcement learning from scratch)")

    def handle(self, message: dict[str, Any]) -> dict[str, Any]:
        msg_type = message.get("type", "")
        if msg_type == "reset":
            return self._reset(message)
        if msg_type == "observation":
            return self._observe(message)
        if msg_type == "shutdown":
            return self._shutdown()
        return {"type": "error", "message": f"unknown type: {msg_type}"}

    def _finalize_episode_if_needed(self, reached_exit: bool) -> None:
        if self.episode_finished or self.memory.episode <= 0:
            return
        result = {
            "episode": self.memory.episode,
            "steps": self.steps,
            "reward": self.total_reward,
            "reached_exit": reached_exit,
        }
        self.episode_results.append(result)
        if reached_exit:
            self.successful_completions += 1
            self.fail_streak = 0
        else:
            self.fail_streak += 1
        self.lifetime_reward += self.total_reward
        self.episode_finished = True
        self._print_learning_curve()

    def _reset(self, message: dict[str, Any]) -> dict[str, Any]:
        # If previous episode timed out without EXIT, record it as a failure.
        if not self.episode_finished and self.memory.episode > 0:
            self._finalize_episode_if_needed(reached_exit=False)

        episode = int(message.get("episode", 1))
        level = str(message.get("level", "default"))
        if self.memory.episode > 0:
            self.agent.decay_epsilon()
            if self.persist:
                self.agent.save(self.q_path)
        if level != self.current_level and self.current_level != "default":
            self.agent.epsilon = max(self.agent.epsilon, min(0.40, self.agent.epsilon + 0.18))
            self.fail_streak = 0
            print(f"[brain] Level changed {self.current_level} → {level}; epsilon bumped to {self.agent.epsilon:.3f}")
        # Recovery: after a dry spell of fails, explore more so ORION does not stall.
        elif self.fail_streak > 0 and self.fail_streak % 5 == 0:
            before = self.agent.epsilon
            self.agent.epsilon = max(self.agent.epsilon, min(0.40, self.agent.epsilon + 0.15))
            if self.agent.epsilon > before + 1e-9:
                print(
                    f"[brain] Fail streak {self.fail_streak} — explore more "
                    f"(epsilon {before:.3f} → {self.agent.epsilon:.3f})"
                )
        self.current_level = level
        self.memory.reset(episode)
        self.tracker.reset()
        self.total_reward = 0.0
        self.last_state = None
        self.last_action = None
        self.last_x = None
        self.last_y = None
        self.steps = 0
        self.episode_finished = False
        print(
            f"[brain] RL episode {episode} | level={level} | epsilon={self.agent.epsilon:.3f} "
            f"| Q-states={self.agent.state_count()} | completions={self.successful_completions} "
            f"| lifetime_reward={self.lifetime_reward:.1f}"
        )
        return {
            "type": "ack",
            "message": f"RL episode {episode} ready ({level})",
            "epsilon": self.agent.epsilon,
            "q_states": self.agent.state_count(),
            "updates": self.agent.updates,
            "lifetime_reward": self.lifetime_reward,
            "completions": self.successful_completions,
        }

    def _observe(self, message: dict[str, Any]) -> dict[str, Any]:
        x = int(message.get("x", 0))
        y = int(message.get("y", 0))
        at_exit = bool(message.get("at_exit", False))
        bumped = bool(message.get("bumped", False))
        front = int(message.get("front", 0))
        exit_x = message.get("exit_x")
        exit_y = message.get("exit_y")
        exit_x_i = int(exit_x) if exit_x is not None else None
        exit_y_i = int(exit_y) if exit_y is not None else None

        is_new = self.memory.mark_visited(x, y)
        if self.tracker.best_distance is None and exit_x_i is not None and exit_y_i is not None:
            self.tracker.best_distance = manhattan(x, y, exit_x_i, exit_y_i)

        state = make_state(message)
        done = at_exit
        reward = 0.0
        breakdown = None

        if self.last_state is not None and self.last_action is not None:
            breakdown = score_transition(
                bumped=bumped,
                at_exit=at_exit,
                is_new_cell=is_new,
                action=self.last_action,
                x=x,
                y=y,
                exit_x=exit_x_i,
                exit_y=exit_y_i,
                tracker=self.tracker,
                front_open=front > 0,
            )
            reward = breakdown.total
            self.total_reward += reward
            self.steps += 1
            self.agent.update(self.last_state, self.last_action, reward, state, done)
            self.memory.record(self.last_state, self.last_action, reward, state)

        if done:
            command = "STOP"
            self._finalize_episode_if_needed(reached_exit=True)
            print(
                f"[brain] EXIT in {self.steps} steps | reward={self.total_reward:.1f} "
                f"| visited={self.memory.visited_count()} | completions={self.successful_completions} "
                f"| lifetime_reward={self.lifetime_reward:.1f}"
            )
            self.last_state = None
            self.last_action = None
            if self.persist:
                self.agent.save(self.q_path)
        else:
            # After a long fail streak, allow revisits so ORION can escape traps.
            command = decide(
                self.agent,
                message,
                visited=self.memory.visited,
                avoid_revisits=self.fail_streak < 8,
            )
            self.last_state = state
            self.last_action = command
            self.last_x = x
            self.last_y = y

        reply: dict[str, Any] = {
            "type": "action",
            "command": command,
            "reward": reward,
            "total_reward": self.total_reward,
            "lifetime_reward": self.lifetime_reward,
            "completions": self.successful_completions,
            "done": done,
            "visited": self.memory.visited_count(),
            "epsilon": self.agent.epsilon,
            "q_states": self.agent.state_count(),
            "updates": self.agent.updates,
            "learning": "q_learning",
            "progress_awards": self.tracker.progress_awards,
            "new_cells": self.tracker.new_cells_awarded,
        }
        if breakdown is not None:
            reply["breakdown"] = breakdown.as_dict()
        return reply

    def _shutdown(self) -> dict[str, Any]:
        if not self.episode_finished and self.memory.episode > 0:
            self._finalize_episode_if_needed(reached_exit=False)
        if self.persist:
            self.agent.save(self.q_path)
            print(f"[brain] Saved Q-table → {self.q_path}")
        self._print_learning_curve(final=True)
        return {
            "type": "ack",
            "message": "bye",
            "lifetime_reward": self.lifetime_reward,
            "completions": self.successful_completions,
        }

    def _print_learning_curve(self, final: bool = False) -> None:
        if not self.episode_results:
            return
        label = "Learning curve" if final else "Progress so far"
        parts = []
        for r in self.episode_results[-12:]:
            tag = f"EXIT:{r['steps']}" if r["reached_exit"] else "fail"
            parts.append(f"ep{r['episode']}={tag}/r{r['reward']:.0f}")
        print(
            f"[brain] {label}: "
            + " | ".join(parts)
            + f" || completions={self.successful_completions} lifetime={self.lifetime_reward:.1f}"
        )


def handle_client(conn: socket.socket, addr: tuple[str, int], q_path: Path, persist: bool) -> None:
    print(f"[brain] Connected: {addr}")
    print("[brain] Algorithm: tabular Q-learning + anti-exploit reward system")
    session = BrainSession(q_path=q_path, persist=persist)
    with conn:
        conn_file = conn.makefile("rwb")
        try:
            while True:
                raw = conn_file.readline()
                if not raw:
                    break
                line = raw.decode("utf-8").strip()
                if not line:
                    continue
                try:
                    message = json.loads(line)
                except json.JSONDecodeError as e:
                    reply = {"type": "error", "message": f"bad json: {e}"}
                else:
                    reply = session.handle(message)
                    if message.get("type") == "shutdown":
                        conn_file.write((json.dumps(reply) + "\n").encode("utf-8"))
                        conn_file.flush()
                        break
                conn_file.write((json.dumps(reply) + "\n").encode("utf-8"))
                conn_file.flush()
        except Exception:
            traceback.print_exc()
        finally:
            print(f"[brain] Disconnected: {addr}")


def serve(
    host: str = DEFAULT_HOST,
    port: int = DEFAULT_PORT,
    q_path: Path = DEFAULT_Q_PATH,
    persist: bool = True,
) -> None:
    print(f"[brain] ORION RL server listening on {host}:{port}")
    print("[brain] Rewards: exit+100 new+3 progress+5 wall-10 repeat-2 idle-3")
    print("[brain] Waiting for Java BrainClient...")
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as server:
        server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        server.bind((host, port))
        server.listen(1)
        while True:
            conn, addr = server.accept()
            handle_client(conn, addr, q_path=q_path, persist=persist)
            print("[brain] Ready for next connection...")


def main() -> None:
    parser = argparse.ArgumentParser(description="ORION Python RL decision server (Q-learning)")
    parser.add_argument("--host", default=DEFAULT_HOST)
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    parser.add_argument("--q-table", default=str(DEFAULT_Q_PATH), help="Where to save/load the Q-table")
    parser.add_argument("--fresh", action="store_true", help="Ignore any saved Q-table and start over")
    parser.add_argument("--no-persist", action="store_true", help="Do not save the Q-table")
    args = parser.parse_args()

    q_path = Path(args.q_table)
    if args.fresh and q_path.exists():
        q_path.unlink()
        print(f"[brain] Deleted old Q-table at {q_path}")

    serve(args.host, args.port, q_path=q_path, persist=not args.no_persist)


if __name__ == "__main__":
    main()
