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
    /**
     * Layout seed. {@code 0} means the hand-drawn teaching maze; non-zero means a
     * {@link MazeGenerator} layout (hard-tier forever practice).
     */
    private final long seed;

    public MazeLevel(int index, String name, Maze maze, int masteryStepLimit, int masteryStreakNeeded) {
        this(index, name, maze, masteryStepLimit, masteryStreakNeeded, 0L);
    }

    public MazeLevel(
            int index,
            String name,
            Maze maze,
            int masteryStepLimit,
            int masteryStreakNeeded,
            long seed
    ) {
        this.index = index;
        this.name = name;
        this.maze = maze;
        this.masteryStepLimit = masteryStepLimit;
        this.masteryStreakNeeded = masteryStreakNeeded;
        this.seed = seed;
    }

    public int getIndex() {
        return index;
    }

    public String getName() {
        return name;
    }

    /** Name plus seed when the layout was generated (for logs / canvas). */
    public String getDisplayName() {
        if (seed == 0L) {
            return name;
        }
        return name + " seed=" + seed;
    }

    public Maze getMaze() {
        return maze;
    }

    public long getSeed() {
        return seed;
    }

    public boolean isGenerated() {
        return seed != 0L;
    }

    public int getMasteryStepLimit() {
        return masteryStepLimit;
    }

    public int getMasteryStreakNeeded() {
        return masteryStreakNeeded;
    }

    /**
     * Same tier metadata, freshly carved layout (keeps width/height of the template maze).
     * Used when forever mode advances or hard-tier restarts so ORION never re-drills one ASCII art.
     */
    public MazeLevel withFreshLayout(long newSeed) {
        Maze fresh = MazeGenerator.generate(maze.getWidth(), maze.getHeight(), newSeed);
        return new MazeLevel(index, name, fresh, masteryStepLimit, masteryStreakNeeded, newSeed);
    }

    /**
     * Built-in ladder: clear START → EXIT every time, then traps get nastier.
     *
     * Levels 1–3 teach basics; 4–6 add real dead ends; 7–9 are long wrong-turn mazes.
     */
    public static MazeLevel[] curriculum() {
        return new MazeLevel[] {
            // Level 1: tiny open maze — must clear this before anything harder.
            new MazeLevel(1, "level1-open", new Maze(new String[] {
                "#####",
                "#S..#",
                "#..E#",
                "#####"
            }), 8, 2),

            // Level 2: short path, one dead-end spur that looks tempting.
            new MazeLevel(2, "level2-spur", new Maze(new String[] {
                "#######",
                "#S....#",
                "#.###.#",
                "#...#.#",
                "###.#E#",
                "#######"
            }), 16, 2),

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
            }), 28, 2),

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

            // Level 5: denser traps — long false corridors, tight turns, and corridor pits (T).
            // Pit-free route remains around the hazards.
            new MazeLevel(5, "level5-traps", new Maze(new String[] {
                "#############",
                "#S#.......#.#",
                "#.#.#####.#.#",
                "#...#...#...#",
                "###.#.#.###.#",
                "#...#T#..T..#",
                "#.###.#####.#",
                "#.....#...#.#",
                "#####.#.#.#.#",
                "#.......#..E#",
                "#############"
            }), 80, 3),

            // Level 6: large maze with many dead ends, wrong turns, and spread pits.
            // Pits sit off a verified pit-free route to EXIT.
            new MazeLevel(6, "level6-labyrinth", new Maze(new String[] {
                "###############",
                "#S..#.........#",
                "###.#.#######.#",
                "#...#.#....T#.#",
                "#.###.#.###.#.#",
                "#.#...#...#...#",
                "#.#.#####.#.###",
                "#.#.....#.#...#",
                "#.#####.#.###.#",
                "#.....#.#.#...#",
                "###.#.#.#.#.###",
                "#T..#...#....E#",
                "###############"
            }), 120, 3),

            // Level 7: bigger grid, false corridors / dead ends, spread corridor pits.
            new MazeLevel(7, "level7-gauntlet", new Maze(new String[] {
                "#################",
                "#S#.....#.......#",
                "#.#.###.#.#####.#",
                "#...#...#.#...#.#",
                "#####.###.#.#.#.#",
                "#.....#...#.#.T.#",
                "#.###.#.###.###.#",
                "#.#...#.....#...#",
                "#.#.#########.#.#",
                "#.#.....T.....#.#",
                "#.###########.#.#",
                "#.............#E#",
                "#################"
            }), 160, 3),

            // Level 8: long winding path with wrong-turn pockets and pits.
            // Pits sit off a verified pit-free route to EXIT.
            new MazeLevel(8, "level8-snarl", new Maze(new String[] {
                "###################",
                "#S..#T........#...#",
                "###.#.#######.#.#.#",
                "#...#.#.....#...#.#",
                "#.###.#.###.#####.#",
                "#.#...#...#.......#",
                "#.#.#####.#######.#",
                "#.#.....#.#.....#.#",
                "#.#####.#.#.###.#.#",
                "#.....#.#.#.#...#.#",
                "#####.#.#.#.#.###.#",
                "#.....#...#.#.....#",
                "#.#########.#####.#",
                "#..............T#E#",
                "###################"
            }), 200, 3),

            // Level 9: hardest — dense dead ends, false spurs, choke points, pits.
            new MazeLevel(9, "level9-nightmare", new Maze(new String[] {
                "#####################",
                "#S#.........#.......#",
                "#.#.#######.#.#####.#",
                "#...#.....#.#.#...#.#",
                "#####.###.#.#.#.#.#.#",
                "#.....#...#.#...#.#.#",
                "#.###.#.###.#####.#.#",
                "#.#...#......T....#.#",
                "#.#.###############.#",
                "#.#...............#.#",
                "#.###############.#.#",
                "#.#.....#.........#.#",
                "#.#.###.#.#######.#.#",
                "#...#...#.#.....#...#",
                "#####.###.#.###.#####",
                "#.......#T..#.......#",
                "#.#############.###.#",
                "#.................#E#",
                "#####################"
            }), 260, 4)
        };
    }

    /** Index of the first "hard practice" level used after a full ladder clear. */
    public static int hardPracticeStartIndex() {
        // level5-traps (0-based index 4) — skip the easy teaching mazes on forever loops.
        return 4;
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
