package orion.maze;

/**
 * Tracks which maze level ORION is on, and when to advance.
 *
 * Rule: as soon as ORION reaches the EXIT, jump to a harder maze.
 * Failing / timing out never advances. Clearing the hardest maze
 * marks the ladder complete (forever mode then hard-tier restarts).
 *
 * Hard-tier stages (level 5+) get a freshly generated layout on every visit so
 * forever mode is not stuck replaying the same ASCII snarl / gauntlet forever.
 */
public class Curriculum {
    private final MazeLevel[] levels;
    private int levelIndex;
    private int streak;
    private int totalAdvances;
    private long seedCursor;

    public Curriculum(MazeLevel[] levels) {
        if (levels == null || levels.length == 0) {
            throw new IllegalArgumentException("Curriculum needs at least one level");
        }
        this.levels = levels;
        this.levelIndex = 0;
        this.streak = 0;
        this.totalAdvances = 0;
        this.seedCursor = System.nanoTime() ^ 0xC0FFEE5EEDL;
    }

    public static Curriculum defaultCurriculum() {
        return new Curriculum(MazeLevel.curriculum());
    }

    public MazeLevel current() {
        return levels[levelIndex];
    }

    public int getLevelIndex() {
        return levelIndex;
    }

    public int getStreak() {
        return streak;
    }

    public int getTotalAdvances() {
        return totalAdvances;
    }

    public boolean hasNext() {
        return levelIndex < levels.length - 1;
    }

    /** True right after ORION solves the hardest maze (ready for hard-tier restart). */
    public boolean isComplete() {
        return levelIndex >= levels.length - 1 && streak >= 1;
    }

    /** Start the ladder over from level 1 (keeps hand-drawn teaching mazes). */
    public void resetToStart() {
        levelIndex = 0;
        streak = 0;
    }

    /**
     * After a full clear, jump back to the hard tier (not the easy teaching mazes)
     * and carve a brand-new layout so the restart is not the same maze again.
     */
    public void resetToHardPractice() {
        int hard = MazeLevel.hardPracticeStartIndex();
        if (hard < 0) {
            hard = 0;
        }
        if (hard >= levels.length) {
            hard = levels.length - 1;
        }
        levelIndex = hard;
        streak = 0;
        refreshHardTierFrom(levelIndex);
    }

    /**
     * Record the result of one episode.
     *
     * As soon as ORION reaches the exit, advance one level (make it harder) and
     * regenerate that next hard-tier layout.
     * Failing / timing out never advances.
     *
     * @return true if the curriculum advanced to a harder maze
     */
    public boolean recordEpisode(boolean reachedExit, int steps) {
        // Gate: get through the exit first. No exit ⇒ no advance.
        if (!reachedExit || steps <= 0) {
            streak = 0;
            return false;
        }

        // Solved this maze — level up immediately.
        streak = 1;
        if (hasNext()) {
            levelIndex += 1;
            streak = 0;
            totalAdvances += 1;
            // Teaching mazes 1–4 stay hand-drawn; hard tier always gets a fresh seed.
            if (levelIndex >= MazeLevel.hardPracticeStartIndex()) {
                levels[levelIndex] = levels[levelIndex].withFreshLayout(nextSeed());
            }
            return true;
        }
        // Hardest maze solved: stay here with streak=1 so isComplete() is true.
        return false;
    }

    public String statusLine() {
        MazeLevel level = current();
        return String.format(
                "Level %d/%d (%s) | solve once → harder",
                level.getIndex(),
                levels.length,
                level.getDisplayName()
        );
    }

    private void refreshHardTierFrom(int startIndex) {
        for (int i = Math.max(startIndex, MazeLevel.hardPracticeStartIndex()); i < levels.length; i++) {
            levels[i] = levels[i].withFreshLayout(nextSeed());
        }
    }

    private long nextSeed() {
        seedCursor = seedCursor * 6364136223846793005L + 1L;
        // Keep seeds positive and short enough to read on the canvas.
        long seed = Math.floorMod(seedCursor, 1_000_000_000L);
        if (seed == 0L) {
            seed = 1L;
        }
        return seed;
    }
}
