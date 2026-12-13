package orion.maze;

/**
 * One stage in the curriculum: a named maze plus how we decide it is "mastered".
 *
 * After ORION exits quickly enough, several times in a row, we move to a harder level.
 * Each level adds more dead ends and wrong-turn branches than the last.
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

    /**
     * Built-in ladder: clear START → EXIT every time, then traps get nastier.
     *
     * Level 1 — open room, almost no wrong turns
     * Level 2 — one dead-end spur
     * Level 3 — bends + a few dead ends
     * Level 4 — branching corridors with wrong turns
     * Level 5 — dense traps / long false corridors
     * Level 6 — large maze with many dead ends
     */
    public static MazeLevel[] curriculum() {
        return new MazeLevel[] {
            // Level 1: tiny open maze — must clear this before anything harder.
            new MazeLevel(1, "level1-open", new Maze(new String[] {
                "#####",
                "#S..#",
                "#..E#",
                "#####"
            }), 8, 3),

            // Level 2: short path, one dead-end spur that looks tempting.
            new MazeLevel(2, "level2-spur", new Maze(new String[] {
                "#######",
                "#S....#",
                "#.###.#",
                "#...#.#",
                "###.#E#",
                "#######"
            }), 16, 3),

            // Level 3: bends + two dead ends (wrong turns).
            new MazeLevel(3, "level3-bends", new Maze(new String[] {
                "#########",
                "#S......#",
                "#.#####.#",
                "#.....#.#",
                "###.#...#",
                "#...###.#",
                "#.#....E#",
                "#########"
            }), 28, 3),

            // Level 4: branching corridors — several wrong-turn pockets.
            new MazeLevel(4, "level4-branches", new Maze(new String[] {
                "###########",
                "#S..#.....#",
                "###.#.###.#",
                "#...#...#.#",
                "#.#####.#.#",
                "#.....#...#",
                "###.#.###.#",
                "#...#....E#",
                "###########"
            }), 45, 3),

            // Level 5: denser traps — long false corridors and tight turns.
            new MazeLevel(5, "level5-traps", new Maze(new String[] {
                "#############",
                "#S#.......#.#",
                "#.#.#####.#.#",
                "#...#...#...#",
                "###.#.#.###.#",
                "#...#.#.....#",
                "#.###.#####.#",
                "#.....#...#.#",
                "#####.#.#.#.#",
                "#.......#..E#",
                "#############"
            }), 80, 3),

            // Level 6: large maze with many dead ends and wrong turns.
            new MazeLevel(6, "level6-labyrinth", new Maze(new String[] {
                "###############",
                "#S..#.........#",
                "###.#.#######.#",
                "#...#.#.....#.#",
                "#.###.#.###.#.#",
                "#.#...#...#...#",
                "#.#.#####.#.###",
                "#.#.....#.#...#",
                "#.#####.#.###.#",
                "#.....#.#.#...#",
                "###.#.#.#.#.###",
                "#...#...#....E#",
                "###############"
            }), 120, 3)
        };
    }

    public static MazeLevel byName(String name) {
        if (name == null || name.isBlank() || name.equalsIgnoreCase("easy") || name.equalsIgnoreCase("curriculum")) {
            return curriculum()[1]; // level2 as a single-maze default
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
