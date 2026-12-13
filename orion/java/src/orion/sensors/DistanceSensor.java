package orion.sensors;

import orion.hardware.DistanceSensorDriver;
import orion.maze.Maze;
import orion.robot.Robot;

/**
 * Simulated distance sensors — the default {@link DistanceSensorDriver}.
 *
 * Real robots often use ultrasonic or infrared sensors that return centimeters.
 * In this grid world we return "how many open cells until a wall" in one direction.
 *
 * Example: front = 0 means the cell immediately ahead is a wall.
 *          front = 2 means two open cells, then a wall.
 */
public class DistanceSensor implements DistanceSensorDriver {
    private final Maze maze;
    private final Robot robot;

    public DistanceSensor(Maze maze, Robot robot) {
        this.maze = maze;
        this.robot = robot;
    }

    @Override
    public int front() {
        return distanceInDirection(robot.getHeading());
    }

    @Override
    public int left() {
        return distanceInDirection(Robot.leftOf(robot.getHeading()));
    }

    @Override
    public int right() {
        return distanceInDirection(Robot.rightOf(robot.getHeading()));
    }

    /**
     * Walk cell-by-cell from the robot until we hit a wall.
     * Does not count the robot's own cell.
     */
    public int distanceInDirection(char direction) {
        int x = robot.getX();
        int y = robot.getY();
        int dx = 0;
        int dy = 0;
        switch (direction) {
            case 'N' -> dy = -1;
            case 'E' -> dx = 1;
            case 'S' -> dy = 1;
            case 'W' -> dx = -1;
            default -> {
                return 0;
            }
        }

        int distance = 0;
        while (true) {
            x += dx;
            y += dy;
            if (maze.isWall(x, y)) {
                return distance;
            }
            distance += 1;
            // Safety cap so a missing border wall cannot loop forever.
            if (distance > maze.getWidth() + maze.getHeight()) {
                return distance;
            }
        }
    }

    /** Snapshot used when talking to the Python brain. */
    @Override
    public SensorReading readAll() {
        return new SensorReading(front(), left(), right());
    }
}
