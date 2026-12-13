package orion.maze;

/**
 * Honest school grade for one clear attempt.
 *
 * {@code 100} is hard: needs a shortest-path clear with no wasted revisits,
 * no pits, no dead-end re-entries, and a clean vacuum job.
 * Pits cost 10 points each. Dead-end re-entries cost 5 each (cap 25).
 * Vacuum is all-or-nothing: +10 if every crumb is collected, else −5 flat.
 */
public final class RunGrade {
    public final int base;
    public final int revisitPenalty;
    public final int trapHits;
    public final int trapPenalty;
    public final int deadEndReentries;
    public final int deadEndPenalty;
    public final int itemsCollected;
    public final int itemsTotal;
    public final int itemBonus;
    public final int itemMissPenalty;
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
        this(base, revisitPenalty, trapHits, 0, 0, 0, score, steps, shortest, wastedRevisits);
    }

    public RunGrade(
            int base,
            int revisitPenalty,
            int trapHits,
            int deadEndReentries,
            int score,
            int steps,
            int shortest,
            int wastedRevisits
    ) {
        this(base, revisitPenalty, trapHits, deadEndReentries, 0, 0, score, steps, shortest, wastedRevisits);
    }

    public RunGrade(
            int base,
            int revisitPenalty,
            int trapHits,
            int deadEndReentries,
            int itemsCollected,
            int itemsTotal,
            int score,
            int steps,
            int shortest,
            int wastedRevisits
    ) {
        this.base = clamp(base, 0, 100);
        this.revisitPenalty = Math.max(0, revisitPenalty);
        this.trapHits = Math.max(0, trapHits);
        this.trapPenalty = this.trapHits * 10;
        this.deadEndReentries = Math.max(0, deadEndReentries);
        this.deadEndPenalty = Math.min(25, this.deadEndReentries * 5);
        this.itemsCollected = Math.max(0, itemsCollected);
        this.itemsTotal = Math.max(0, itemsTotal);
        int[] vacuum = vacuumAdjust(this.itemsCollected, this.itemsTotal);
        this.itemBonus = vacuum[0];
        this.itemMissPenalty = vacuum[1];
        this.steps = Math.max(0, steps);
        this.shortest = Math.max(1, shortest);
        this.wastedRevisits = Math.max(0, wastedRevisits);
        this.score = clamp(score, 0, 100);
    }

    public static RunGrade grade(
            int steps,
            int shortest,
            int wastedRevisits,
            int trapHits,
            int deadEndReentries,
            int itemsCollected,
            int itemsTotal
    ) {
        int safeSteps = Math.max(steps, 1);
        int safeShortest = Math.max(shortest, 1);
        double ratio = (double) safeShortest / (double) safeSteps;
        int base = (int) Math.round(100.0 * Math.pow(Math.min(1.0, ratio), 1.25));
        if (safeSteps > safeShortest && base >= 100) {
            base = 99;
        }
        int revisitPenalty = Math.min(40, Math.max(0, wastedRevisits) * 3);
        int trapPenalty = Math.max(0, trapHits) * 10;
        int deadPenalty = Math.min(25, Math.max(0, deadEndReentries) * 5);
        int collected = Math.max(0, itemsCollected);
        int total = Math.max(0, itemsTotal);
        int[] vacuum = vacuumAdjust(collected, total);
        int itemBonus = vacuum[0];
        int itemMiss = vacuum[1];
        int score = Math.max(0, Math.min(100,
                base - revisitPenalty - trapPenalty - deadPenalty + itemBonus - itemMiss));
        return new RunGrade(
                base, revisitPenalty, trapHits, deadEndReentries,
                collected, total,
                score, safeSteps, safeShortest, wastedRevisits
        );
    }

    public static RunGrade grade(
            int steps,
            int shortest,
            int wastedRevisits,
            int trapHits,
            int deadEndReentries
    ) {
        return grade(steps, shortest, wastedRevisits, trapHits, deadEndReentries, 0, 0);
    }

    public static RunGrade grade(int steps, int shortest, int wastedRevisits, int trapHits) {
        return grade(steps, shortest, wastedRevisits, trapHits, 0, 0, 0);
    }

    /** {@code [bonus, missPenalty]} — all crumbs = +10, otherwise −5 flat (0/0 when none). */
    private static int[] vacuumAdjust(int collected, int total) {
        if (total <= 0) {
            return new int[] {0, 0};
        }
        if (collected >= total) {
            return new int[] {10, 0};
        }
        return new int[] {0, 5};
    }

    public String logLine() {
        return "score " + score + "/100"
                + " | base " + base
                + " | revisit -" + revisitPenalty
                + " | traps " + trapHits + "x-10"
                + " | deadend -" + deadEndPenalty
                + " | items " + itemsCollected + "/" + itemsTotal
                + " (+" + itemBonus + "/-" + itemMissPenalty + ")";
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
