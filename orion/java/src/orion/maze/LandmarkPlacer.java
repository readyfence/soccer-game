package orion.maze;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Paints distinctive landmarks on junctions and corridor cells.
 *
 * Landmarks never replace walls / start / exit / pits — they sit as an overlay
 * the camera can photograph. Placement always leaves the maze solvable.
 */
public final class LandmarkPlacer {
    private static final String[] SYMBOLS = {
            "★", "●", "▲", "■", "◆", "✚", "◇", "▽", "⬡", "✦", "◎", "▣"
    };
    private static final String[] COLORS = {
            "coral", "sky", "lime", "gold", "violet", "teal", "amber", "rose",
            "indigo", "mint", "peach", "slate"
    };

    private LandmarkPlacer() {
    }

    /** Place landmarks using a seed derived from the maze fingerprint. */
    public static void place(Maze maze) {
        place(maze, fingerprintSeed(maze));
    }

    public static void place(Maze maze, long seed) {
        Random rng = new Random(seed);
        List<int[]> nearPits = new ArrayList<>();
        List<int[]> junctions = new ArrayList<>();
        List<int[]> corridors = new ArrayList<>();
        for (int y = 1; y < maze.getHeight() - 1; y++) {
            for (int x = 1; x < maze.getWidth() - 1; x++) {
                if (!maze.isWalkable(x, y) || maze.isTrap(x, y)) {
                    continue;
                }
                if (x == maze.getStartX() && y == maze.getStartY()) {
                    continue;
                }
                if (maze.isExit(x, y)) {
                    continue;
                }
                int deg = openDegree(maze, x, y);
                // Approach cell to a dead-end pit → camera hint before walking into the tip.
                if (adjacentToPit(maze, x, y)) {
                    nearPits.add(new int[] {x, y});
                } else if (deg >= 3) {
                    junctions.add(new int[] {x, y});
                } else if (deg == 2) {
                    corridors.add(new int[] {x, y});
                }
            }
        }
        Collections.shuffle(nearPits, rng);
        Collections.shuffle(junctions, rng);
        Collections.shuffle(corridors, rng);

        int area = maze.getWidth() * maze.getHeight();
        int target = Math.max(3, Math.min(12, area / 28));
        List<int[]> chosen = new ArrayList<>();
        // Prefer landmarks that warn about nearby dead-end pits.
        for (int[] p : nearPits) {
            if (chosen.size() >= target) {
                break;
            }
            if (farEnough(chosen, p, 2)) {
                chosen.add(p);
            }
        }
        for (int[] p : junctions) {
            if (chosen.size() >= target) {
                break;
            }
            if (farEnough(chosen, p, 3)) {
                chosen.add(p);
            }
        }
        for (int[] p : corridors) {
            if (chosen.size() >= target) {
                break;
            }
            if (farEnough(chosen, p, 4)) {
                chosen.add(p);
            }
        }

        List<Landmark> marks = new ArrayList<>();
        for (int i = 0; i < chosen.size(); i++) {
            int[] p = chosen.get(i);
            String symbol = SYMBOLS[i % SYMBOLS.length];
            String color = COLORS[i % COLORS.length];
            String id = "L" + (i + 1);
            String signature = id + "|" + symbol + "|" + color + "|" + p[0] + "," + p[1];
            marks.add(new Landmark(id, symbol, color, signature, p[0], p[1]));
        }
        maze.setLandmarks(marks);
    }

    private static int openDegree(Maze maze, int x, int y) {
        int n = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            if (maze.isWalkable(x + d[0], y + d[1])) {
                n += 1;
            }
        }
        return n;
    }

    private static boolean adjacentToPit(Maze maze, int x, int y) {
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            if (maze.isTrap(x + d[0], y + d[1])) {
                return true;
            }
        }
        return false;
    }

    private static boolean farEnough(List<int[]> placed, int[] p, int minSep) {
        for (int[] q : placed) {
            int d = Math.max(Math.abs(p[0] - q[0]), Math.abs(p[1] - q[1]));
            if (d < minSep) {
                return false;
            }
        }
        return true;
    }

    private static long fingerprintSeed(Maze maze) {
        long h = 1469598103934665603L;
        for (int y = 0; y < maze.getHeight(); y++) {
            for (int x = 0; x < maze.getWidth(); x++) {
                h ^= maze.getCell(x, y);
                h *= 1099511628211L;
            }
        }
        h ^= (long) maze.getWidth() << 16;
        h ^= maze.getHeight();
        return h;
    }
}
