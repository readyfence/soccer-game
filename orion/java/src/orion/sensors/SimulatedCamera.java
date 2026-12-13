package orion.sensors;

import java.util.Optional;

import orion.hardware.CameraDriver;
import orion.maze.Landmark;
import orion.maze.Maze;
import orion.robot.Robot;

/**
 * Simulated camera: reads the landmark painted on the cell under ORION's feet.
 *
 * No foresight — if ORION is not on a landmark cell, the photo is empty.
 */
public class SimulatedCamera implements CameraDriver {
    private final Maze maze;
    private final Robot robot;

    public SimulatedCamera(Maze maze, Robot robot) {
        this.maze = maze;
        this.robot = robot;
    }

    @Override
    public Optional<LandmarkPhoto> look() {
        Landmark mark = maze.getLandmark(robot.getX(), robot.getY());
        if (mark == null) {
            return Optional.empty();
        }
        return Optional.of(new LandmarkPhoto(
                mark.id,
                mark.signature,
                mark.symbol,
                mark.color,
                mark.x,
                mark.y
        ));
    }
}
