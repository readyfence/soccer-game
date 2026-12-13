package orion.dashboard;

import orion.maze.Maze;
import orion.robot.Robot;

/**
 * Prints the maze in the terminal with ORION as a simple moving dot 'o'.
 *
 * Example:
 *   #######
 *   #..o..#
 *   #.##..#
 *   #....E#
 *   #######
 */
public class TerminalDotView {
    private final boolean enabled;

    public TerminalDotView(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void showFrame(Maze maze, Robot robot, int episode, int step, String command) {
        if (!enabled) {
            return;
        }
        // Live terminals: redraw in place. Logs/pipes: print each frame with a separator.
        if (System.console() != null) {
            System.out.print("\033[H\033[2J");
            System.out.flush();
        } else {
            System.out.println("---");
        }
        System.out.println("ORION maze — episode " + episode + "  step " + step + "  action " + command);
        System.out.println("Legend: # wall   . floor   E exit   o robot (the dot)");
        System.out.println();
        for (int y = 0; y < maze.getHeight(); y++) {
            StringBuilder line = new StringBuilder();
            for (int x = 0; x < maze.getWidth(); x++) {
                if (x == robot.getX() && y == robot.getY()) {
                    line.append('o');
                } else if (maze.isExit(x, y)) {
                    line.append('E');
                } else if (maze.isWall(x, y)) {
                    // Bold block wall — easier to spot than '#'.
                    line.append('█');
                } else {
                    line.append(' ');
                }
            }
            System.out.println(line);
        }
        System.out.println();
    }

    public void showDone(boolean reachedExit, int steps) {
        if (!enabled) {
            return;
        }
        if (reachedExit) {
            System.out.println("Dot reached the exit E in " + steps + " steps!");
        } else {
            System.out.println("Episode ended after " + steps + " steps (exit not reached).");
        }
        System.out.println();
    }
}
