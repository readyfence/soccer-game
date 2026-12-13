"""
Decision helpers for ORION.

Builds a compact state key and chooses an action.

Memory rules:
  - Never walk onto a cell already visited unless backtracking out of a dead end.
  - Never walk onto a remembered pit (learned only after a hit — no foresight).
  - If the camera recognizes a landmark already tagged as leading to a dead end,
    do not FORWARD deeper into it (turn / backtrack instead).
  - Prefer steering toward the known exit (BFS on explored corridors).
  - Backtracking is only allowed when the current cell is a dead end
    (no open unvisited / non-trap options left).
  - Vacuum/items removed (v5-no-items).
"""

from __future__ import annotations

from .memory import Memory
from .q_learning import QLearningAgent


def make_state(observation: dict) -> str:
    """
    Turn sensor + pose info into a short key for the Q-table.

    Distance buckets:
      0  -> "0"
      1  -> "1"
      2+ -> "2+"
    """

    def bucket(distance: int) -> str:
        if distance <= 0:
            return "0"
        if distance == 1:
            return "1"
        return "2+"

    level = str(observation.get("level", "default"))
    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    heading = str(observation.get("heading", "N"))
    front = bucket(int(observation.get("front", 0)))
    left = bucket(int(observation.get("left", 0)))
    right = bucket(int(observation.get("right", 0)))
    return f"{level}|{x},{y},{heading},F{front},L{left},R{right}"


def cell_ahead(x: int, y: int, heading: str) -> tuple[int, int]:
    heading = heading.upper()
    if heading == "N":
        return x, y - 1
    if heading == "E":
        return x + 1, y
    if heading == "S":
        return x, y + 1
    if heading == "W":
        return x - 1, y
    return x, y


def _turn_heading(heading: str, turn: str) -> str:
    order = "NESW"
    heading = heading.upper()
    if heading not in order:
        return heading
    idx = order.index(heading)
    if turn == "TURN_LEFT":
        return order[(idx - 1) % 4]
    if turn == "TURN_RIGHT":
        return order[(idx + 1) % 4]
    return heading


def _heading_toward(x: int, y: int, tx: int, ty: int) -> str | None:
    """Preferred compass heading to move closer to (tx, ty)."""
    dx = tx - x
    dy = ty - y
    if abs(dx) >= abs(dy) and dx != 0:
        return "E" if dx > 0 else "W"
    if dy != 0:
        return "S" if dy > 0 else "N"
    return None


def _manhattan(x: int, y: int, tx: int, ty: int) -> int:
    return abs(tx - x) + abs(ty - y)


def _open_headings(observation: dict) -> dict[str, bool]:
    """Which absolute compass headings look open from relative front/left/right sensors."""
    heading = str(observation.get("heading", "N")).upper()
    front = int(observation.get("front", 0)) > 0
    left = int(observation.get("left", 0)) > 0
    right = int(observation.get("right", 0)) > 0
    order = "NESW"
    if heading not in order:
        return {}
    i = order.index(heading)
    return {
        heading: front,
        order[(i - 1) % 4]: left,
        order[(i + 1) % 4]: right,
    }


def suggest_actions(
    observation: dict,
    visited: set[tuple[int, int]] | None = None,
    *,
    avoid_revisits: bool = True,
    memory: Memory | None = None,
) -> list[str]:
    """
    Candidate actions for this observation.

    - Never FORWARD into a sensed wall (front == 0).
    - Prefer not FORWARD into an already-visited cell.
    - Prefer not FORWARD into a known trap.
    - Allow revisit toward the exit (BFS / Manhattan) or when backtracking a dead end.
    """
    actions: list[str] = ["TURN_LEFT", "TURN_RIGHT"]
    front = int(observation.get("front", 0))
    if front > 0:
        actions.insert(0, "FORWARD")

    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    heading = str(observation.get("heading", "N"))
    left = int(observation.get("left", 0))
    right = int(observation.get("right", 0))
    nx, ny = cell_ahead(x, y, heading)

    visited_set = visited if visited is not None else (memory.visited if memory else set())
    known_traps = memory.known_traps if memory is not None else set()
    at_dead_end = False
    if memory is not None:
        at_dead_end = memory.is_dead_end(x, y)
    # Sensor dead-end: only forward is open (or nothing).
    sensor_dead_end = front > 0 and left <= 0 and right <= 0
    if sensor_dead_end:
        at_dead_end = True
        if memory is not None:
            memory.mark_dead_end(x, y)

    known_dead_ends = memory.dead_ends if memory is not None else set()
    exit_xy: tuple[int, int] | None = None
    if observation.get("exit_x") is not None and observation.get("exit_y") is not None:
        exit_xy = (int(observation["exit_x"]), int(observation["exit_y"]))
    open_dirs = _open_headings(observation)

    if "FORWARD" in actions:
        ahead = (nx, ny)
        toward_exit = False
        if exit_xy is not None and memory is not None:
            walkable = set(memory.visited)
            walkable.add((x, y))
            walkable.add(exit_xy)
            for compass, is_open in open_dirs.items():
                if is_open:
                    walkable.add(cell_ahead(x, y, compass))
            step = _bfs_step_toward((x, y), exit_xy, walkable)
            if step is not None and ahead == step:
                toward_exit = True
            else:
                cur_d = _manhattan(x, y, exit_xy[0], exit_xy[1])
                next_d = _manhattan(ahead[0], ahead[1], exit_xy[0], exit_xy[1])
                toward_exit = (next_d < cur_d or ahead == exit_xy) and ahead not in known_dead_ends

        # Never step into a remembered pit — turn and route around it.
        if ahead in known_traps:
            actions = [a for a in actions if a != "FORWARD"]

        # Don't walk forward into a cell already marked as a dead-end tip / spur end.
        if ahead in known_dead_ends and "FORWARD" in actions:
            prev = memory.previous_cell() if memory is not None else None
            if prev is None or ahead != prev:
                if not toward_exit:
                    actions = [a for a in actions if a != "FORWARD"]

        if avoid_revisits and "FORWARD" in actions and ahead in visited_set:
            if toward_exit:
                pass  # keep FORWARD — exit path may retrace corridors
            else:
                prev = memory.previous_cell() if memory is not None else None
                is_backtrack_target = prev is not None and ahead == prev
                if at_dead_end and is_backtrack_target:
                    pass
                elif at_dead_end and left <= 0 and right <= 0:
                    pass
                else:
                    actions = [a for a in actions if a != "FORWARD"]

    if not actions:
        actions = ["TURN_LEFT"]
    return actions


def _bfs_step_toward(
    start: tuple[int, int],
    goal: tuple[int, int],
    walkable: set[tuple[int, int]],
) -> tuple[int, int] | None:
    """First step from start toward goal on a known walkable set, or None."""
    if start == goal:
        return None
    if goal not in walkable:
        if not walkable:
            return None
    from collections import deque

    q: deque[tuple[int, int]] = deque([start])
    prev: dict[tuple[int, int], tuple[int, int] | None] = {start: None}
    while q:
        cur = q.popleft()
        if cur == goal or (
            goal not in walkable
            and cur
            == min(walkable, key=lambda c: _manhattan(c[0], c[1], goal[0], goal[1]))
            and cur != start
        ):
            if cur == start:
                return None
            while prev[cur] is not None and prev[cur] != start:
                cur = prev[cur]  # type: ignore[assignment]
            return cur
        for compass in "NESW":
            nxt = cell_ahead(cur[0], cur[1], compass)
            if nxt in walkable and nxt not in prev:
                prev[nxt] = cur
                q.append(nxt)
    return None


def prefer_exit_action(observation: dict, actions: list[str], memory: Memory | None) -> str | None:
    """Steer toward the known exit (open-move + memory BFS)."""
    if observation.get("at_exit"):
        return None
    if observation.get("exit_x") is None or observation.get("exit_y") is None:
        return None

    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    heading = str(observation.get("heading", "N")).upper()
    ex, ey = int(observation["exit_x"]), int(observation["exit_y"])
    cur_d = _manhattan(x, y, ex, ey)
    if cur_d == 0:
        return None

    open_dirs = _open_headings(observation)
    order = "NESW"
    if heading not in order:
        return None

    # Prefer BFS on known corridors — Manhattan alone walks into pockets.
    best_dir: str | None = None
    if memory is not None and len(memory.visited) >= 3:
        walkable = set(memory.visited)
        walkable.add((x, y))
        walkable.add((ex, ey))
        for compass, is_open in open_dirs.items():
            if is_open:
                walkable.add(cell_ahead(x, y, compass))
        step = _bfs_step_toward((x, y), (ex, ey), walkable)
        if step is not None:
            for compass in order:
                if cell_ahead(x, y, compass) == step:
                    best_dir = compass
                    break

    if best_dir is None:
        ahead = cell_ahead(x, y, heading)
        if "FORWARD" in actions and _manhattan(ahead[0], ahead[1], ex, ey) < cur_d:
            return "FORWARD"
        best_d = cur_d
        for compass, is_open in open_dirs.items():
            if not is_open:
                continue
            nx, ny = cell_ahead(x, y, compass)
            if memory is not None and (nx, ny) in memory.dead_ends:
                continue
            d = _manhattan(nx, ny, ex, ey)
            if d < best_d:
                best_d = d
                best_dir = compass

    if best_dir is None:
        # Prefer unvisited frontier before revisiting.
        for compass, is_open in open_dirs.items():
            if not is_open:
                continue
            nx, ny = cell_ahead(x, y, compass)
            if memory is not None and (nx, ny) not in memory.visited:
                best_dir = compass
                break
        if best_dir is None:
            prev = memory.previous_cell() if memory is not None else None
            for compass, is_open in open_dirs.items():
                if not is_open:
                    continue
                nx, ny = cell_ahead(x, y, compass)
                if prev is not None and (nx, ny) == prev:
                    best_dir = compass
                    break
            if best_dir is None:
                for compass, is_open in open_dirs.items():
                    if is_open:
                        best_dir = compass
                        break

    want = best_dir or _heading_toward(x, y, ex, ey)
    if want is None or want not in order:
        return None
    if heading == want:
        return "FORWARD" if "FORWARD" in actions else None
    hi = order.index(heading)
    wi = order.index(want)
    diff = (wi - hi) % 4
    if diff == 1 and "TURN_RIGHT" in actions:
        return "TURN_RIGHT"
    if diff == 3 and "TURN_LEFT" in actions:
        return "TURN_LEFT"
    if diff == 2:
        return "TURN_LEFT" if "TURN_LEFT" in actions else "TURN_RIGHT"
    return None


def maybe_mark_dead_end(observation: dict, memory: Memory) -> None:
    """If every open sensor direction is visited or a trap, mark this cell as a dead end."""
    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    heading = str(observation.get("heading", "N"))
    front = int(observation.get("front", 0))
    left = int(observation.get("left", 0))
    right = int(observation.get("right", 0))

    candidates: list[tuple[int, int]] = []
    if front > 0:
        candidates.append(cell_ahead(x, y, heading))
    if left > 0:
        candidates.append(cell_ahead(x, y, _turn_heading(heading, "TURN_LEFT")))
    if right > 0:
        candidates.append(cell_ahead(x, y, _turn_heading(heading, "TURN_RIGHT")))

    if not candidates:
        memory.mark_dead_end(x, y)
        return

    useful = [
        c
        for c in candidates
        if c not in memory.visited and c not in memory.known_traps
    ]
    if not useful:
        memory.mark_dead_end(x, y)
        sig = observation.get("landmark_signature") or observation.get("landmark_sig")
        if sig:
            memory.dead_end_landmark_sigs.add(str(sig))
            entry = memory.landmark_album.get(str(sig))
            if entry is not None:
                entry.dead_end = True


def decide(
    agent: QLearningAgent,
    observation: dict,
    visited: set[tuple[int, int]] | None = None,
    *,
    avoid_revisits: bool = True,
    memory: Memory | None = None,
) -> str:
    if memory is not None:
        maybe_mark_dead_end(observation, memory)
    state = make_state(observation)
    actions = suggest_actions(
        observation,
        visited if visited is not None else (memory.visited if memory else None),
        avoid_revisits=avoid_revisits,
        memory=memory,
    )
    go_exit = prefer_exit_action(observation, actions, memory)
    if go_exit is not None and agent.epsilon < 0.85:
        return go_exit
    return agent.choose_action(state, actions)
