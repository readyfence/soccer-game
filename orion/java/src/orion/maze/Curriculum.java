package orion.maze;

/**
 * Tracks which maze level ORION is on, and when to advance.
 *
 * Rule: if the robot reaches the exit in <= masteryStepLimit steps,
 * streak++. After streak hits masteryStreakNeeded, advance one level.
 * A slow exit or a failure resets the streak.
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

    public boolean isComplete() {
        return levelIndex >= levels.length - 1 && streak >= current().getMasteryStreakNeeded();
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
     * Important: ORION must actually REACH THE EXIT before streak credit.
     * Failing / timing out never advances the curriculum.
     *
     * @return true if the curriculum advanced to a harder maze
     */
    public boolean recordEpisode(boolean reachedExit, int steps) {
        MazeLevel level = current();

        // Gate: get through the exit first. No exit ⇒ streak resets, no advance.
        if (!reachedExit || steps <= 0) {
            streak = 0;
            return false;
        }

        if (steps <= level.getMasteryStepLimit()) {
            streak += 1;
        } else {
            // Got through, but too slowly — keep practicing this maze.
            streak = 0;
        }

        if (streak >= level.getMasteryStreakNeeded() && hasNext()) {
            levelIndex += 1;
            streak = 0;
            totalAdvances += 1;
            return true;
        }
        return false;
    }

    public String statusLine() {
        MazeLevel level = current();
        return String.format(
                "Level %d/%d (%s) | streak %d/%d | limit <=%d steps",
                level.getIndex(),
                levels.length,
                level.getName(),
                streak,
                level.getMasteryStreakNeeded(),
                level.getMasteryStepLimit()
        );
    }
}
