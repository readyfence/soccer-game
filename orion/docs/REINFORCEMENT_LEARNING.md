# Reinforcement learning in ORION

ORION learns with **tabular Q-learning**. No maze path is hardcoded — the robot only receives rewards and updates a Q-table.

## Reward table

| Event | Reward |
|-------|--------|
| Reach the exit | **+100** |
| Discover a new cell | **+3** |
| Meaningful progress toward the exit | **+5** |
| Hit a wall | **-10** |
| Repeating an unproductive movement | **-2** |
| Unnecessary inactivity | **-3** |

## What “meaningful progress” means

Progress uses Manhattan distance to the exit as a **shaping signal**.

Important: the bonus is given only when the robot achieves a **new best distance** in the current episode. Moving closer, then away, then closer again does **not** keep farming +5.

That is **not** a hardcoded solution. It does not tell ORION which turns to take — it only says “getting closer is better.” The policy is still learned by Q-learning.

## Legitimate thinking is not punished

Turning once or twice to face a useful direction is normal decision-making.

Inactivity (−3) only applies when:

- the brain sends `STOP` before the exit, or
- the robot spins in place more than **2** turns in a row

## How reward exploitation can happen

Exploitation means finding a loophole that scores points without solving the maze.

Examples:

1. **Exploration farming** — wander forever collecting +3 for every new cell and never finish.  
2. **Progress oscillation** — move closer for +5, move away, move closer again for another +5.  
3. **Busy-work loops** — repeat the same turns/forwards to avoid looking “idle” while not improving.  
4. **Wall tapping** — sometimes bad loops interact with other bonuses; wall hits must stay costly.

## How ORION prevents exploitation

1. **Episode max-step limit** (Java mission loop) — endless wandering is cut off.  
2. **New-cell bonus once per cell**, plus a soft per-episode cap — cannot infinite-farm exploration.  
3. **Progress only on new best distance** — oscillation cannot farm +5.  
4. **Repeat detector** — two-cell ping-pong / repeated action patterns get −2.  
5. **Inactivity detector** — STOP or excessive spinning gets −3, without punishing 1–2 thinking turns.  
6. **Large exit bonus (+100)** — finishing dominates any leftover exploration points.  
7. **Q-learning still chooses actions** — rewards shape learning; they do not inject a path.

## Tracking on the dashboard

- Episode reward  
- Lifetime (cumulative) reward  
- Successful maze completions  
- Explore ε and Q-states  
- Reward graph over steps / episodes  

## Files

| File | Role |
|------|------|
| `python/brain/rewards.py` | Reward math + anti-exploit detectors |
| `python/brain/q_learning.py` | Q-table update / epsilon-greedy |
| `python/brain/decisions.py` | State keys + avoid revisiting cells |
| `python/brain/server.py` | Training loop + lifetime stats |
| `java/.../MissionControl.java` | Max steps + curriculum |
| `java/.../Dashboard.java` | Learning progress display |
