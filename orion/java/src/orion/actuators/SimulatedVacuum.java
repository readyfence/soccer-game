package orion.actuators;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import orion.hardware.VacuumDriver;
import orion.maze.DebrisItem;
import orion.maze.Maze;
import orion.robot.Robot;

/**
 * Simulated vacuum: scoops debris overlays from the maze when ORION
 * stands on them (or faces an adjacent pile and runs VACUUM).
 */
public class SimulatedVacuum implements VacuumDriver {
    private final Maze maze;
    private final Robot robot;

    public SimulatedVacuum(Maze maze, Robot robot) {
        this.maze = maze;
        this.robot = robot;
    }

    @Override
    public Optional<Pickup> suckHere() {
        return pickAt(robot.getX(), robot.getY());
    }

    @Override
    public Optional<Pickup> suckFacing() {
        // Underfoot first (in case we forgot), then the cell ahead.
        Optional<Pickup> here = suckHere();
        if (here.isPresent()) {
            return here;
        }
        int[] ahead = robot.cellAhead();
        return pickAt(ahead[0], ahead[1]);
    }

    private Optional<Pickup> pickAt(int x, int y) {
        DebrisItem item = maze.getDebris(x, y);
        if (item == null || item.isCollected()) {
            return Optional.empty();
        }
        item.markCollected();
        return Optional.of(new Pickup(item.id, item.kind, item.x, item.y));
    }

    @Override
    public List<DebrisView> remaining() {
        List<DebrisView> out = new ArrayList<>();
        for (DebrisItem item : maze.allDebris()) {
            if (!item.isCollected()) {
                out.add(view(item));
            }
        }
        return out;
    }

    @Override
    public List<DebrisView> all() {
        List<DebrisView> out = new ArrayList<>();
        for (DebrisItem item : maze.allDebris()) {
            out.add(view(item));
        }
        return out;
    }

    @Override
    public int collectedCount() {
        int n = 0;
        for (DebrisItem item : maze.allDebris()) {
            if (item.isCollected()) {
                n += 1;
            }
        }
        return n;
    }

    @Override
    public int totalCount() {
        return maze.debrisCount();
    }

    @Override
    public void resetEpisode() {
        maze.resetDebrisCollected();
    }

    private static DebrisView view(DebrisItem item) {
        return new DebrisView(item.id, item.kind, item.x, item.y, item.isCollected());
    }
}
