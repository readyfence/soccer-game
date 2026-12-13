package orion.maze;

/**
 * The maze is a grid of cells.
 *
 * Legend used when we build the maze from strings:
 *   #  wall (cannot walk here)
 *   .  open floor
 *   S  start position
 *   E  exit (goal)
 *
 * Rows go top → bottom (y increases downward on screen).
 * Columns go left → right (x increases to the right).
 */
public class Maze {
    public static final char WALL = '#';
    public static final char OPEN = '.';
    public static final char START = 'S';
    public static final char EXIT = 'E';

    private final char[][] cells;
    private final int width;
    private final int height;
    private final int startX;
    private final int startY;
    private final int exitX;
    private final int exitY;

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
    }

    /**
     * Easy beginner maze (default): short path, only a couple of walls.
     * Look for the moving dot 'o' when running with --terminal.
     */
    public static Maze easyMaze() {
        return new Maze(new String[] {
            "#######",
            "#S....#",
            "#.##..#",
            "#....E#",
            "#######"
        });
    }

    /** Slightly harder practice maze with more corridors. */
    public static Maze smallPracticeMaze() {
        return new Maze(new String[] {
            "#########",
            "#S..#...#",
            "#.#.#.#.#",
            "#.#...#.#",
            "#.#####.#",
            "#.......#",
            "###.#.###",
            "#....E..#",
            "#########"
        });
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

    /** True if the robot can stand on this cell. */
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

    public boolean isWall(int x, int y) {
        if (!inBounds(x, y)) {
            return true;
        }
        return cells[y][x] == WALL;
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
