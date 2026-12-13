package orion.motors;

import orion.hardware.MotorDriver;
import orion.maze.Maze;
import orion.robot.Robot;

/**
 * Simulated drive motors — the default {@link MotorDriver} implementation.
 *
 * On a real robot, use {@link RealMotorDriver} (or another MotorDriver) that
 * sends PWM / serial commands. This class only changes the robot's grid
 * position / heading inside the maze.
 *
 * Commands match what the Python brain returns:
 *   FORWARD, TURN_LEFT, TURN_RIGHT, STOP
 */
public class MotorController implements MotorDriver {
    private final Maze maze;
    private final Robot robot;

    /** True if the last FORWARD hit a wall (or out-of-bounds). */
    private boolean lastMoveBlocked;

    public MotorController(Maze maze, Robot robot) {
        this.maze = maze;
        this.robot = robot;
        this.lastMoveBlocked = false;
    }

    @Override
    public boolean wasLastMoveBlocked() {
        return lastMoveBlocked;
    }

    /**
     * Apply one high-level command.
     *
     * @return true if the command was understood
     */
    @Override
    public boolean apply(String command) {
        lastMoveBlocked = false;
        if (command == null) {
            return false;
        }
        return switch (command.trim().toUpperCase()) {
            case "FORWARD" -> {
                moveForward();
                yield true;
            }
            case "TURN_LEFT" -> {
                robot.turnLeft();
                yield true;
            }
            case "TURN_RIGHT" -> {
                robot.turnRight();
                yield true;
            }
            case "STOP" -> true;
            default -> false;
        };
    }

    private void moveForward() {
        int[] next = robot.cellAhead();
        int nx = next[0];
        int ny = next[1];
        if (maze.isWalkable(nx, ny)) {
            robot.setPosition(nx, ny);
            lastMoveBlocked = false;
        } else {
            // Stay put — like bumping a wall in the real world.
            lastMoveBlocked = true;
        }
    }
}
