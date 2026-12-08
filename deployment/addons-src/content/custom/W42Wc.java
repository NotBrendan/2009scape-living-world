package content.custom;

/**
 * w42-wc (the test notes, 2026-11-24): -Dbots.wc.ladder, default OFF. Ordinary bots woodcut the way a 2009 player
 * levels the skill. Pure rules and counters only (no engine class at class init) for TestW42Wc. With the flag off nothing
 * here is called past a constant-false test: no line, no counter, no extra RNG draw.
 *
 * Why: log jobs are 1-3% of job starts. A log in glut weighs 0 and is skipped; the 0.6 floor of bots.jobShare (live) and
 * bots.wc.share2 lifted 1,422 choices in the q60 pair and won 10 of them (the median winning bounty is 0.57 before the
 * distance and trade factors, and 37% of starts are a broke bot's coin pick, where the weight is not read at all); and the
 * floor is the same for every tree, so a Woodcutting 60 bot is as likely to cut normal trees as yews.
 *
 *   1 turn     every EVERY-th job choice of a bot that is not broke, not in a crew and not on an order is a wood turn (its
 *              own counter and a name offset, no RNG). The turn waits until a ladder job really starts.
 *   2 tree     on a wood turn the row of the best tree for its level gets the weight LIFT, so it wins unless one of
 *              chooseJob's own gates (reach, level, blacklist, fare, seats, route) refuses it: normal 1, oak 15, willow 30,
 *              maple 45, yew 60. A tier with no spot within REACH tiles, no free seat or a blacklisted row is stepped
 *              down (a level 50 bot at Draynor cuts willows, like a free player did). Magic trees and teak are not on the
 *              ladder (no teak task exists).
 *   3 volume   no lift while log jobs are WANT_PCT % of the job starts since boot or more; the base 4 seats per tree
 *              kind still hold. A lifted trip is one pack (TRIP logs), banked and sold through the ledger as before.
 *   4 axe      before any tree job a bot that owns an axe buys the best axe its level uses and its purse affords above
 *              the one it owns (bronze 1, iron 1, steel 6, mithril 21, adamant 31, rune 41): one unit of bot stock at
 *              the Exchange when it stands there (Ledger.consume pays the seller), else from a shop at the higher of
 *              the 2009 shop price and the guide price (coins leave the game). Never under RESERVE coins left. The old
 *              axe goes to its bank; nothing is created or deleted.
 */
final class W42Wc {
    private W42Wc() { }

    static final String FLAG = "bots.wc.ladder";
    static final boolean ON = Boolean.getBoolean(FLAG);

    static final int EVERY = Math.max(1, Integer.getInteger("bots.wc.ladder.every", 5));
    static final int WANT_PCT = Math.max(1, Math.min(100, Integer.getInteger("bots.wc.ladder.wantPct", 10)));
    static final int REACH = Math.max(1, Integer.getInteger("bots.wc.ladder.reach", 150));
    static final int TRIP = Math.max(1, Integer.getInteger("bots.wc.ladder.trip", 28));
    static final long RESERVE = Math.max(0, Long.getLong("bots.wc.ladder.reserve", 400L));
    /** The weight of the ladder row on a wood turn: above any bounty, so only chooseJob's gates can refuse it. */
    static final double LIFT = 50.0;

    // ------------------------------------------------------------------ the tree ladder
    /** AfkTasks.Task names, lowest first, and the Woodcutting level of each. */
    static final String[] TIER_TASK = {"TREE", "OAK", "WILLOW", "MAPLE", "YEW"};
    static final int[] TIER_LEVEL = {1, 15, 30, 45, 60};

    /** The highest tier this level cuts (0 = normal trees). */
    static int topTier(int level) {
        int t = 0;
        for (int i = 0; i < TIER_LEVEL.length; i++) if (level >= TIER_LEVEL[i]) t = i;
        return t;
    }
    /** The tier to cut now: the highest one the level allows whose ok[] is set (a spot in reach, a free seat); -1 none. */
    static int pickTier(boolean on, int level, boolean[] ok) {
        if (!on || ok == null) return -1;
        for (int i = Math.min(topTier(level), ok.length - 1); i >= 0; i--) if (ok[i]) return i;
        return -1;
    }

    // ------------------------------------------------------------------ turns and volume
    /** A bot's own offset in 0..every-1, so the fleet does not turn to wood on the same choice. */
    static int offset(String name, int every) { return every <= 1 || name == null ? 0 : Math.floorMod(name.toLowerCase(java.util.Locale.ROOT).hashCode(), every); }
    /** Is choice number n (1-based) a wood turn. */
    static boolean turnDue(int n, int every, int offset) { return n > 0 && (every <= 1 || (n + offset) % every == 0); }
    /** Log jobs are under their share of the job starts since boot (0 starts: not under, so no rush at boot). */
    static boolean under(int treePicks, int picks, int wantPct) { return treePicks * 100L < (long) picks * wantPct; }
    static double weight(boolean on, double weight, boolean ladderRow) { return on && ladderRow && weight < LIFT ? LIFT : weight; }
    /** The logs a lifted trip wants: at least one pack (the base trip is 14 when the market has enough). */
    static int trip(boolean on, boolean lifted, int want, int trip) { return on && lifted ? Math.max(want, trip) : want; }

    // ------------------------------------------------------------------ axes
    /** bronze, iron, steel, mithril, adamant, rune: item, Woodcutting level, 2009 shop price. */
    static final int[] AXE = {1351, 1349, 1353, 1355, 1357, 1359};
    static final int[] AXE_LEVEL = {1, 1, 6, 21, 31, 41};
    static final int[] AXE_SHOP = {16, 56, 200, 520, 1280, 12800};
    static final int BLACK_AXE = 1361, DRAGON_AXE = 6739;

    /** The tier of an axe item: 0..5, a black axe counts as steel, a dragon axe above rune; -1 not an axe. */
    static int axeTier(int id) {
        for (int i = 0; i < AXE.length; i++) if (AXE[i] == id) return i;
        return id == BLACK_AXE ? 2 : id == DRAGON_AXE ? AXE.length : -1;
    }
    /** The best tier this level may use. */
    static int bestUsable(int level) {
        int t = 0;
        for (int i = 0; i < AXE_LEVEL.length; i++) if (level >= AXE_LEVEL[i]) t = i;
        return t;
    }
    /** What a shop asks: never under the guide price, so a bought axe cannot be sold on at a gain. */
    static long price(int tier, int guide) { return Math.max(AXE_SHOP[tier], Math.max(1, guide)); }
    /** The purse keeps the reserve after paying this price. */
    static boolean keeps(long coins, long price, long reserve) { return coins - Math.max(1, price) >= reserve; }
    /** The tier to buy: the best one above the owned tier that the level uses and the purse pays with the reserve left; -1 none. */
    static int axeToBuy(boolean on, int ownedTier, int level, long coins, int[] guide, long reserve) {
        if (!on || ownedTier < 0 || guide == null) return -1;
        for (int t = Math.min(bestUsable(level), AXE.length - 1); t > ownedTier; t--) if (coins - price(t, t < guide.length ? guide[t] : 0) >= reserve) return t;
        return -1;
    }

    // ------------------------------------------------------------------ counters and the hourly line
    static volatile int picks, treePicks, turns, capped, noSpot, starts, axes, axePoor, axeSwaps;
    static volatile long axeSpent;
    static final int[] BY_TIER = new int[TIER_TASK.length];

    /** One started job (Brain.start). */
    static synchronized void picked(boolean treeJob) { picks++; if (treeJob) treePicks++; }
    /** One ladder job started. */
    static synchronized void started(String taskName) { starts++; for (int i = 0; i < TIER_TASK.length; i++) if (TIER_TASK[i].equalsIgnoreCase(taskName)) BY_TIER[i]++; }
    static synchronized void bought(long paid) { axes++; axeSpent += Math.max(0, paid); }

    static String line() {
        StringBuilder b = new StringBuilder("[W42] on=[wcLadder] starts=" + starts + " turns=" + turns + " capped=" + capped + " noSpot=" + noSpot + " picks=" + picks + " treePicks=" + treePicks + " byTier=");
        for (int i = 0; i < TIER_TASK.length; i++) b.append(i == 0 ? "" : ",").append(TIER_TASK[i].toLowerCase(java.util.Locale.ROOT)).append(':').append(BY_TIER[i]);
        return b.append(" axes=").append(axes).append(" axeSpent=").append(axeSpent).append(" axePoor=").append(axePoor).append(" axeSwaps=").append(axeSwaps).toString();
    }
}
