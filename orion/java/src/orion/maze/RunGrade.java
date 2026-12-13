package orion.maze;

/**
 * Honest school grade for one clear attempt.
 *
 * {@code 100} is hard: needs a shortest-path clear with no wasted revisits and no traps.
 * Traps cost 10 points each (stackable, floor at 0).
 */
public final class RunGrade {
    public final int base;
    public final int revisitPenalty;
    public final int trapHits;
    public final int trapPenalty;
    public final int score;
    public final int steps;
    public final int shortest;
    public final int wastedRevisits;

    public RunGrade(
            int base,
            int revisitPenalty,
            int trapHits,
            int score,
            int steps,
            int shortest,
            int wastedRevisits
    ) {
        this.base = clamp(base, 0, 100);
        this.revisitPenalty = Math.max(0, revisitPenalty);
        this.trapHits = Math.max(0, trapHits);
        this.trapPenalty = this.trapHits * 10;
        this.steps = Math.max(0, steps);
        this.shortest = Math.max(1, shortest);
        this.wastedRevisits = Math.max(0, wastedRevisits);
        this.score = clamp(score, 0, 100);
    }

    /**
     * Grade a finished clear.
     *
     * @param steps           steps taken to exit
     * @param shortest        BFS shortest path length (cell hops)
     * @param wastedRevisits  times ORION stepped onto a cell again without needing to backtrack
     * @param trapHits        times ORION entered a trap cell
     */
    public static RunGrade grade(int steps, int shortest, int wastedRevisits, int trapHits) {
        int safeSteps = Math.max(steps, 1);
        int safeShortest = Math.max(shortest, 1);
        // Efficiency base: 100 only when steps == shortest. Twice as long → ~50.
        double ratio = (double) safeShortest / (double) safeSteps;
        // Slightly strict curve so near-optimal is still short of 100.
        int base = (int) Math.round(100.0 * Math.pow(Math.min(1.0, ratio), 1.25));
        if (safeSteps > safeShortest && base >= 100) {
            base = 99;
        }
        int revisitPenalty = Math.min(40, Math.max(0, wastedRevisits) * 3);
        int trapPenalty = Math.max(0, trapHits) * 10;
        int score = Math.max(0, base - revisitPenalty - trapPenalty);
        return new RunGrade(base, revisitPenalty, trapHits, score, safeSteps, safeShortest, wastedRevisits);
    }

    public String logLine() {
        return "score " + score + "/100"
                + " | base " + base
                + " | revisit -" + revisitPenalty
                + " | traps " + trapHits + "x-10";
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
