package content.custom;

/**
 * w93 (the design notes, Crafting C1): -Dbots.craft.leather, default OFF. Money-light (no new pay site).
 *
 * The leather ladder for Crafting 1-19: an adventurer bot below the gem floor (W37Craft.GEM_ROWS[0], Crafting 20) has no gem
 * row, so W37Craft.planGems gives up at its level gate. With this flag the bot instead sews soft leather (1741) from its own
 * bank, else bot stock (the existing quarter-purse rule, W37Craft.take), into the highest item its Crafting allows. The engine's
 * SoftCraftPulse does the work (the pulse the needle-on-leather interface starts: its level check, xp, thread decay). Needle and
 * thread (Artisans STAPLES) come from the bank, bot stock or a shop like the gem chisel and go back to the bank afterwards. The
 * products go on sale as bot stock like cut gems (banked while the market is in surplus of them). A gem row always wins: the
 * hook sits only where planGems already returns null for the level.
 *
 * Like W90Clean this class holds only the flag, the table, the pure rules and the counters (no engine class), so plain java
 * can test it (TestW93Leather). With the flag off W37Craft never calls it and the hourly [W37] line is unchanged.
 */
final class W93Leather {
    private W93Leather() { }

    static final boolean ON = Boolean.getBoolean("bots.craft.leather");
    static final int KIND = 3; // W37Craft.Run.kind: 0 gems, 1 potions, 2 amulets (W62), 3 leather
    static final int LEATHER = 1741, NEEDLE = 1733, THREAD = 1734, MAX = 13;

    /** {product, Crafting level}: the engine's LeatherCrafting.SoftLeather enum (server.jar, javap-checked), coif (38) left out. */
    static final int[][] ROWS = {
            {1059, 1},    // leather gloves
            {1061, 7},    // leather boots
            {1167, 9},    // leather cowl
            {1063, 11},   // leather vambraces
            {1129, 14},   // leather body (SoftLeather.ARMOUR)
            {1095, 18}};  // leather chaps
    /** SoftLeather enum constant names, by row. */
    static final String[] NAMES = {"GLOVES", "BOOTS", "COWL", "VAMBRACES", "ARMOUR", "CHAPS"};

    /** Own hourly window (the w90 B2 lesson: never spend the gem cap). */
    static final int RUNS_HOUR = Math.max(1, Integer.getInteger("bots.craft.leather.runsPerHour", 12));
    static long hourStart; static int hourRuns;

    static volatile int leatherRuns, leatherMade, leatherBought, leatherSold, leatherSkipNone, leatherSkipKit, leatherSkipCap, leatherGaveUp;
    static volatile long leatherSpent;

    static synchronized boolean capOk(long now, int perHour) {
        if (now - hourStart >= 3_600_000L) { hourStart = now; hourRuns = 0; }
        return hourRuns < perHour;
    }
    static synchronized void capUse() { hourRuns++; }

    /** The ladder applies only below the gem floor (a gem row wins from there on). */
    static boolean below(int level, int gemFloor) { return level < gemFloor; }

    /** The highest row whose level is met, when at least min leather is to hand; -1 = none. */
    static int pick(int level, int have, int min) { return pick(level, have, min, null, 0); }

    /** w122: the same, skipping product rows whose shelf stock is at or above cap (cap 0 = off, stock not read). */
    static int pick(int level, int have, int min, java.util.function.IntUnaryOperator stock, int cap) {
        if (have < min) return -1;
        int best = -1;
        for (int i = 0; i < ROWS.length; i++) {
            if (ROWS[i][1] > level) continue;
            if (cap > 0 && stock != null && W122LeatherFloor.shelfFull(stock.applyAsInt(ROWS[i][0]), cap)) { W122LeatherFloor.shelfSkips++; continue; }
            if (best < 0 || ROWS[i][1] > ROWS[best][1]) best = i;
        }
        return best;
    }

    /** Thread reels for n items: the engine uses one reel per 5 items; one spare for a part-used reel. */
    static int threadFor(int n) { return n <= 0 ? 0 : (n + 4) / 5 + 1; }

    /** Appended to the hourly [W37] line only when ON (so the line with the flag off is byte-identical). */
    static String tail() {
        return " leatherRuns=" + leatherRuns + " leatherMade=" + leatherMade + " leatherBought=" + leatherBought + " leatherSold=" + leatherSold
                + " leatherSkip=none:" + leatherSkipNone + ",kit:" + leatherSkipKit + ",cap:" + leatherSkipCap + " leatherGaveUp=" + leatherGaveUp + " leatherSpent=" + leatherSpent + W122LeatherFloor.tail(); // w122: "" unless a w122 knob or stockLog is set
    }
}
