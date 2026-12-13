# ORION hardware boundary

Mission code talks only to two interfaces:

| Interface | Package | Job |
|-----------|---------|-----|
| `MotorDriver` | `orion.hardware` | Apply `FORWARD` / `TURN_*` / `STOP` |
| `DistanceSensorDriver` | `orion.hardware` | Front / left / right ranging |

## Implementations

| Mode | Motors | Sensors |
|------|--------|---------|
| Simulated (default) | `orion.motors.MotorController` | `orion.sensors.DistanceSensor` |
| Real (stub) | `orion.motors.RealMotorDriver` | `orion.sensors.RealDistanceSensor` |

Choose the driver with:

```bash
java -cp out orion.Main --hardware simulated   # default
# or
ORION_HARDWARE=real java -cp out orion.Main --hardware real
```

`RealMotorDriver` and `RealDistanceSensor` throw until Huxley wires PWM / serial / ultrasonic hardware. Fill those two classes — do not fork `MissionControl`.

## Live maze snapshot

While running, Java writes `/tmp/orion-live-maze.json` (override with `ORION_LIVE_MAZE`) with:

- true maze grid, start, exit
- robot `x` / `y` / heading
- occupancy (`explored`) and visit trail for the current episode

The ORION canvas reads that snapshot (or reconstructs an equivalent frame from the forever log) to show maze + score side by side.
