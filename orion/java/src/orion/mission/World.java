package orion.mission;

import orion.hardware.CameraDriver;
import orion.hardware.DistanceSensorDriver;
import orion.hardware.HardwareFactory;
import orion.hardware.MotorDriver;
import orion.hardware.VacuumDriver;
import orion.mapping.OccupancyMap;
import orion.maze.Maze;
import orion.maze.MazeLevel;
import orion.robot.Robot;

/**
 * Everything that changes when the curriculum advances to a harder maze.
 *
 * Motors, sensors, camera, and vacuum go through hardware-boundary interfaces
 * so a simulated or real driver can be swapped without touching the mission loop.
 */
public class World {
    private final HardwareFactory.Mode hardwareMode;
    private MazeLevel level;
    private Maze maze;
    private Robot robot;
    private MotorDriver motors;
    private DistanceSensorDriver sensors;
    private CameraDriver camera;
    private VacuumDriver vacuum;
    private OccupancyMap map;

    public World(MazeLevel level) {
        this(level, HardwareFactory.Mode.SIMULATED);
    }

    public World(MazeLevel level, HardwareFactory.Mode hardwareMode) {
        this.hardwareMode = hardwareMode == null ? HardwareFactory.Mode.SIMULATED : hardwareMode;
        load(level);
    }

    public void load(MazeLevel level) {
        this.level = level;
        this.maze = level.getMaze();
        this.robot = new Robot(maze.getStartX(), maze.getStartY(), 'E');
        this.motors = HardwareFactory.createMotors(hardwareMode, maze, robot);
        this.sensors = HardwareFactory.createSensors(hardwareMode, maze, robot);
        this.camera = HardwareFactory.createCamera(hardwareMode, maze, robot);
        this.vacuum = HardwareFactory.createVacuum(hardwareMode, maze, robot);
        this.map = new OccupancyMap(maze.getWidth(), maze.getHeight());
    }

    public HardwareFactory.Mode getHardwareMode() {
        return hardwareMode;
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

    public MotorDriver getMotors() {
        return motors;
    }

    public DistanceSensorDriver getSensors() {
        return sensors;
    }

    public CameraDriver getCamera() {
        return camera;
    }

    public VacuumDriver getVacuum() {
        return vacuum;
    }

    public OccupancyMap getMap() {
        return map;
    }

    public void resetRobotToStart() {
        robot.setPosition(maze.getStartX(), maze.getStartY());
        robot.setHeading('E');
        if (vacuum != null) {
            vacuum.resetEpisode();
        }
    }
}
