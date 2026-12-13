# ORION hardware boundary

Mission code talks only to three interfaces:

| Interface | Package | Job |
|-----------|---------|-----|
| `MotorDriver` | `orion.hardware` | Apply `FORWARD` / `TURN_*` / `STOP` |
| `DistanceSensorDriver` | `orion.hardware` | Front / left / right ranging |
| `CameraDriver` | `orion.hardware` | Photograph a landmark under ORION's feet |

## Implementations

| Mode | Motors | Sensors | Camera |
|------|--------|---------|--------|
| Simulated (default) | `orion.motors.MotorController` | `orion.sensors.DistanceSensor` | `orion.sensors.SimulatedCamera` |
| Real (stub) | `orion.motors.RealMotorDriver` | `orion.sensors.RealDistanceSensor` | `orion.sensors.RealCamera` |

Choose the driver with:

```bash
java -cp out orion.Main --hardware simulated   # default
# or
ORION_HARDWARE=real java -cp out orion.Main --hardware real
```

`RealMotorDriver`, `RealDistanceSensor`, and `RealCamera` throw until Huxley wires PWM / serial / ultrasonic / webcam hardware. Fill those classes — do not fork `MissionControl`.

### Camera (beginner note)

ORION's camera does **not** see the whole maze. When ORION stands on a landmark cell (a colored symbol painted at a junction or corridor), the camera takes a tiny "photo" (id + signature). The brain stores those photos in an album and tags ones that led into a dead end, so next time ORION recognizes that landmark it can turn away instead of walking into the same dead end again.

## Live maze snapshot

While running, Java writes `/tmp/orion-live-maze.json` (override with `ORION_LIVE_MAZE`) with:

- true maze grid, start, exit
- robot `x` / `y` / heading
- occupancy (`explored`) and visit trail for the current episode

The ORION canvas reads that snapshot (or reconstructs an equivalent frame from the forever log) to show maze + score side by side.
