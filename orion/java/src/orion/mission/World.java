package orion.mission;

import orion.mapping.OccupancyMap;
import orion.maze.Maze;
import orion.maze.MazeLevel;
import orion.motors.MotorController;
import orion.robot.Robot;
import orion.sensors.DistanceSensor;

/**
 * Everything that changes when the curriculum advances to a harder maze.
 */
public class World {
    private MazeLevel level;
    private Maze maze;
    private Robot robot;
    private MotorController motors;
    private DistanceSensor sensors;
    private OccupancyMap map;

    public World(MazeLevel level) {
        load(level);
    }

    public void load(MazeLevel level) {
        this.level = level;
        this.maze = level.getMaze();
        this.robot = new Robot(maze.getStartX(), maze.getStartY(), 'E');
        this.motors = new MotorController(maze, robot);
        this.sensors = new DistanceSensor(maze, robot);
        this.map = new OccupancyMap(maze.getWidth(), maze.getHeight());
    }

    public MazeLevel getLevel() {
        return level;
    }

    public Maze getMaze() {
        return maze;
    }

    public Robot getRobot() {
        return robot;
    }

    public MotorController getMotors() {
        return motors;
    }

    public DistanceSensor getSensors() {
        return sensors;
    }

    public OccupancyMap getMap() {
        return map;
    }

    public void resetRobotToStart() {
        robot.setPosition(maze.getStartX(), maze.getStartY());
        robot.setHeading('E');
    }
}
