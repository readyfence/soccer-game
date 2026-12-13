"""
ORION decision server — reinforcement learning brain (Q-learning).

Listens on TCP for JSON lines from the Java BrainClient.

Message types from Java:
  {"type":"reset","episode":1}
  {"type":"observation","x":1,"y":1,"heading":"E","front":2,...}
  {"type":"shutdown"}

Replies:
  {"type":"ack","message":"..."}
  {"type":"action","command":"FORWARD","reward":-1.0,"total_reward":-1.0,"done":false,
   "epsilon":0.2,"q_states":12,"updates":40}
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
from .rewards import score_transition


DEFAULT_HOST = "127.0.0.1"
DEFAULT_PORT = 8765
DEFAULT_Q_PATH = Path(__file__).resolve().parent.parent / "data" / "q_table.json"


class BrainSession:
    """One connected Java client / training run."""

    def __init__(self, q_path: Path | None = None, persist: bool = True) -> None:
        self.memory = Memory()
        self.agent = QLearningAgent()
        self.q_path = q_path or DEFAULT_Q_PATH
        self.persist = persist
        self.total_reward = 0.0
        self.last_state: str | None = None
        self.last_action: str | None = None
        self.steps = 0
        self.episode_results: list[dict[str, Any]] = []
        self.current_level = "default"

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

    def _reset(self, message: dict[str, Any]) -> dict[str, Any]:
        episode = int(message.get("episode", 1))
        level = str(message.get("level", "default"))
        if self.memory.episode > 0:
            self.agent.decay_epsilon()
            if self.persist:
                self.agent.save(self.q_path)
        # New harder maze → explore a bit more again.
        if level != self.current_level and self.current_level != "default":
            self.agent.epsilon = max(self.agent.epsilon, min(0.35, self.agent.epsilon + 0.12))
            print(f"[brain] Level changed {self.current_level} → {level}; epsilon bumped to {self.agent.epsilon:.3f}")
        self.current_level = level
        self.memory.reset(episode)
        self.total_reward = 0.0
        self.last_state = None
        self.last_action = None
        self.steps = 0
        print(
            f"[brain] RL episode {episode} | level={level} | epsilon={self.agent.epsilon:.3f} "
            f"| Q-states={self.agent.state_count()} | updates={self.agent.updates}"
        )
        return {
            "type": "ack",
            "message": f"RL episode {episode} ready ({level})",
            "epsilon": self.agent.epsilon,
            "q_states": self.agent.state_count(),
            "updates": self.agent.updates,
        }

    def _observe(self, message: dict[str, Any]) -> dict[str, Any]:
        x = int(message.get("x", 0))
        y = int(message.get("y", 0))
        at_exit = bool(message.get("at_exit", False))
        bumped = bool(message.get("bumped", False))
        is_new = self.memory.mark_visited(x, y)

        state = make_state(message)
        done = at_exit
        reward = 0.0

        # Learn from the previous transition now that we know the outcome.
        if self.last_state is not None and self.last_action is not None:
            reward = score_transition(bumped=bumped, at_exit=at_exit, is_new_cell=is_new)
            self.total_reward += reward
            self.steps += 1
            self.agent.update(self.last_state, self.last_action, reward, state, done)
            self.memory.record(self.last_state, self.last_action, reward, state)

        if done:
            command = "STOP"
            result = {
                "episode": self.memory.episode,
                "steps": self.steps,
                "reward": self.total_reward,
                "reached_exit": True,
            }
            self.episode_results.append(result)
            print(
                f"[brain] EXIT in {self.steps} steps | reward={self.total_reward:.1f} "
                f"| visited={self.memory.visited_count()} | Q-states={self.agent.state_count()}"
            )
            self._print_learning_curve()
            self.last_state = None
            self.last_action = None
            if self.persist:
                self.agent.save(self.q_path)
        else:
            # Do not walk onto a cell already visited this episode (unless stuck).
            command = decide(self.agent, message, visited=self.memory.visited)
            self.last_state = state
            self.last_action = command

        return {
            "type": "action",
            "command": command,
            "reward": reward,
            "total_reward": self.total_reward,
            "done": done,
            "visited": self.memory.visited_count(),
            "epsilon": self.agent.epsilon,
            "q_states": self.agent.state_count(),
            "updates": self.agent.updates,
            "learning": "q_learning",
        }

    def _shutdown(self) -> dict[str, Any]:
        if self.persist:
            self.agent.save(self.q_path)
            print(f"[brain] Saved Q-table → {self.q_path}")
        self._print_learning_curve(final=True)
        return {"type": "ack", "message": "bye"}

    def _print_learning_curve(self, final: bool = False) -> None:
        if not self.episode_results:
            return
        label = "Learning curve (steps to exit)" if final else "Progress so far"
        parts = [
            f"ep{r['episode']}={'EXIT:' + str(r['steps']) if r['reached_exit'] else 'fail'}"
            for r in self.episode_results[-12:]
        ]
        print(f"[brain] {label}: " + " | ".join(parts))


def handle_client(conn: socket.socket, addr: tuple[str, int], q_path: Path, persist: bool) -> None:
    print(f"[brain] Connected: {addr}")
    print("[brain] Algorithm: tabular Q-learning (reinforcement learning)")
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
    print("[brain] Method: Q-learning | rewards teach which moves work")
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
