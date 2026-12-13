package orion.hardware;

import orion.actuators.RealVacuum;
import orion.actuators.SimulatedVacuum;
import orion.maze.Maze;
import orion.motors.MotorController;
import orion.motors.RealMotorDriver;
import orion.robot.Robot;
import orion.sensors.DistanceSensor;
import orion.sensors.RealCamera;
import orion.sensors.RealDistanceSensor;
import orion.sensors.SimulatedCamera;

/**
 * Chooses simulated or real motor / sensor / camera / vacuum drivers.
 *
 * Default is simulation. For real hardware later:
 *   --hardware real
 * or env ORION_HARDWARE=real
 *
 * Real stubs are intentionally incomplete — they document the seam Huxley
 * will fill when ORION runs on physical motors, sensors, a camera, and a vacuum.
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

    public static CameraDriver createCamera(Mode mode, Maze maze, Robot robot) {
        return switch (mode) {
            case SIMULATED -> new SimulatedCamera(maze, robot);
            case REAL -> new RealCamera();
        };
    }

    public static VacuumDriver createVacuum(Mode mode, Maze maze, Robot robot) {
        return switch (mode) {
            case SIMULATED -> new SimulatedVacuum(maze, robot);
            case REAL -> new RealVacuum();
        };
    }
}
