# ORION hardware boundary

Mission code talks only to four interfaces:

| Interface | Package | Job |
|-----------|---------|-----|
| `MotorDriver` | `orion.hardware` | Apply `FORWARD` / `TURN_*` / `STOP` |
| `DistanceSensorDriver` | `orion.hardware` | Front / left / right ranging |
| `CameraDriver` | `orion.hardware` | Photograph a landmark under ORION's feet |
| `VacuumDriver` | `orion.hardware` | Unused in v5-no-items (interface kept for later hardware) |

## Implementations

| Mode | Motors | Sensors | Camera | Vacuum |
|------|--------|---------|--------|--------|
| Simulated (default) | `orion.motors.MotorController` | `orion.sensors.DistanceSensor` | `orion.sensors.SimulatedCamera` | `orion.actuators.SimulatedVacuum` |
| Real (stub) | `orion.motors.RealMotorDriver` | `orion.sensors.RealDistanceSensor` | `orion.sensors.RealCamera` | `orion.actuators.RealVacuum` |

Choose the driver with:

```bash
java -cp out orion.Main --hardware simulated   # default
# or
ORION_HARDWARE=real java -cp out orion.Main --hardware real
```

`RealMotorDriver`, `RealDistanceSensor`, `RealCamera`, and `RealVacuum` throw until Huxley wires PWM / serial / ultrasonic / webcam / suction hardware. Fill those classes — do not fork `MissionControl`.

### Camera (beginner note)

ORION's camera does **not** see the whole maze. When ORION stands on a landmark cell (a colored symbol painted at a junction or corridor), the camera takes a tiny "photo" (id + signature). The brain stores those photos in an album and tags ones that led into a dead end, so next time ORION recognizes that landmark it can turn away instead of walking into the same dead end again.

### Vacuum (beginner note)

`v5-no-items`: mazes do **not** seed crumbs. `VacuumDriver` / `SimulatedVacuum` stay in the tree but mission play ignores them. There is no `VACUUM` brain action and no vacuum score term.

## Live maze snapshot

While running, Java writes `/tmp/orion-live-maze.json` (override with `ORION_LIVE_MAZE`) with:

- true maze grid, start, exit
- robot `x` / `y` / heading
- occupancy (`explored`) and visit trail for the current episode
- landmarks and traps (no items)

The ORION canvas reads that snapshot (or reconstructs an equivalent frame from the forever log) to show maze + score side by side.
