# Reinforcement learning in ORION

ORION already uses **reinforcement learning (RL)**.  
The specific algorithm is **tabular Q-learning**.

## The idea in one minute

1. The robot tries an action (`FORWARD`, `TURN_LEFT`, `TURN_RIGHT`).
2. The world gives a **reward** number (good or bad feedback).
3. The brain stores: “in this situation, that action was worth about Q.”
4. Next time, it prefers actions with higher Q values.
5. Sometimes it still tries something random (`epsilon`) so it can discover better paths.

That loop — try → reward → remember → improve — **is** reinforcement learning.

## Where the code lives

| Piece | File | Job |
|-------|------|-----|
| Rewards | `python/brain/rewards.py` | Score each outcome |
| Q-table + updates | `python/brain/q_learning.py` | Learn which actions are best |
| Memory | `python/brain/memory.py` | Track visited cells |
| Decisions | `python/brain/decisions.py` | Turn sensors into a state key |
| Server | `python/brain/server.py` | Talk to Java + save learning |

Java only **moves** the robot and **shows** the maze.  
Python **learns**.

## Reward cheatsheet

- `-1` each step (encourages shorter paths)
- `-12` if you bump a wall
- `+1` for stepping onto a new cell
- `-0.4` for revisiting a cell (discourages spinning)
- `+100` for reaching the exit

## Seeing learning happen

Run many episodes. Watch:

- **steps to exit** usually drop
- **total reward** usually rises
- **epsilon (ε)** slowly falls (less random exploring)
- **Q-states** grow (more situations remembered)

The Q-table is saved to `orion/python/data/q_table.json` so learning can continue next run.

Start fresh:

```bash
cd orion/python
python3 -m brain.server --fresh
```
