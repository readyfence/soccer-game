package orion.maze;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The maze is a grid of cells.
 *
 * Legend used when we build the maze from strings:
 *   #  wall (cannot walk here)
 *   .  open floor
 *   S  start position
 *   E  exit (goal)
 *   T  pit (walkable hazard)
 *
 * Landmarks are an overlay (not a grid letter) photographed by the camera.
 * Vacuum/debris overlay exists in code but is unused (v5-no-items).
 *
 * Rows go top → bottom (y increases downward on screen).
 * Columns go left → right (x increases to the right).
 */
public class Maze {
    public static final char WALL = '#';
    public static final char OPEN = '.';
    public static final char START = 'S';
    public static final char EXIT = 'E';
    /** Walkable hazard: -10 school points each time ORION steps on it. */
    public static final char TRAP = 'T';

    private final char[][] cells;
    private final int width;
    private final int height;
    private final int startX;
    private final int startY;
    private final int exitX;
    private final int exitY;
    private final Map<Long, Landmark> landmarks = new HashMap<>();
    private final Map<Long, DebrisItem> debris = new HashMap<>();

    public Maze(String[] rows) {
        if (rows == null || rows.length == 0) {
            throw new IllegalArgumentException("Maze needs at least one row");
        }
        this.height = rows.length;
        this.width = rows[0].length();
        this.cells = new char[height][width];

        int sx = -1;
        int sy = -1;
        int ex = -1;
        int ey = -1;

        for (int y = 0; y < height; y++) {
            if (rows[y].length() != width) {
                throw new IllegalArgumentException("All maze rows must be the same length");
            }
            for (int x = 0; x < width; x++) {
                char c = rows[y].charAt(x);
                cells[y][x] = c;
                if (c == START) {
                    sx = x;
                    sy = y;
                } else if (c == EXIT) {
                    ex = x;
                    ey = y;
                }
            }
        }

        if (sx < 0 || sy < 0) {
            throw new IllegalArgumentException("Maze must contain a start 'S'");
        }
        if (ex < 0 || ey < 0) {
            throw new IllegalArgumentException("Maze must contain an exit 'E'");
        }

        this.startX = sx;
        this.startY = sy;
        this.exitX = ex;
        this.exitY = ey;

        // Distinctive markers for the camera (junctions + corridors).
        LandmarkPlacer.place(this);
        // Vacuum/items removed (v5-no-items). VacuumDriver remains unused.
        // DebrisPlacer.place(this);
    }

    public void setLandmarks(List<Landmark> marks) {
        landmarks.clear();
        if (marks == null) {
            return;
        }
        for (Landmark mark : marks) {
            landmarks.put(cellKey(mark.x, mark.y), mark);
        }
    }

    public Landmark getLandmark(int x, int y) {
        return landmarks.get(cellKey(x, y));
    }

    public List<Landmark> allLandmarks() {
        List<Landmark> list = new ArrayList<>(landmarks.values());
        list.sort((a, b) -> a.id.compareTo(b.id));
        return Collections.unmodifiableList(list);
    }

    public int landmarkCount() {
        return landmarks.size();
    }

    public void setDebris(List<DebrisItem> items) {
        debris.clear();
        if (items == null) {
            return;
        }
        for (DebrisItem item : items) {
            // Never store debris on pits — placer should already skip them.
            if (isTrap(item.x, item.y)) {
                continue;
            }
            debris.put(cellKey(item.x, item.y), item);
        }
    }

    public DebrisItem getDebris(int x, int y) {
        return debris.get(cellKey(x, y));
    }

    public List<DebrisItem> allDebris() {
        List<DebrisItem> list = new ArrayList<>(debris.values());
        list.sort((a, b) -> a.id.compareTo(b.id));
        return Collections.unmodifiableList(list);
    }

    public int debrisCount() {
        return debris.size();
    }

    public int debrisRemainingCount() {
        int n = 0;
        for (DebrisItem item : debris.values()) {
            if (!item.isCollected()) {
                n += 1;
            }
        }
        return n;
    }

    public void resetDebrisCollected() {
        for (DebrisItem item : debris.values()) {
            item.resetCollected();
        }
    }

    /** True when no debris sits on a pit cell (invariant). */
    public boolean debrisNeverOnPits() {
        for (DebrisItem item : debris.values()) {
            if (isTrap(item.x, item.y)) {
                return false;
            }
        }
        return true;
    }

    private static long cellKey(int x, int y) {
        return (((long) x) << 32) ^ (y & 0xffffffffL);
    }

    /**
     * Easy beginner maze (default): short path with one dead-end spur.
     * Look for the moving dot 'o' when running with --terminal.
     * Matches curriculum level2-spur.
     */
    public static Maze easyMaze() {
        return new Maze(new String[] {
            "#######",
            "#S....#",
            "#.###.#",
            "#...#.#",
            "###.#E#",
            "#######"
        });
    }

    /**
     * Harder practice maze with branching corridors and wrong turns.
     * Matches curriculum level4-branches.
     */
    public static Maze smallPracticeMaze() {
        return new Maze(new String[] {
            "###########",
            "#S..#.....#",
            "###.#.###.#",
            "#...#...#.#",
            "#.#####.#.#",
            "#.....#...#",
            "###.#.###.#",
            "#...#....E#",
            "###########"
        });
    }

    /** True if there is any walkable path from START to EXIT (BFS). Pits are walkable. */
    public boolean hasPathStartToExit() {
        return hasPath(false);
    }

    /**
     * True if ORION can reach EXIT without stepping on any pit.
     * Mazes must always keep at least one pit-free route.
     */
    public boolean hasPitFreePathStartToExit() {
        return hasPath(true);
    }

    private boolean hasPath(boolean avoidPits) {
        boolean[][] seen = new boolean[height][width];
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        q.add(new int[] {startX, startY});
        seen[startY][startX] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] cur = q.removeFirst();
            if (cur[0] == exitX && cur[1] == exitY) {
                return true;
            }
            for (int[] d : dirs) {
                int nx = cur[0] + d[0];
                int ny = cur[1] + d[1];
                if (!isWalkable(nx, ny) || seen[ny][nx]) {
                    continue;
                }
                if (avoidPits && isTrap(nx, ny)) {
                    continue;
                }
                seen[ny][nx] = true;
                q.add(new int[] {nx, ny});
            }
        }
        return false;
    }

    /** Pick a built-in maze by name: easy (default) or hard. */
    public static Maze byName(String name) {
        if (name == null || name.isBlank() || name.equalsIgnoreCase("easy")) {
            return easyMaze();
        }
        if (name.equalsIgnoreCase("hard") || name.equalsIgnoreCase("practice")) {
            return smallPracticeMaze();
        }
        throw new IllegalArgumentException("Unknown maze: " + name + " (use easy or hard)");
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getStartX() {
        return startX;
    }

    public int getStartY() {
        return startY;
    }

    public int getExitX() {
        return exitX;
    }

    public int getExitY() {
        return exitY;
    }

    public char getCell(int x, int y) {
        return cells[y][x];
    }

    public boolean inBounds(int x, int y) {
        return x >= 0 && y >= 0 && x < width && y < height;
    }

    /** True if the robot can stand on this cell (open, start, exit, or trap). */
    public boolean isWalkable(int x, int y) {
        if (!inBounds(x, y)) {
            return false;
        }
        char c = cells[y][x];
        return c != WALL;
    }

    public boolean isExit(int x, int y) {
        return x == exitX && y == exitY;
    }

    public boolean isTrap(int x, int y) {
        return inBounds(x, y) && cells[y][x] == TRAP;
    }

    public boolean isWall(int x, int y) {
        if (!inBounds(x, y)) {
            return true;
        }
        return cells[y][x] == WALL;
    }

    /**
     * Shortest pit-free path length from START to EXIT (cell hops).
     * Optimal clears never step in pits, so grading uses this length.
     */
    public int shortestPathLength() {
        boolean[][] seen = new boolean[height][width];
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        q.add(new int[] {startX, startY, 0});
        seen[startY][startX] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] cur = q.removeFirst();
            if (cur[0] == exitX && cur[1] == exitY) {
                return cur[2];
            }
            for (int[] d : dirs) {
                int nx = cur[0] + d[0];
                int ny = cur[1] + d[1];
                if (!isWalkable(nx, ny) || seen[ny][nx] || isTrap(nx, ny)) {
                    continue;
                }
                seen[ny][nx] = true;
                q.add(new int[] {nx, ny, cur[2] + 1});
            }
        }
        // Fallback: allow pits only if a hand-drawn maze has no pit-free route (should not happen).
        boolean[][] seen2 = new boolean[height][width];
        java.util.ArrayDeque<int[]> q2 = new java.util.ArrayDeque<>();
        q2.add(new int[] {startX, startY, 0});
        seen2[startY][startX] = true;
        while (!q2.isEmpty()) {
            int[] cur = q2.removeFirst();
            if (cur[0] == exitX && cur[1] == exitY) {
                return cur[2];
            }
            for (int[] d : dirs) {
                int nx = cur[0] + d[0];
                int ny = cur[1] + d[1];
                if (!isWalkable(nx, ny) || seen2[ny][nx]) {
                    continue;
                }
                seen2[ny][nx] = true;
                q2.add(new int[] {nx, ny, cur[2] + 1});
            }
        }
        return Math.max(1, Math.abs(exitX - startX) + Math.abs(exitY - startY));
    }

    /** Count trap cells in the maze. */
    public int trapCount() {
        int n = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (cells[y][x] == TRAP) {
                    n += 1;
                }
            }
        }
        return n;
    }

    /**
     * True when {@code (x,y)} is a dead-end tip: walkable with exactly one walkable neighbor.
     * Pits must sit only on these terminals (and never on START/EXIT / the solution path).
     */
    public boolean isDeadEndTerminal(int x, int y) {
        if (!isWalkable(x, y)) {
            return false;
        }
        int n = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            if (isWalkable(x + d[0], y + d[1])) {
                n += 1;
            }
        }
        return n == 1;
    }

    /** True when every pit is a dead-end terminal (and not START/EXIT). */
    public boolean pitsOnlyAtDeadEndTerminals() {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!isTrap(x, y)) {
                    continue;
                }
                if ((x == startX && y == startY) || (x == exitX && y == exitY)) {
                    return false;
                }
                if (!isDeadEndTerminal(x, y)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * True when no pit sits in front of / beside EXIT (Chebyshev distance ≤ 2).
     * Keeps the approach clear so the last steps to the door are never a pit tip.
     */
    public boolean noPitsNearExit() {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!isTrap(x, y)) {
                    continue;
                }
                if (Math.max(Math.abs(x - exitX), Math.abs(y - exitY)) <= 2) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Print the maze to the terminal (useful before the GUI exists). */
    public void printToTerminal() {
        for (int y = 0; y < height; y++) {
            StringBuilder line = new StringBuilder();
            for (int x = 0; x < width; x++) {
                line.append(cells[y][x]);
            }
            System.out.println(line);
        }
    }

    /** Print maze with a robot marker '@' and heading arrow hint. */
    public void printWithRobot(int robotX, int robotY, char heading) {
        for (int y = 0; y < height; y++) {
            StringBuilder line = new StringBuilder();
            for (int x = 0; x < width; x++) {
                if (x == robotX && y == robotY) {
                    line.append(headingSymbol(heading));
                } else {
                    line.append(cells[y][x]);
                }
            }
            System.out.println(line);
        }
    }

    private static char headingSymbol(char heading) {
        return switch (heading) {
            case 'N' -> '^';
            case 'E' -> '>';
            case 'S' -> 'v';
            case 'W' -> '<';
            default -> '@';
        };
    }
}
