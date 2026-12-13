# ORION — Autonomous Maze-Solving Robot (Simulation)

ORION explores a grid maze. Simulation is the default; motors and sensors sit behind a **hardware boundary** so a real driver can plug in later.  
**Java** draws the maze, animates the robot, and runs the mission.  
**Python** remembers what it saw, scores moves, and chooses actions with Q-learning.

## Project layout

```
orion/
  java/src/orion/     World, hardware boundary, sensors, motors, dashboard, mission
  python/brain/       Memory, rewards, Q-learning, decision server
```

| Module | Language | Job |
|--------|----------|-----|
| `hardware/` | Java | `MotorDriver` / `DistanceSensorDriver` + factory |
| `maze/` | Java | The grid walls, start, and exit |
| `robot/` | Java | Position and heading (N/E/S/W) |
| `motors/` | Java | Simulated (and stub real) drive |
| `sensors/` | Java | Simulated (and stub real) ranging |
| `mapping/` | Java | Cells ORION has seen |
| `navigation/` | Java | Talks to the Python brain |
| `mission/` | Java | Sense → ask brain → move loop + live maze snapshot |
| `dashboard/` | Java | Swing window + reward graph |
| `brain/` | Python | Memory, rewards, Q-learning, server |

See [`docs/HARDWARE_BOUNDARY.md`](docs/HARDWARE_BOUNDARY.md) for swapping in real motors/sensors.

## How the two programs talk

1. Java sends one JSON **observation** per step (position, heading, sensor readings).
2. Python replies with one JSON **action** (`FORWARD`, `TURN_LEFT`, `TURN_RIGHT`, `STOP`) plus reward info.

Default port: **8765** on `localhost`.

## Run (two terminals)

**Terminal 1 — Python brain**

```bash
cd orion/python
python3 -m brain.server
```

**Terminal 2 — Java world + dashboard**

```bash
cd orion/java
javac -d out $(find src -name '*.java')
java -cp out orion.Main
```

Optional flags for Java:

```bash
java -cp out orion.Main --curriculum --terminal --episodes 80 --delay 40
```

- `--curriculum` — as soon as ORION reaches the exit, jump to a harder maze (default). Ladder: open → spur → bends → branches → traps → labyrinth → gauntlet → snarl → nightmare. When the hardest maze is solved, forever mode restarts at the **hard tier** (level 5+), not the easy teaching mazes. Hard-tier layouts are **freshly generated with a seed** on every visit so forever mode does not grind one fixed ASCII maze.
- `--forever` — keep running episodes until you hit Stop (does not quit after `--episodes`).
- `--maze level1` … `--maze level6` / `easy` / `hard` — stay on one maze (`--no-curriculum`).
- `--terminal` — animate ORION as a moving `o` dot; `S` = START, `E` = EXIT.
- `--headless` — skip the Swing window (also enables the terminal dot view).
- `--hardware simulated|real` — choose motor/sensor drivers (default simulated; env `ORION_HARDWARE` also works). Real stubs are not wired yet.

The Swing maze is paper-style: thick ink walls, a blue **START** circle, and a green **EXIT** box.  
Forever / headless runs also write `/tmp/orion-live-maze.json` for the live canvas maze panel.

## Reinforcement learning

ORION’s Python brain uses **Q-learning** with an anti-exploit reward system:

| Event | Reward |
|-------|--------|
| Exit | +100 |
| New cell | +3 |
| Progress (new best distance) | +5 |
| Wall hit | −10 |
| Unproductive repeat | −2 |
| Unnecessary inactivity | −3 |

See [`docs/REINFORCEMENT_LEARNING.md`](docs/REINFORCEMENT_LEARNING.md) for exploitation risks and defenses.  
Learning is saved in `python/data/q_table.json` (use `python3 -m brain.server --fresh` to reset).

## What you should see

- A Swing window with the maze, yellow robot dot, RL stats (ε / Q-states), and a reward graph.
- In the Python terminal: episode summaries and a learning-curve line.
- Over many episodes, ORION usually reaches the exit in fewer steps.

## Beginner ideas to try next

- Change the maze layout in `Maze.java`.
- Tweak reward numbers in `python/brain/rewards.py`.
- Change exploration rate `epsilon` in `q_learning.py`.
