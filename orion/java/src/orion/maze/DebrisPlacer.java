package orion.maze;

import java.util.List;

/**
 * Formerly scattered seeded debris on open corridor cells.
 *
 * {@code v5-no-items}: placement is a no-op. {@link orion.hardware.VacuumDriver}
 * remains in the hardware boundary but stays unused during mission play.
 */
public final class DebrisPlacer {
    private DebrisPlacer() {
    }

    public static void place(Maze maze) {
        maze.setDebris(List.of());
    }

    public static void place(Maze maze, long seed) {
        maze.setDebris(List.of());
    }
}
