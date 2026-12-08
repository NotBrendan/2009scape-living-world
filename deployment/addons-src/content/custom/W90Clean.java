package content.custom;

/**
 * w90 (the design notes, Herblore H1): -Dbots.herb.cleanOwn, default OFF. Not a money switch.
 *
 * A bot whose potion planner (W37Craft.planPotions, -Dbots.herb.potions) finds no potion batch cleans the grimy herbs it
 * already holds in its bank instead: 0 gp, no vial, no secondary, no bot-stock purchase, no shop, no sale. The engine's own
 * "clean" listener does the work (its xp, its level check, its Druidic Ritual check); the clean herbs go back to the bank,
 * where planPotions counts them as herbs in hand (ownH) for a later potion run. Clean-only is a fallback: any potion row wins.
 *
 * Like W6Herbs this class holds only the flag, the table, the pure rules and the counters (no engine class), so plain java
 * can test it (TestW90CleanOwn). With the flag off W37Craft never calls it and the hourly [W37] line is unchanged.
 */
final class W90Clean {
    private W90Clean() { }

    static final boolean ON = Boolean.getBoolean("bots.herb.cleanOwn");

    /** {grimy, clean, clean level}: the engine's Herbs enum (server.jar content.global.skill.herblore.Herbs, javap-checked). */
    static final int[][] ROWS = {
            {199, 249, 3},     // guam
            {201, 251, 5},     // marrentill
            {203, 253, 11},    // tarromin
            {205, 255, 20},    // harralander
            {207, 257, 25},    // ranarr
            {3049, 2998, 30},  // toadflax
            {209, 259, 40},    // irit
            {211, 261, 48},    // avantoe
            {213, 263, 54}};   // kwuarm

    /** w90 review B2: clean runs have their own hourly window (not the potion cap), so potions keep their 12 an hour. */
    static final int RUNS_HOUR = Math.max(1, Integer.getInteger("bots.herb.cleanOwn.runsPerHour", 12));
    static long hourStart; static int hourRuns;

    static volatile int cleanRuns, cleanHerbs, cleanSkipNone, cleanSkipCap, cleanDone, cleanGaveUp;

    /** Own hourly window: may another clean run start now. */
    static synchronized boolean capOk(long now, int perHour) {
        if (now - hourStart >= 3_600_000L) { hourStart = now; hourRuns = 0; }
        return hourRuns < perHour;
    }
    static synchronized void capUse() { hourRuns++; }

    /** The highest-level row whose level is met with at least min grimy herbs in the bank; -1 = none. */
    static int pick(int level, int[] bankGrimy, int min) {
        int best = -1;
        for (int i = 0; i < ROWS.length && i < bankGrimy.length; i++) {
            if (ROWS[i][2] > level || bankGrimy[i] < min) continue;
            if (best < 0 || ROWS[i][2] > ROWS[best][2]) best = i;
        }
        return best;
    }

    /** Herbs to take this run: what is there, at most max (never negative). */
    static int batch(int have, int max) { return Math.max(0, Math.min(have, max)); }

    /** Appended to the hourly [W37] line only when ON (so the line with the flag off is byte-identical). */
    static String tail() {
        return " cleanRuns=" + cleanRuns + " cleanHerbs=" + cleanHerbs + " cleanSkip=none:" + cleanSkipNone + ",cap:" + cleanSkipCap + " cleanDone=" + cleanDone + " cleanGaveUp=" + cleanGaveUp;
    }
}
