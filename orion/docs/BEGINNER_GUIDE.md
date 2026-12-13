# ORION beginner guide — how the pieces fit

This guide explains the simulation in the same order we built it.

## Step 1 — The maze (`maze/Maze.java`)

The maze is a grid of characters:

- `#` wall
- `.` open floor
- `S` start
- `E` exit

Think of it like a spreadsheet: **column = x**, **row = y**.  
`y` grows **downward** on the screen (row 0 is the top).

`Maze.smallPracticeMaze()` builds a tiny maze so you can see every cell.

## Step 2 — Robot, motors, sensors

**Robot** (`robot/Robot.java`) only stores:

- where it is `(x, y)`
- which way it faces: `N`, `E`, `S`, or `W`

**Motors** (`motors/MotorController.java`) change that state:

- `FORWARD` — try to walk one cell ahead (blocked by walls)
- `TURN_LEFT` / `TURN_RIGHT` — spin in place
- `STOP` — do nothing

**Sensors** (`sensors/DistanceSensor.java`) count open cells until a wall  
in front, left, and right. Distance `0` means “wall in the next cell”.

On a real robot you would replace these two classes with hardware drivers.  
The rest of ORION can stay the same.

## Step 3 — Mapping + dashboard

**OccupancyMap** remembers what ORION has *seen*, not the full true maze:

- unknown → open / wall / exit as sensors report

**Dashboard** (Swing) draws:

- the maze
- the robot and heading
- explored cells
- a simple reward graph
- a mission log

## Step 4 — Java ↔ Python bridge

Java does **not** decide where to go. It asks Python.

`BrainClient` sends one JSON line per step, for example:

```json
{"type":"observation","x":1,"y":1,"heading":"E","front":2,"left":0,"right":1,"at_exit":false,"bumped":false,"step":3}
```

Python answers:

```json
{"type":"action","command":"FORWARD","reward":-1.0,"total_reward":-1.0,"done":false}
```

That split matters later: the same Python brain can drive real motors.

## Step 5 — Reinforcement learning (Q-learning)

This **is** reinforcement learning: the brain gets a reward after each move and updates a table of “how good was that?”

| File | Job |
|------|-----|
| `memory.py` | Remembers visited cells |
| `rewards.py` | Scores each outcome (−1 step, wall bump, revisit, +100 exit, …) |
| `q_learning.py` | Stores and updates Q-values; can save/load `data/q_table.json` |
| `decisions.py` | Builds a state key and picks an action |

**Q-learning in one sentence:**  
try things, remember which actions led to better rewards, slowly prefer those actions.

**No repeat cells:** ORION will not walk onto a cell it already visited in the same episode, unless it is stuck in a dead end and must backtrack.

**Epsilon-greedy:** most of the time pick the best known action; sometimes pick a random one so ORION keeps exploring.

More detail: [`REINFORCEMENT_LEARNING.md`](REINFORCEMENT_LEARNING.md).

## Step 6 — Camera landmarks

Landmarks (★ ● ▲ …) sit on top of the maze letters (they are **not** walls). `CameraDriver` photographs one only when ORION stands on that cell. The brain stores photos in an album and tags landmarks that led into a dead end.

Vacuum/items were removed (`v5-no-items`). `VacuumDriver` remains in the hardware boundary but is unused. School grade:

- pits −10 each
- wasted revisits and dead-end re-entries still penalize
- no vacuum +10/−5 scoring

## Step 7 — Mission control

`MissionControl` is the loop:

1. Reset robot to `S`
2. Sense (+ camera photo)
3. Ask the brain
4. Move
5. Update the map / UI
6. Repeat until exit or max steps
7. Start the next episode

Over many episodes the Q-table fills in and routes usually get shorter.

## How to experiment safely

1. Change the maze strings in `Maze.smallPracticeMaze()`.
2. Change reward numbers in `rewards.py`.
3. Change `epsilon` / `alpha` / `gamma` in `QLearningAgent`.
4. Re-run the demo script and compare episode step counts in the Python log.
