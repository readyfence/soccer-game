"""
ORION decision server — Q-learning brain with memory, traps, vacuum, and honest grading.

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
from .grading import SchoolGrade, grade_clear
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
        self.current_seed: int | None = None
        self.episode_finished = True
        self.fail_streak = 0
        self.shortest_hint: int | None = None
        self.last_grade: SchoolGrade | None = None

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
        grade = None
        if reached_exit:
            shortest = self.shortest_hint or max(1, self.steps)
            grade = grade_clear(
                steps=self.steps,
                shortest=shortest,
                wasted_revisits=self.memory.wasted_revisits,
                trap_hits=self.memory.trap_hits,
                dead_end_reentries=self.memory.dead_end_reentries,
                items_collected=self.memory.items_collected,
                items_total=self.memory.items_total,
            )
            self.last_grade = grade
        result = {
            "episode": self.memory.episode,
            "steps": self.steps,
            "reward": self.total_reward,
            "reached_exit": reached_exit,
            "grade": grade.as_dict() if grade else None,
            "items": f"{self.memory.items_collected}/{self.memory.items_total}",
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
        if not self.episode_finished and self.memory.episode > 0:
            self._finalize_episode_if_needed(reached_exit=False)

        episode = int(message.get("episode", 1))
        level = str(message.get("level", "default"))
        seed_raw = message.get("seed")
        seed = int(seed_raw) if seed_raw is not None else None
        # Only clear pit/landmark memory when the layout actually changes.
        layout_changed = level != self.current_level or (
            seed is not None and self.current_seed is not None and seed != self.current_seed
        )
        # First episode of a run: adopt seed without treating as a changeover wipe.
        if self.current_seed is None and seed is not None:
            self.current_seed = seed

        if self.memory.episode > 0:
            self.agent.decay_epsilon()
            if self.persist:
                self.agent.save(self.q_path)
        if layout_changed and self.current_level != "default":
            self.agent.epsilon = max(self.agent.epsilon, min(0.40, self.agent.epsilon + 0.18))
            self.fail_streak = 0
            self.memory.clear_traps()
            self.memory.clear_landmarks()
            self.memory.clear_debris()
            self.memory.write_album_file()
            print(
                f"[brain] Level/layout changed {self.current_level}/{self.current_seed} → {level}/{seed}; "
                f"epsilon bumped to {self.agent.epsilon:.3f}; pit+landmark+debris memory cleared"
            )
        elif self.fail_streak > 0 and self.fail_streak % 5 == 0:
            before = self.agent.epsilon
            self.agent.epsilon = max(self.agent.epsilon, min(0.40, self.agent.epsilon + 0.15))
            if self.agent.epsilon > before + 1e-9:
                print(
                    f"[brain] Fail streak {self.fail_streak} — explore more "
                    f"(epsilon {before:.3f} → {self.agent.epsilon:.3f})"
                )
        self.current_level = level
        if seed is not None:
            self.current_seed = seed
        self.memory.reset(episode)
        self.tracker.reset()
        self.total_reward = 0.0
        self.last_state = None
        self.last_action = None
        self.last_x = None
        self.last_y = None
        self.steps = 0
        self.episode_finished = False
        self.last_grade = None
        shortest = message.get("shortest")
        self.shortest_hint = int(shortest) if shortest is not None else None
        print(
            f"[brain] RL episode {episode} | level={level} seed={self.current_seed} | "
            f"epsilon={self.agent.epsilon:.3f} | Q-states={self.agent.state_count()} | "
            f"completions={self.successful_completions} | known_pits={len(self.memory.known_traps)} | "
            f"lifetime_reward={self.lifetime_reward:.1f}"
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
        on_trap = bool(message.get("on_trap", False)) or bool(message.get("trap_hit", False))
        front = int(message.get("front", 0))
        exit_x = message.get("exit_x")
        exit_y = message.get("exit_y")
        exit_x_i = int(exit_x) if exit_x is not None else None
        exit_y_i = int(exit_y) if exit_y is not None else None
        if message.get("shortest") is not None:
            self.shortest_hint = int(message["shortest"])

        # Only count visits when ORION actually moves. Turning in place is NOT a revisit
        # (old bug: every TURN observation re-hit the same cell and capped revisit −40 → F's).
        moved = self.last_x is None or self.last_y is None or (x, y) != (self.last_x, self.last_y)
        is_new = False
        is_backtrack = False
        if moved:
            prev = self.memory.previous_cell()
            is_backtrack = prev is not None and (x, y) == prev and self.last_action == "FORWARD"
            is_new = self.memory.mark_visited(x, y, is_backtrack=is_backtrack)
        elif (x, y) not in self.memory.visited:
            # First observation of an episode (reset leaves last_x None usually, but be safe).
            is_new = self.memory.mark_visited(x, y, is_backtrack=False)

        if on_trap and moved:
            self.memory.note_trap(x, y)

        # Camera landmark photo — only when we step onto the cell (not every turn-in-place).
        if moved and (message.get("has_landmark") or message.get("landmark_signature")):
            sig = str(message.get("landmark_signature") or "")
            if sig:
                self.memory.note_landmark(
                    landmark_id=str(message.get("landmark_id") or "?"),
                    signature=sig,
                    symbol=str(message.get("landmark_symbol") or "?"),
                    color=str(message.get("landmark_color") or "slate"),
                    x=x,
                    y=y,
                    is_backtrack=is_backtrack,
                )
                self.memory.write_album_file()

        # Debris map: remember piles we can see / just scooped.
        for raw in message.get("items") or []:
            if not isinstance(raw, dict):
                continue
            iid = str(raw.get("id") or "")
            if not iid:
                continue
            self.memory.note_debris_sighting(
                item_id=iid,
                kind=str(raw.get("kind") or "debris"),
                x=int(raw.get("x", x)),
                y=int(raw.get("y", y)),
                collected=bool(raw.get("collected", False)),
            )
        for raw in message.get("just_picked") or []:
            if not isinstance(raw, dict):
                continue
            iid = str(raw.get("id") or "")
            if not iid:
                continue
            self.memory.mark_debris_collected(
                iid,
                kind=str(raw.get("kind") or "debris"),
                x=int(raw.get("x", x)),
                y=int(raw.get("y", y)),
            )
        if message.get("items_total") is not None or message.get("items_collected") is not None:
            self.memory.sync_item_counts(
                int(message.get("items_collected", self.memory.items_collected)),
                int(message.get("items_total", self.memory.items_total)),
            )

        if self.tracker.best_distance is None and exit_x_i is not None and exit_y_i is not None:
            self.tracker.best_distance = manhattan(x, y, exit_x_i, exit_y_i)

        state = make_state(message)
        items_remaining = int(message.get("items_remaining", max(0, self.memory.items_total - self.memory.items_collected)))
        # Prefer collecting known crumbs before finishing — but still allow exit with a miss penalty.
        want_chores = items_remaining > 0 and (
            bool(self.memory.uncollected_debris())
            or bool(message.get("item_here"))
            or bool(message.get("item_ahead"))
        )
        done = at_exit and not want_chores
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
                on_trap=on_trap,
            )
            reward = breakdown.total
            self.total_reward += reward
            self.steps += 1
            self.agent.update(self.last_state, self.last_action, reward, state, done)
            self.memory.record(self.last_state, self.last_action, reward, state)

        if done:
            command = "STOP"
            self._finalize_episode_if_needed(reached_exit=True)
            grade = self.last_grade
            print(
                f"[brain] EXIT in {self.steps} steps | reward={self.total_reward:.1f} "
                f"| visited={self.memory.visited_count()} | traps={self.memory.trap_hits} "
                f"| wasted_revisits={self.memory.wasted_revisits} "
                f"| dead_end_reentries={self.memory.dead_end_reentries} "
                f"| items={self.memory.items_collected}/{self.memory.items_total} "
                f"| album={len(self.memory.landmark_album)} "
                f"| completions={self.successful_completions}"
            )
            if grade is not None:
                print(f"[brain] GRADE {grade.log_line()}")
            self.last_state = None
            self.last_action = None
            if self.persist:
                self.agent.save(self.q_path)
        else:
            # Always respect memory for revisits / traps — never disable it.
            command = decide(
                self.agent,
                message,
                memory=self.memory,
                avoid_revisits=True,
            )
            # If still on the exit with crumbs left, never STOP — keep chore-hunting.
            if at_exit and want_chores and command == "STOP":
                command = "TURN_LEFT"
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
            "wasted_revisits": self.memory.wasted_revisits,
            "trap_hits": self.memory.trap_hits,
            "known_traps": len(self.memory.known_traps),
            "dead_ends": len(self.memory.dead_ends),
            "dead_end_reentries": self.memory.dead_end_reentries,
            "landmark_album": self.memory.album_list(),
            "items_collected": self.memory.items_collected,
            "items_total": self.memory.items_total,
            "debris_map": self.memory.debris_list(),
        }
        if breakdown is not None:
            reply["breakdown"] = breakdown.as_dict()
        if self.last_grade is not None and done:
            reply["grade"] = self.last_grade.as_dict()
            reply["school_score"] = self.last_grade.score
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
            if r["reached_exit"]:
                g = r.get("grade") or {}
                tag = f"EXIT:{r['steps']}/s{g.get('score', '?')}"
            else:
                tag = "fail"
            parts.append(f"ep{r['episode']}={tag}/r{r['reward']:.0f}")
        print(
            f"[brain] {label}: "
            + " | ".join(parts)
            + f" || completions={self.successful_completions} lifetime={self.lifetime_reward:.1f}"
        )


def handle_client(conn: socket.socket, addr: tuple[str, int], q_path: Path, persist: bool) -> None:
    print(f"[brain] Connected: {addr}")
    print("[brain] Algorithm: tabular Q-learning + memory/traps/vacuum + honest grading")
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
    print("[brain] Rewards: exit+100 new+3 progress+5 wall-10 trap-10 repeat-2 idle-3")
    print("[brain] Memory: avoid revisits except dead-end backtrack; remember traps; vacuum crumbs first")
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
