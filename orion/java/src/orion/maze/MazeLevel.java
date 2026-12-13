package orion.maze;

/**
 * One stage in the curriculum: a named maze plus how we decide it is "mastered".
 *
 * After ORION exits quickly enough, several times in a row, we move to a harder level.
 */
public class MazeLevel {
    private final int index;
    private final String name;
    private final Maze maze;
    /** Exit in this many steps (or fewer) counts as a strong solve. */
    private final int masteryStepLimit;
    /** How many strong solves in a row unlock the next level. */
    private final int masteryStreakNeeded;

    public MazeLevel(int index, String name, Maze maze, int masteryStepLimit, int masteryStreakNeeded) {
        this.index = index;
        this.name = name;
        this.maze = maze;
        this.masteryStepLimit = masteryStepLimit;
        this.masteryStreakNeeded = masteryStreakNeeded;
    }

    public int getIndex() {
        return index;
    }

    public String getName() {
        return name;
    }

    public Maze getMaze() {
        return maze;
    }

    public int getMasteryStepLimit() {
        return masteryStepLimit;
    }

    public int getMasteryStreakNeeded() {
        return masteryStreakNeeded;
    }

    /** Built-in ladder: each level is a little harder than the last. */
    public static MazeLevel[] curriculum() {
        return new MazeLevel[] {
            // Level 1: tiny open maze — must clear this before anything harder.
            new MazeLevel(1, "level1-open", new Maze(new String[] {
                "#####",
                "#S..#",
                "#..E#",
                "#####"
            }), 8, 3),

            new MazeLevel(2, "level2-easy", Maze.easyMaze(), 14, 3),

            new MazeLevel(3, "level3-bend", new Maze(new String[] {
                "########",
                "#S.....#",
                "#.####.#",
                "#......#",
                "####.#E#",
                "########"
            }), 22, 3),

            new MazeLevel(4, "level4-practice", Maze.smallPracticeMaze(), 40, 3),

            new MazeLevel(5, "level5-challenge", new Maze(new String[] {
                "###########",
                "#S#...#...#",
                "#.#.#.#.#.#",
                "#...#...#.#",
                "###.#####.#",
                "#.........#",
                "#.#######.#",
                "#.......#E#",
                "###########"
            }), 70, 3)
        };
    }

    public static MazeLevel byName(String name) {
        if (name == null || name.isBlank() || name.equalsIgnoreCase("easy") || name.equalsIgnoreCase("curriculum")) {
            return curriculum()[1]; // level2-easy as a single-maze default
        }
        if (name.equalsIgnoreCase("hard") || name.equalsIgnoreCase("practice")) {
            return curriculum()[3];
        }
        for (MazeLevel level : curriculum()) {
            if (level.name.equalsIgnoreCase(name) || ("level" + level.index).equalsIgnoreCase(name)) {
                return level;
            }
        }
        // Fall back to maze name helpers for compatibility.
        return new MazeLevel(0, name, Maze.byName(name), 50, 3);
    }
}
