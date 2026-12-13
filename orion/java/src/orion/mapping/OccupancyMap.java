package orion.mapping;

import orion.hardware.DistanceSensorDriver;
import orion.maze.Maze;
import orion.robot.Robot;

/**
 * ORION's digital map of what it has personally observed.
 *
 * At the start everything is UNKNOWN.
 * As the robot moves and senses, cells become OPEN or WALL.
 *
 * Later you could save this map to a file or reuse it across missions.
 */
public class OccupancyMap {
    public enum CellState {
        UNKNOWN,
        OPEN,
        WALL,
        EXIT
    }

    private final int width;
    private final int height;
    private final CellState[][] cells;
    private final boolean[][] visited;
    private int visitedCount;

    public OccupancyMap(int width, int height) {
        this.width = width;
        this.height = height;
        this.cells = new CellState[height][width];
        this.visited = new boolean[height][width];
        this.visitedCount = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                cells[y][x] = CellState.UNKNOWN;
            }
        }
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public CellState get(int x, int y) {
        if (!inBounds(x, y)) {
            return CellState.WALL;
        }
        return cells[y][x];
    }

    public boolean wasVisited(int x, int y) {
        return inBounds(x, y) && visited[y][x];
    }

    public int getVisitedCount() {
        return visitedCount;
    }

    public void reset() {
        visitedCount = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                cells[y][x] = CellState.UNKNOWN;
                visited[y][x] = false;
            }
        }
    }

    /** Mark the cell under the robot as open / visited (and exit if needed). */
    public void markRobotCell(Robot robot, Maze maze) {
        int x = robot.getX();
        int y = robot.getY();
        if (!inBounds(x, y)) {
            return;
        }
        if (maze.isExit(x, y)) {
            cells[y][x] = CellState.EXIT;
        } else {
            cells[y][x] = CellState.OPEN;
        }
        if (!visited[y][x]) {
            visited[y][x] = true;
            visitedCount += 1;
        }
    }

    /**
     * Use distance sensors to paint open cells and the first wall in each direction.
     * This is how ORION "sees" without knowing the whole maze in advance.
     */
    public void updateFromSensors(Robot robot, DistanceSensorDriver sensors) {
        paintRay(robot.getX(), robot.getY(), robot.getHeading(), sensors.front());
        paintRay(robot.getX(), robot.getY(), Robot.leftOf(robot.getHeading()), sensors.left());
        paintRay(robot.getX(), robot.getY(), Robot.rightOf(robot.getHeading()), sensors.right());
    }

    private void paintRay(int startX, int startY, char direction, int openCells) {
        int dx = 0;
        int dy = 0;
        switch (direction) {
            case 'N' -> dy = -1;
            case 'E' -> dx = 1;
            case 'S' -> dy = 1;
            case 'W' -> dx = -1;
            default -> {
                return;
            }
        }

        int x = startX;
        int y = startY;
        for (int i = 0; i < openCells; i++) {
            x += dx;
            y += dy;
            if (!inBounds(x, y)) {
                return;
            }
            if (cells[y][x] != CellState.EXIT) {
                cells[y][x] = CellState.OPEN;
            }
        }

        // The next cell after the open stretch is a wall (if still in bounds).
        x += dx;
        y += dy;
        if (inBounds(x, y) && cells[y][x] != CellState.EXIT) {
            cells[y][x] = CellState.WALL;
        }
    }

    private boolean inBounds(int x, int y) {
        return x >= 0 && y >= 0 && x < width && y < height;
    }
}
