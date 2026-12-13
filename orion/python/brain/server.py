"""
ORION decision server.

Listens on TCP for JSON lines from the Java BrainClient.

Message types from Java:
  {"type":"reset","episode":1}
  {"type":"observation","x":1,"y":1,"heading":"E","front":2,...}
  {"type":"shutdown"}

Replies:
  {"type":"ack","message":"..."}
  {"type":"action","command":"FORWARD","reward":-1.0,"total_reward":-1.0,"done":false}
"""

from __future__ import annotations

import argparse
import json
import socket
import traceback
from typing import Any

from .decisions import decide, make_state
from .memory import Memory
from .q_learning import QLearningAgent
from .rewards import score_transition


DEFAULT_HOST = "127.0.0.1"
DEFAULT_PORT = 8765


class BrainSession:
    """One connected Java client / training run."""

    def __init__(self) -> None:
        self.memory = Memory()
        self.agent = QLearningAgent()
        self.total_reward = 0.0
        self.last_state: str | None = None
        self.last_action: str | None = None
        self.steps = 0

    def handle(self, message: dict[str, Any]) -> dict[str, Any]:
        msg_type = message.get("type", "")
        if msg_type == "reset":
            return self._reset(message)
        if msg_type == "observation":
            return self._observe(message)
        if msg_type == "shutdown":
            return {"type": "ack", "message": "bye"}
        return {"type": "error", "message": f"unknown type: {msg_type}"}

    def _reset(self, message: dict[str, Any]) -> dict[str, Any]:
        episode = int(message.get("episode", 1))
        if self.memory.episode > 0:
            self.agent.decay_epsilon()
        self.memory.reset(episode)
        self.total_reward = 0.0
        self.last_state = None
        self.last_action = None
        self.steps = 0
        print(
            f"[brain] Episode {episode} reset | epsilon={self.agent.epsilon:.3f} "
            f"| Q-states={self.agent.state_count()}"
        )
        return {
            "type": "ack",
            "message": f"episode {episode} ready",
            "epsilon": self.agent.epsilon,
            "q_states": self.agent.state_count(),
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
        # The first observation of an episode has no prior action, so no reward yet.
        if self.last_state is not None and self.last_action is not None:
            reward = score_transition(bumped=bumped, at_exit=at_exit, is_new_cell=is_new)
            self.total_reward += reward
            self.steps += 1
            self.agent.update(self.last_state, self.last_action, reward, state, done)
            self.memory.record(self.last_state, self.last_action, reward, state)

        if done:
            command = "STOP"
            print(
                f"[brain] EXIT reached in {self.steps} steps | "
                f"total_reward={self.total_reward:.1f} | visited={self.memory.visited_count()}"
            )
            self.last_state = None
            self.last_action = None
        else:
            command = decide(self.agent, message)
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
        }


def handle_client(conn: socket.socket, addr: tuple[str, int]) -> None:
    print(f"[brain] Connected: {addr}")
    session = BrainSession()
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


def serve(host: str = DEFAULT_HOST, port: int = DEFAULT_PORT) -> None:
    print(f"[brain] ORION decision server listening on {host}:{port}")
    print("[brain] Waiting for Java BrainClient...")
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as server:
        server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        server.bind((host, port))
        server.listen(1)
        while True:
            conn, addr = server.accept()
            handle_client(conn, addr)
            print("[brain] Ready for next connection...")


def main() -> None:
    parser = argparse.ArgumentParser(description="ORION Python decision server")
    parser.add_argument("--host", default=DEFAULT_HOST)
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    args = parser.parse_args()
    serve(args.host, args.port)


if __name__ == "__main__":
    main()
