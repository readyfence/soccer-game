"""
Decision helpers for ORION.

Builds a compact state key and chooses an action.

Memory rules:
  - Never walk onto a cell already visited unless backtracking out of a dead end.
  - Never walk onto a remembered pit (learned only after a hit — no foresight).
  - If the camera recognizes a landmark already tagged as leading to a dead end,
    do not FORWARD deeper into it (turn / backtrack instead).
  - Prefer vacuuming known crumbs before racing to the exit.
  - Backtracking is only allowed when the current cell is a dead end
    (no open unvisited / non-trap options left).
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
    - Offer VACUUM when debris is underfoot or facing.
    - Only re-allow FORWARD into a visited cell when this cell is a dead end
      (left and right walls, or memory says dead-end) so ORION can backtrack.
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

    # Vacuum when crumbs are underfoot or right in front.
    if observation.get("item_here") or observation.get("item_ahead"):
        actions.insert(0, "VACUUM")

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

    # Soft bias: allow revisiting cells that get closer to a reachable crumb,
    # or (once chores are done) closer to the exit. Prefer BFS on known corridors —
    # Manhattan alone faces walls when a crumb sits behind a spur wall.
    chores_done = True
    if memory is not None:
        rem = int(observation.get("items_remaining", len(memory.uncollected_debris())))
        chores_done = rem <= 0 and not memory.uncollected_debris()
    exit_xy: tuple[int, int] | None = None
    if observation.get("exit_x") is not None and observation.get("exit_y") is not None:
        exit_xy = (int(observation["exit_x"]), int(observation["exit_y"]))
    open_dirs = _open_headings(observation)

    if "FORWARD" in actions:
        ahead = (nx, ny)
        toward_chore = False
        if memory is not None and memory.uncollected_debris():
            walkable = set(memory.visited)
            walkable.add((x, y))
            for compass, is_open in open_dirs.items():
                if is_open:
                    walkable.add(cell_ahead(x, y, compass))
            for entry in memory.uncollected_debris():
                goal = (entry.x, entry.y)
                walkable.add(goal)
                step = _bfs_step_toward((x, y), goal, walkable)
                if step is not None and ahead == step:
                    toward_chore = True
                    break
                cur_d = _manhattan(x, y, entry.x, entry.y)
                next_d = _manhattan(ahead[0], ahead[1], entry.x, entry.y)
                if next_d < cur_d or ahead == goal:
                    toward_chore = True
                    break
        toward_exit = False
        if chores_done and exit_xy is not None and memory is not None:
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
        # (ORION does not see pits ahead of time; only memory after a hit.)
        if ahead in known_traps:
            actions = [a for a in actions if a != "FORWARD"]

        # Don't walk forward into a cell already marked as a dead-end tip / spur end.
        # (Camera album tags are informational; blocking uses cell memory, not a
        # blanket "I'm on a tagged landmark so never FORWARD" rule — that trapped
        # ORION on through-path landmarks like level2's top corridor.)
        if ahead in known_dead_ends and "FORWARD" in actions:
            prev = memory.previous_cell() if memory is not None else None
            if prev is None or ahead != prev:
                # Exception: still walk into / through a dead-end tip for vacuum/exit.
                if not (toward_chore or toward_exit):
                    actions = [a for a in actions if a != "FORWARD"]

        if avoid_revisits and "FORWARD" in actions and ahead in visited_set:
            if toward_chore or toward_exit:
                pass  # keep FORWARD — vacuum/exit path may retrace corridors
            elif memory is not None and memory.uncollected_debris():
                # Crumbs remain but BFS/Manhattan couldn't prove this step yet
                # (map still incomplete). Allow corridor revisits — otherwise
                # prefer_debris wants FORWARD, suggest_actions strips it, and the
                # robot spin-locks on TURN_LEFT/RIGHT at the same cell.
                pass
            else:
                # Only allow revisit when backtracking out of a dead end.
                prev = memory.previous_cell() if memory is not None else None
                is_backtrack_target = prev is not None and ahead == prev
                if at_dead_end and is_backtrack_target:
                    pass  # keep FORWARD for legitimate backtrack
                elif at_dead_end and left <= 0 and right <= 0:
                    # Dead end with only visited ahead — must backtrack even if stack drifted.
                    pass
                else:
                    actions = [a for a in actions if a != "FORWARD"]

    if not actions:
        actions = ["TURN_LEFT"]
    return actions


def _pick_reachable_debris(observation: dict, memory: Memory):
    """
    Choose an uncollected crumb we can actually step closer to right now.

    Pure nearest-Manhattan fails on level2: from (2,1) the spur crumb at (2,3)
    is "closer" but behind a wall, so the robot spins facing south into brick.
    Prefer any pile that has an open neighbor move reducing Manhattan; among
    those (or if none), prefer BFS-on-known-map, then fall back to nearest.
    """
    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    remaining = memory.uncollected_debris()
    if not remaining:
        return None

    open_dirs = _open_headings(observation)
    improvable: list[tuple[int, object]] = []
    for entry in remaining:
        cur_d = _manhattan(x, y, entry.x, entry.y)
        if cur_d == 0:
            return entry
        for compass, is_open in open_dirs.items():
            if not is_open:
                continue
            nx, ny = cell_ahead(x, y, compass)
            if _manhattan(nx, ny, entry.x, entry.y) < cur_d:
                improvable.append((cur_d, entry))
                break
    if improvable:
        improvable.sort(key=lambda t: t[0])
        return improvable[0][1]

    # No one-step Manhattan improve — pick the crumb with a known BFS first step
    # (shortest path among those). Avoids wall-facing on level4 branches.
    walkable = set(memory.visited)
    walkable.add((x, y))
    for compass, is_open in open_dirs.items():
        if is_open:
            walkable.add(cell_ahead(x, y, compass))
    bfs_hits: list[tuple[int, object]] = []
    for entry in remaining:
        goal = (entry.x, entry.y)
        walkable.add(goal)
        step = _bfs_step_toward((x, y), goal, walkable)
        if step is not None:
            bfs_hits.append((_manhattan(x, y, entry.x, entry.y), entry))
    if bfs_hits:
        bfs_hits.sort(key=lambda t: t[0])
        return bfs_hits[0][1]
    return memory.nearest_uncollected(x, y)


def prefer_debris_action(observation: dict, actions: list[str], memory: Memory | None) -> str | None:
    """If crumbs remain, nudge toward / vacuum them before racing to the exit."""
    if memory is None:
        return None
    if observation.get("item_here") and "VACUUM" in actions:
        return "VACUUM"
    if observation.get("item_ahead") and "VACUUM" in actions:
        return "VACUUM"

    remaining = int(observation.get("items_remaining", len(memory.uncollected_debris())))
    if remaining <= 0 and not memory.uncollected_debris():
        return None

    x = int(observation.get("x", 0))
    y = int(observation.get("y", 0))
    heading = str(observation.get("heading", "N")).upper()
    target = _pick_reachable_debris(observation, memory)
    if target is None:
        return None

    # Already on the debris cell — vacuum.
    if x == target.x and y == target.y:
        return "VACUUM" if "VACUUM" in actions else None

    open_dirs = _open_headings(observation)
    order = "NESW"
    if heading not in order:
        return None

    goal = (target.x, target.y)
    cur_d = _manhattan(x, y, target.x, target.y)

    # BFS on known corridors first — Manhattan walks into walls when crumbs
    # sit around a corner (level2 spur, level4 branches).
    best_dir: str | None = None
    walkable = set(memory.visited)
    walkable.add((x, y))
    walkable.add(goal)
    for compass, is_open in open_dirs.items():
        if is_open:
            walkable.add(cell_ahead(x, y, compass))
    # Include other known crumb cells so multi-chore routing stays connected.
    for entry in memory.uncollected_debris():
        walkable.add((entry.x, entry.y))
    step = _bfs_step_toward((x, y), goal, walkable)
    if step is not None:
        for compass in order:
            if cell_ahead(x, y, compass) == step:
                best_dir = compass
                break

    if best_dir is None:
        # Incomplete map: BFS can't reach the crumb yet. Explore unvisited
        # frontier FIRST — Manhattan-into-visited pockets (level4 left spur)
        # forever loops (3,3)↔(1,3) while (1,4) south stays unknown.
        unvisited_opts: list[tuple[int, str]] = []
        for compass, is_open in open_dirs.items():
            if not is_open:
                continue
            nx, ny = cell_ahead(x, y, compass)
            if (nx, ny) not in memory.visited and (nx, ny) not in memory.known_traps:
                # Rank by Manhattan so we expand toward the crumb's side of the map.
                unvisited_opts.append((_manhattan(nx, ny, target.x, target.y), compass))
        if unvisited_opts:
            unvisited_opts.sort(key=lambda t: t[0])
            best_dir = unvisited_opts[0][1]

    if best_dir is None:
        # Prefer any open FORWARD that reduces Manhattan (don't face a wall
        # just because the axis-aligned "want" heading is blocked).
        ahead = cell_ahead(x, y, heading)
        if "FORWARD" in actions and _manhattan(ahead[0], ahead[1], target.x, target.y) < cur_d:
            return "FORWARD"
        best_d = cur_d
        for compass, is_open in open_dirs.items():
            if not is_open:
                continue
            nx, ny = cell_ahead(x, y, compass)
            if memory is not None and (nx, ny) in memory.known_traps:
                continue
            d = _manhattan(nx, ny, target.x, target.y)
            if d < best_d:
                best_d = d
                best_dir = compass

    if best_dir is None:
        # No open step improves this target — try another pile via BFS / frontier.
        for entry in memory.uncollected_debris():
            if entry is target:
                continue
            alt_goal = (entry.x, entry.y)
            walkable.add(alt_goal)
            alt_step = _bfs_step_toward((x, y), alt_goal, walkable)
            if alt_step is not None:
                for compass in order:
                    if cell_ahead(x, y, compass) == alt_step:
                        best_dir = compass
                        break
            if best_dir is not None:
                break
            alt_unvis: list[tuple[int, str]] = []
            for compass, is_open in open_dirs.items():
                if not is_open:
                    continue
                nx, ny = cell_ahead(x, y, compass)
                if (nx, ny) not in memory.visited and (nx, ny) not in memory.known_traps:
                    alt_unvis.append((_manhattan(nx, ny, entry.x, entry.y), compass))
            if alt_unvis:
                alt_unvis.sort(key=lambda t: t[0])
                best_dir = alt_unvis[0][1]
                break
            for compass, is_open in open_dirs.items():
                if not is_open:
                    continue
                nx, ny = cell_ahead(x, y, compass)
                if _manhattan(nx, ny, entry.x, entry.y) < _manhattan(x, y, entry.x, entry.y):
                    best_dir = compass
                    break
            if best_dir is not None:
                break
        if best_dir is None:
            for compass, is_open in open_dirs.items():
                if is_open:
                    best_dir = compass
                    break

    want = best_dir or _heading_toward(x, y, target.x, target.y)
    if want is None or want not in order:
        return None
    if heading == want:
        if "FORWARD" in actions:
            return "FORWARD"
        return "TURN_LEFT" if "TURN_LEFT" in actions else "TURN_RIGHT"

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


def _bfs_step_toward(
    start: tuple[int, int],
    goal: tuple[int, int],
    walkable: set[tuple[int, int]],
) -> tuple[int, int] | None:
    """First step from start toward goal on a known walkable set, or None."""
    if start == goal:
        return None
    if goal not in walkable:
        # Still aim for the closest known cell to the goal.
        if not walkable:
            return None
    from collections import deque

    q: deque[tuple[int, int]] = deque([start])
    prev: dict[tuple[int, int], tuple[int, int] | None] = {start: None}
    while q:
        cur = q.popleft()
        if cur == goal or (goal not in walkable and cur == min(walkable, key=lambda c: _manhattan(c[0], c[1], goal[0], goal[1])) and cur != start):
            # reconstruct first step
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
    """After crumbs are done, steer toward the known exit (open-move + memory BFS)."""
    if observation.get("at_exit"):
        return None
    if observation.get("exit_x") is None or observation.get("exit_y") is None:
        return None
    remaining = int(observation.get("items_remaining", 0))
    if remaining > 0 and memory is not None and memory.uncollected_debris():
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

    # Prefer BFS on known corridors — Manhattan alone walks into level2's (3,4) pocket
    # because it looks "closer" to the exit as the crow flies.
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
            # Never Manhattan-step into a known dead-end tip.
            if memory is not None and (nx, ny) in memory.dead_ends:
                continue
            d = _manhattan(nx, ny, ex, ey)
            if d < best_d:
                best_d = d
                best_dir = compass

    if best_dir is None:
        # Last resort: any open heading (prefer previous cell / unvisited).
        prev = memory.previous_cell() if memory is not None else None
        for compass, is_open in open_dirs.items():
            if not is_open:
                continue
            nx, ny = cell_ahead(x, y, compass)
            if prev is not None and (nx, ny) == prev:
                best_dir = compass
                break
            if memory is not None and (nx, ny) not in memory.visited:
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
        # Tag camera landmark so recognition can avoid this spur later.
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
    # While crumbs remain, bias toward vacuuming them before the exit.
    # Stronger than Q exploration — otherwise revisit habits never leave the start spur.
    at_exit = bool(observation.get("at_exit", False))
    remaining = int(observation.get("items_remaining", 0))
    chore = prefer_debris_action(observation, actions, memory)
    if chore is not None and (remaining > 0 or (memory is not None and memory.uncollected_debris())):
        if at_exit or observation.get("item_here") or observation.get("item_ahead"):
            return chore
        # Keep a little randomness, but default to the vacuum chore.
        if agent.epsilon < 0.85:
            return chore
    # Chores done (or none): steer to the exit so Q-table spin-locks can't strand us.
    if remaining <= 0 and not (memory is not None and memory.uncollected_debris()):
        go_exit = prefer_exit_action(observation, actions, memory)
        if go_exit is not None and agent.epsilon < 0.85:
            return go_exit
    return agent.choose_action(state, actions)
