package orion.maze;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Scatters seeded debris / dust / crumbs on open corridor cells.
 *
 * Never on pits, START, or EXIT. Items are overlays — the pit-free path
 * to the exit stays intact.
 */
public final class DebrisPlacer {
    private static final String[] KINDS = {"dust", "crumb", "debris", "dust", "crumb"};

    private DebrisPlacer() {
    }

    public static void place(Maze maze) {
        place(maze, fingerprintSeed(maze));
    }

    public static void place(Maze maze, long seed) {
        Random rng = new Random(seed ^ 0xDEB215L);
        List<int[]> open = new ArrayList<>();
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
                open.add(new int[] {x, y});
            }
        }
        Collections.shuffle(open, rng);

        int area = maze.getWidth() * maze.getHeight();
        // Small mazes get a few crumbs; big mazes get more — still sparse.
        int want = Math.max(2, Math.min(8, area / 35));
        if (open.size() < want) {
            want = open.size();
        }
        // Seed picks exact count in [want-1, want] when possible.
        if (want >= 3 && rng.nextBoolean()) {
            want = want - 1;
        }
        want = Math.max(1, Math.min(want, open.size()));

        List<int[]> chosen = new ArrayList<>();
        int minSep = area >= 200 ? 3 : 2;
        for (int[] p : open) {
            if (chosen.size() >= want) {
                break;
            }
            if (farEnough(chosen, p, minSep)) {
                chosen.add(p);
            }
        }
        // If separation was too strict, fill remaining without sep.
        for (int[] p : open) {
            if (chosen.size() >= want) {
                break;
            }
            boolean used = false;
            for (int[] q : chosen) {
                if (q[0] == p[0] && q[1] == p[1]) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                chosen.add(p);
            }
        }

        List<DebrisItem> items = new ArrayList<>();
        for (int i = 0; i < chosen.size(); i++) {
            int[] p = chosen.get(i);
            String kind = KINDS[rng.nextInt(KINDS.length)];
            String id = "D" + (i + 1);
            items.add(new DebrisItem(id, kind, p[0], p[1]));
        }
        maze.setDebris(items);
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
        long h = 2166136261L;
        for (int y = 0; y < maze.getHeight(); y++) {
            for (int x = 0; x < maze.getWidth(); x++) {
                h ^= maze.getCell(x, y);
                h *= 16777619L;
            }
        }
        h ^= (long) maze.getWidth() << 8;
        h ^= maze.getHeight();
        return h;
    }
}
