package orion.hardware;

/**
 * Hardware boundary for ranging sensors (front / left / right).
 *
 * Simulation returns open cells until a wall. A real driver would convert
 * ultrasonic / IR centimeters into the same cell-scale readings (or keep
 * centimeters and adapt the brain later — the point is one interface).
 */
public interface DistanceSensorDriver {
    int front();

    int left();

    int right();

    /** Snapshot used when talking to the Python brain. */
    SensorReading readAll();

    record SensorReading(int front, int left, int right) {
    }
}
