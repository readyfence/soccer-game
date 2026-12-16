package orion.maze;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Builds a fresh perfect maze (plus optional loops) from a seed.
 *
 * Used so forever / curriculum hard-tier stages are not stuck on one hand-drawn layout:
 * each solve can advance into a newly carved maze of the same size class.
 */
public final class MazeGenerator {
    private MazeGenerator() {
    }

    /**
     * Generate a solvable maze of exactly {@code width} x {@code height}.
     *
     * @param width  total columns (including border walls); should be odd and &gt;= 5
     * @param height total rows (including border walls); should be odd and &gt;= 5
     * @param seed   deterministic RNG seed (shown on dashboards / canvas)
     * @param loops  extra passages to punch through (0 = perfect tree; higher = more loops)
     */
    public static Maze generate(int width, int height, long seed, int loops) {
        if (width < 5 || height < 5) {
            throw new IllegalArgumentException("Maze must be at least 5x5");
        }
        // Force odd dimensions so a classic cell/wall lattice fits.
        int w = width % 2 == 0 ? width - 1 : width;
        int h = height % 2 == 0 ? height - 1 : height;
        if (w < 5) {
            w = 5;
        }
        if (h < 5) {
            h = 5;
        }

        Random rng = new Random(seed);
        char[][] cells = new char[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                cells[y][x] = Maze.WALL;
            }
        }

        // Carve a spanning tree on odd lattice cells.
        boolean[][] visited = new boolean[h][w];
        int startX = 1;
        int startY = 1;
        carve(cells, visited, startX, startY, rng);

        // Optional braids: knock down walls between adjacent passages for loops / ambiguity.
        int braidBudget = Math.max(0, loops);
        List<int[]> candidates = new ArrayList<>();
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                if (cells[y][x] != Maze.WALL) {
                    continue;
                }
                boolean horiz = cells[y][x - 1] != Maze.WALL && cells[y][x + 1] != Maze.WALL;
                boolean vert = cells[y - 1][x] != Maze.WALL && cells[y + 1][x] != Maze.WALL;
                if (horiz ^ vert) {
                    candidates.add(new int[] {x, y});
                }
            }
        }
        Collections.shuffle(candidates, rng);
        for (int i = 0; i < Math.min(braidBudget, candidates.size()); i++) {
            int[] wall = candidates.get(i);
            cells[wall[1]][wall[0]] = Maze.OPEN;
        }

        // Place START near the top-left carved cell; EXIT at a far open cell (by Manhattan).
        int sx = startX;
        int sy = startY;
        int ex = sx;
        int ey = sy;
        int best = -1;
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                if (cells[y][x] == Maze.WALL) {
                    continue;
                }
                int dist = Math.abs(x - sx) + Math.abs(y - sy);
                // Prefer bottom-right quadrant when distances tie.
                int bias = x + y;
                int score = dist * 1000 + bias;
                if (score > best) {
                    best = score;
                    ex = x;
                    ey = y;
                }
            }
        }

        cells[sy][sx] = Maze.START;
        cells[ey][ex] = Maze.EXIT;

        // Pits only at dead-end terminals (spur tips) — never on the through-path to EXIT.
        placePits(cells, sx, sy, ex, ey, rng);

        // If caller asked for an even size, pad one wall column/row so Maze(String[]) matches request.
        String[] rows = toRows(cells, width, height, w, h);
        Maze maze = new Maze(rows);
        if (!maze.hasPathStartToExit() || !maze.hasPitFreePathStartToExit()) {
            // Extremely unlikely with a carved spanning tree; fall back to a retry with perturbed seed.
            return generate(width, height, seed + 0x9E3779B97F4A7C15L, loops);
        }
        return maze;
    }

    /**
     * Place pitfall cells only at a few dead-end terminals (open degree 1).
     *
     * Rules:
     *  - only the tip cell of a dead-end spur — never mid-corridor / through-path
     *  - only 2–3 tips get pits (seed picks which); remaining dead ends stay plain
     *  - if the maze has fewer than 2–3 terminals, use whatever exists
     *  - never on START/EXIT; never in front of / beside EXIT (Chebyshev ≤ 2)
     *  - solution path to EXIT never contains a pit
     *  - ORION cannot sense pits ahead of time; they only hurt on contact (−10)
     */
    private static void placePits(char[][] cells, int sx, int sy, int ex, int ey, Random rng) {
        int h = cells.length;
        int w = cells[0].length;
        List<int[]> terminals = new ArrayList<>();
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                if (cells[y][x] != Maze.OPEN) {
                    continue;
                }
                if ((x == sx && y == sy) || (x == ex && y == ey)) {
                    continue;
                }
                // Keep a clear zone around EXIT — no pits in front of the door.
                if (Math.max(Math.abs(x - ex), Math.abs(y - ey)) <= 2) {
                    continue;
                }
                if (openDegree(cells, x, y) == 1) {
                    terminals.add(new int[] {x, y});
                }
            }
        }
        Collections.shuffle(terminals, rng);
        // Only 2–3 dead-end tips get pits (seed picks which). Fewer terminals → use what we have.
        int want = terminals.size() >= 3 ? (2 + rng.nextInt(2)) : terminals.size();
        int target = Math.min(want, terminals.size());
        int minSep = (w * h) >= 240 ? 4 : 3;
        List<int[]> placed = new ArrayList<>();
        for (int[] p : terminals) {
            if (placed.size() >= target) {
                break;
            }
            boolean far = true;
            for (int[] q : placed) {
                int d = Math.max(Math.abs(p[0] - q[0]), Math.abs(p[1] - q[1]));
                if (d < minSep) {
                    far = false;
                    break;
                }
            }
            if (!far) {
                continue;
            }
            cells[p[1]][p[0]] = Maze.TRAP;
            // Belt-and-suspenders: refuse any placement that blocks the pit-free route.
            if (!pitFreePathExists(cells, sx, sy, ex, ey)) {
                cells[p[1]][p[0]] = Maze.OPEN;
                continue;
            }
            placed.add(p);
        }
    }

    /** Count walkable neighbors (open / start / exit — not walls or pits). */
    private static int openDegree(char[][] cells, int x, int y) {
        int h = cells.length;
        int w = cells[0].length;
        int n = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            int nx = x + d[0];
            int ny = y + d[1];
            if (nx < 0 || ny < 0 || nx >= w || ny >= h) {
                continue;
            }
            char c = cells[ny][nx];
            if (c == Maze.WALL || c == Maze.TRAP) {
                continue;
            }
            n += 1;
        }
        return n;
    }

    /** BFS treating pits as blocked — used while placing so EXIT stays reachable without pits. */
    private static boolean pitFreePathExists(char[][] cells, int sx, int sy, int ex, int ey) {
        int h = cells.length;
        int w = cells[0].length;
        boolean[][] seen = new boolean[h][w];
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        q.add(new int[] {sx, sy});
        seen[sy][sx] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] cur = q.removeFirst();
            if (cur[0] == ex && cur[1] == ey) {
                return true;
            }
            for (int[] d : dirs) {
                int nx = cur[0] + d[0];
                int ny = cur[1] + d[1];
                if (nx < 0 || ny < 0 || nx >= w || ny >= h || seen[ny][nx]) {
                    continue;
                }
                char c = cells[ny][nx];
                if (c == Maze.WALL || c == Maze.TRAP) {
                    continue;
                }
                seen[ny][nx] = true;
                q.add(new int[] {nx, ny});
            }
        }
        return false;
    }

    /** Default loop count scales gently with maze area so hard tiers stay "snarly". */
    public static int defaultLoopsForSize(int width, int height) {
        int area = width * height;
        if (area >= 350) {
            return 18;
        }
        if (area >= 240) {
            return 12;
        }
        if (area >= 160) {
            return 8;
        }
        if (area >= 90) {
            return 4;
        }
        return 1;
    }

    public static Maze generate(int width, int height, long seed) {
        return generate(width, height, seed, defaultLoopsForSize(width, height));
    }

    private static void carve(char[][] cells, boolean[][] visited, int x, int y, Random rng) {
        visited[y][x] = true;
        cells[y][x] = Maze.OPEN;
        int[][] dirs = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}};
        shuffle(dirs, rng);
        for (int[] d : dirs) {
            int nx = x + d[0];
            int ny = y + d[1];
            if (ny <= 0 || nx <= 0 || ny >= cells.length - 1 || nx >= cells[0].length - 1) {
                continue;
            }
            if (visited[ny][nx]) {
                continue;
            }
            cells[y + d[1] / 2][x + d[0] / 2] = Maze.OPEN;
            carve(cells, visited, nx, ny, rng);
        }
    }

    private static void shuffle(int[][] dirs, Random rng) {
        for (int i = dirs.length - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int[] tmp = dirs[i];
            dirs[i] = dirs[j];
            dirs[j] = tmp;
        }
    }

    private static String[] toRows(char[][] cells, int wantW, int wantH, int carvedW, int carvedH) {
        int outH = Math.max(wantH, carvedH);
        int outW = Math.max(wantW, carvedW);
        String[] rows = new String[outH];
        for (int y = 0; y < outH; y++) {
            StringBuilder sb = new StringBuilder(outW);
            for (int x = 0; x < outW; x++) {
                if (y < carvedH && x < carvedW) {
                    sb.append(cells[y][x]);
                } else {
                    sb.append(Maze.WALL);
                }
            }
            rows[y] = sb.toString();
        }
        return rows;
    }
}
