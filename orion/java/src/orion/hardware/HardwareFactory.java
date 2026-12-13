package orion.hardware;

import orion.maze.Maze;
import orion.motors.MotorController;
import orion.motors.RealMotorDriver;
import orion.robot.Robot;
import orion.sensors.DistanceSensor;
import orion.sensors.RealDistanceSensor;

/**
 * Chooses simulated or real motor / sensor drivers.
 *
 * Default is simulation. For real hardware later:
 *   --hardware real
 * or env ORION_HARDWARE=real
 *
 * Real stubs are intentionally incomplete — they document the seam Huxley
 * will fill when ORION runs on physical motors and sensors.
 */
public final class HardwareFactory {
    public enum Mode {
        SIMULATED,
        REAL
    }

    private HardwareFactory() {
    }

    public static Mode parseMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return Mode.SIMULATED;
        }
        String v = raw.trim().toLowerCase();
        if (v.equals("real") || v.equals("hw") || v.equals("hardware")) {
            return Mode.REAL;
        }
        return Mode.SIMULATED;
    }

    public static Mode fromEnvOrDefault(Mode cliOverride) {
        if (cliOverride != null) {
            return cliOverride;
        }
        return parseMode(System.getenv("ORION_HARDWARE"));
    }

    public static MotorDriver createMotors(Mode mode, Maze maze, Robot robot) {
        return switch (mode) {
            case SIMULATED -> new MotorController(maze, robot);
            case REAL -> new RealMotorDriver();
        };
    }

    public static DistanceSensorDriver createSensors(Mode mode, Maze maze, Robot robot) {
        return switch (mode) {
            case SIMULATED -> new DistanceSensor(maze, robot);
            case REAL -> new RealDistanceSensor();
        };
    }
}
