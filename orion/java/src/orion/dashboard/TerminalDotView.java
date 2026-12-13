package orion.dashboard;

import orion.maze.Maze;
import orion.robot.Robot;

/**
 * Prints a paper-style maze in the terminal.
 *
 * Uses classic notebook characters:
 *   #  wall (ink)
 *   .  open path
 *   S  start
 *   E  exit
 *   o  robot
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
        if (System.console() != null) {
            System.out.print("\033[H\033[2J");
            System.out.flush();
        } else {
            System.out.println("---");
        }
        System.out.println("ORION paper maze — episode " + episode + "  step " + step + "  action " + command);
        System.out.println("Legend: # wall   . path   S = START   E = EXIT   o = robot");
        System.out.println("Find START (S) and EXIT (E) — harder levels add dead ends and wrong turns.");
        System.out.println();
        for (int y = 0; y < maze.getHeight(); y++) {
            StringBuilder line = new StringBuilder();
            for (int x = 0; x < maze.getWidth(); x++) {
                if (x == robot.getX() && y == robot.getY()) {
                    line.append('o');
                } else if (maze.isExit(x, y)) {
                    line.append('E');
                } else if (x == maze.getStartX() && y == maze.getStartY()) {
                    line.append('S');
                } else if (maze.isWall(x, y)) {
                    line.append('#');
                } else {
                    line.append('.');
                }
            }
            System.out.println(line);
        }
        System.out.println();
        System.out.println("START at (" + maze.getStartX() + "," + maze.getStartY()
                + ")  →  EXIT at (" + maze.getExitX() + "," + maze.getExitY() + ")");
        System.out.println();
    }

    public void showDone(boolean reachedExit, int steps) {
        if (!enabled) {
            return;
        }
        if (!reachedExit) {
            System.out.println("Episode ended after " + steps + " steps (exit not reached).");
            System.out.println();
        }
    }
}
