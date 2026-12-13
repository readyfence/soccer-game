package orion.maze;

/**
 * Tracks which maze level ORION is on, and when to advance.
 *
 * Rule: as soon as ORION reaches the EXIT, jump to a harder maze.
 * Failing / timing out never advances. Clearing the hardest maze
 * marks the ladder complete (forever mode then hard-tier restarts).
 */
public class Curriculum {
    private final MazeLevel[] levels;
    private int levelIndex;
    private int streak;
    private int totalAdvances;

    public Curriculum(MazeLevel[] levels) {
        if (levels == null || levels.length == 0) {
            throw new IllegalArgumentException("Curriculum needs at least one level");
        }
        this.levels = levels;
        this.levelIndex = 0;
        this.streak = 0;
        this.totalAdvances = 0;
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

    /** Start the ladder over from level 1. */
    public void resetToStart() {
        levelIndex = 0;
        streak = 0;
    }

    /**
     * After a full clear, jump back to the hard tier (not the easy teaching mazes)
     * so forever training keeps feeling challenging.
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
    }

    /**
     * Record the result of one episode.
     *
     * As soon as ORION reaches the exit, advance one level (make it harder).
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
                level.getName()
        );
    }
}
