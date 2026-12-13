package orion.sensors;

import orion.hardware.DistanceSensorDriver;

/**
 * Placeholder for physical ranging hardware (ultrasonic / IR / ToF).
 *
 * Implement centimeter reads and map them into the same front/left/right
 * cell-scale values the brain already expects — or keep cm and adapt later.
 * Until wired, construction fails fast.
 */
public class RealDistanceSensor implements DistanceSensorDriver {
    public RealDistanceSensor() {
        throw new UnsupportedOperationException(
                "RealDistanceSensor is not wired yet. Read ultrasonic/IR here, "
                        + "then pass --hardware real. Until then use the simulated DistanceSensor."
        );
    }

    @Override
    public int front() {
        throw new UnsupportedOperationException("RealDistanceSensor not implemented");
    }

    @Override
    public int left() {
        throw new UnsupportedOperationException("RealDistanceSensor not implemented");
    }

    @Override
    public int right() {
        throw new UnsupportedOperationException("RealDistanceSensor not implemented");
    }

    @Override
    public SensorReading readAll() {
        throw new UnsupportedOperationException("RealDistanceSensor not implemented");
    }
}
