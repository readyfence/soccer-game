"""
Intelligent reward system for ORION (Q-learning).

Rewards (as specified):
  +100  reach the exit
  +3    discover a new cell
  +5    meaningful progress toward the exit (new best distance)
  -10   hit a wall
  -2    repeating an unproductive movement
  -3    unnecessary inactivity

Anti-exploitation notes are in docs/REINFORCEMENT_LEARNING.md.
This module never encodes a maze path — only feedback signals.
"""

from __future__ import annotations

from dataclasses import dataclass, field


EXIT_REWARD = 100.0
NEW_CELL_BONUS = 3.0
PROGRESS_BONUS = 5.0
WALL_PENALTY = -10.0
REPEAT_PENALTY = -2.0
INACTIVITY_PENALTY = -3.0
TRAP_PENALTY = -10.0

# Legitimate thinking: up to this many turns in a row are OK before we call it idle.
MAX_THINKING_TURNS = 2


@dataclass
class RewardBreakdown:
    total: float = 0.0
    exit_bonus: float = 0.0
    new_cell: float = 0.0
    progress: float = 0.0
    wall: float = 0.0
    repeat: float = 0.0
    inactivity: float = 0.0
    trap: float = 0.0
    notes: list[str] = field(default_factory=list)

    def as_dict(self) -> dict:
        return {
            "total": self.total,
            "exit": self.exit_bonus,
            "new_cell": self.new_cell,
            "progress": self.progress,
            "wall": self.wall,
            "repeat": self.repeat,
            "inactivity": self.inactivity,
            "trap": self.trap,
            "notes": list(self.notes),
        }


@dataclass
class RewardTracker:
    """Per-episode anti-exploit + behavior detectors."""

    best_distance: int | None = None
    recent_actions: list[str] = field(default_factory=list)
    recent_cells: list[tuple[int, int]] = field(default_factory=list)
    consecutive_turns: int = 0
    new_cells_awarded: int = 0
    progress_awards: int = 0
    # Soft cap: cannot farm more exploration bonus than this per episode.
    max_new_cell_awards: int = 80

    def reset(self, start_distance: int | None = None) -> None:
        self.best_distance = start_distance
        self.recent_actions.clear()
        self.recent_cells.clear()
        self.consecutive_turns = 0
        self.new_cells_awarded = 0
        self.progress_awards = 0


def manhattan(x: int, y: int, exit_x: int, exit_y: int) -> int:
    return abs(x - exit_x) + abs(y - exit_y)


def score_transition(
    *,
    bumped: bool,
    at_exit: bool,
    is_new_cell: bool,
    action: str | None,
    x: int,
    y: int,
    exit_x: int | None,
    exit_y: int | None,
    tracker: RewardTracker,
    front_open: bool = False,
    on_trap: bool = False,
) -> RewardBreakdown:
    """
    Score the outcome of the last action after arriving at (x, y).

    Meaningful progress uses Manhattan distance to the known exit location
    as a shaping signal only when the robot achieves a *new best* distance
    this episode — so oscillating closer/farther cannot farm +5 forever.
    """
    breakdown = RewardBreakdown()
    action = (action or "").upper()

    # --- Wall bump ---
    if bumped:
        breakdown.wall = WALL_PENALTY
        breakdown.notes.append("wall")

    # --- Trap ---
    if on_trap and not at_exit:
        breakdown.trap = TRAP_PENALTY
        breakdown.notes.append("trap")

    # --- Exit ---
    if at_exit:
        breakdown.exit_bonus = EXIT_REWARD
        breakdown.notes.append("exit")

    # --- New cell discovery (once per cell; soft-capped per episode) ---
    if is_new_cell and not at_exit:
        if tracker.new_cells_awarded < tracker.max_new_cell_awards:
            breakdown.new_cell = NEW_CELL_BONUS
            tracker.new_cells_awarded += 1
            breakdown.notes.append("new_cell")
        else:
            breakdown.notes.append("new_cell_capped")

    # --- Meaningful progress (new best distance only) ---
    if exit_x is not None and exit_y is not None and not at_exit:
        dist = manhattan(x, y, exit_x, exit_y)
        if tracker.best_distance is None or dist < tracker.best_distance:
            # First measurement sets the baseline without a bonus (no free +5 on spawn).
            if tracker.best_distance is not None:
                breakdown.progress = PROGRESS_BONUS
                tracker.progress_awards += 1
                breakdown.notes.append(f"progress:{tracker.best_distance}->{dist}")
            tracker.best_distance = dist

    # --- Track recent motion for detectors ---
    cell = (x, y)
    if action:
        tracker.recent_actions.append(action)
        if len(tracker.recent_actions) > 12:
            tracker.recent_actions.pop(0)

    prev_cell = tracker.recent_cells[-1] if tracker.recent_cells else None
    tracker.recent_cells.append(cell)
    if len(tracker.recent_cells) > 12:
        tracker.recent_cells.pop(0)

    if action in ("TURN_LEFT", "TURN_RIGHT"):
        tracker.consecutive_turns += 1
    elif action == "FORWARD":
        tracker.consecutive_turns = 0
    elif action == "STOP":
        tracker.consecutive_turns += 1

    # --- Unnecessary inactivity (-3) ---
    # Do NOT punish 1–2 turns (legitimate reorientation / "thinking").
    inactivity = False
    if action == "STOP" and not at_exit:
        inactivity = True
        breakdown.notes.append("idle_stop")
    elif tracker.consecutive_turns > MAX_THINKING_TURNS and not at_exit:
        # Spinning in place beyond normal thinking.
        inactivity = True
        breakdown.notes.append("idle_spin")
    if inactivity:
        breakdown.inactivity = INACTIVITY_PENALTY

    # --- Repeating unproductive movement (-2) ---
    # Cases:
    #  1) A↔B oscillation (two-cell ping-pong)
    #  2) Same short action pattern repeating with no new cell this step
    # Never combine with inactivity on the same step (avoid double-taxing thinking).
    if not inactivity and not at_exit:
        unproductive = False
        cells = tracker.recent_cells
        if len(cells) >= 4 and cells[-1] == cells[-3] and cells[-2] == cells[-4] and cells[-1] != cells[-2]:
            unproductive = True
            breakdown.notes.append("oscillation")
        actions = tracker.recent_actions
        if (
            not unproductive
            and not is_new_cell
            and len(actions) >= 4
            and actions[-2:] == actions[-4:-2]
        ):
            unproductive = True
            breakdown.notes.append("action_loop")
        # Walking back immediately into the cell we just left, without discovering anything.
        if (
            not unproductive
            and action == "FORWARD"
            and not is_new_cell
            and prev_cell is not None
            and len(cells) >= 3
            and cells[-1] == cells[-3]
        ):
            unproductive = True
            breakdown.notes.append("back_forth")
        if unproductive:
            breakdown.repeat = REPEAT_PENALTY

    breakdown.total = (
        breakdown.exit_bonus
        + breakdown.new_cell
        + breakdown.progress
        + breakdown.wall
        + breakdown.repeat
        + breakdown.inactivity
        + breakdown.trap
    )
    # Silence unused hint for linters; front_open reserved for future shaping.
    _ = front_open
    return breakdown


# Backwards-compatible wrapper used by older tests.
def score_transition_simple(
    *,
    bumped: bool,
    at_exit: bool,
    is_new_cell: bool,
) -> float:
    tracker = RewardTracker()
    if is_new_cell:
        tracker.best_distance = 10
    result = score_transition(
        bumped=bumped,
        at_exit=at_exit,
        is_new_cell=is_new_cell,
        action="FORWARD",
        x=0,
        y=0,
        exit_x=5,
        exit_y=5,
        tracker=tracker,
    )
    return result.total
