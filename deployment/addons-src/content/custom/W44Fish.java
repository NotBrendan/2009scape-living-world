package content.custom;

/**
 * w44-fish (the test notes, 2026-11-24): -Dbots.fish.ladder, default OFF. Ordinary bots fish the way a 2009 player
 * levels the skill. Pure rules and counters only (no engine class at class init) for TestW44Fish. With the flag off nothing
 * here is called past a constant-false test: no line, no counter, no extra RNG draw.
 *
 * Why: lobster and harpoon jobs are 0-4 of ~480 job starts in a pair and sharks never start. Raw lobster, swordfish and
 * shark are kept in glut by the simulated fishers (BotLife), so their rows weigh 0 and are skipped; the only cage and
 * harpoon spots are at Catherby, 318+ tiles from every farm home (a trip under 5,000 gp is refused past 320 planned
 * tiles); three bots in four start at Fishing 10-35, where bait at Draynor is the open row next to their bank.
 *
 *   1 turn     every EVERY-th job choice of a bot that is not broke, not in a crew and not on an order is a fishing turn
 *              (its own counter and a name offset, no RNG). The turn waits until a ladder job really starts.
 *   2 rung     on a turn the row of the best rung for its level gets the weight LIFT, so it wins unless one of chooseJob's
 *              own gates refuses it: net 1, bait 5, fly 20, harpoon 35 (tuna), cage 40, harpoon 50 (swordfish; from 50
 *              lobster and harpoon turns alternate), shark 76 (only when -Dbots.fish.shark made its row). A rung whose
 *              nearest spot is out of reach, has no free seat, is blacklisted or is not affordable is stepped down.
 *   3 reach    the spot start() would take is in reach when it is within REACH tiles on this side of the sea; or across
 *              the sea with the boat's boarding point within the boat radius (Port Sarim to Musa Point: 30 gp out,
 *              the way back budgeted at the teleport price); or, from the harpoon rung up, anywhere for a bot with FAR_COINS or more (it pays the teleport as
 *              any far trip does). With the flag on the Musa Point dock is a cage and harpoon spot (AfkTasks.SPOTS).
 *   4 volume   no lift while fishing jobs are WANT_PCT % of the job starts since boot or more; the base 4 seats per row
 *              (2 for sharks) still hold. A lifted trip is one pack (TRIP fish), banked and sold through the ledger.
 *   5 tool     a fishing job without its tool buys it in full: one unit of bot stock at the Exchange when it stands
 *              there (Ledger.consume pays the seller), else from a shop at the higher of the 2009 shop price and the
 *              guide price (coins leave the game). Bait and feathers keep the old paid path. A rung is only taken when
 *              the purse pays tool, missing bait and boat fares and keeps RESERVE coins.
 */
final class W44Fish {
    private W44Fish() { }

    static final String FLAG = "bots.fish.ladder";
    static final boolean ON = Boolean.getBoolean(FLAG);

    static final int EVERY = Math.max(1, Integer.getInteger("bots.fish.ladder.every", 5));
    static final int WANT_PCT = Math.max(1, Math.min(100, Integer.getInteger("bots.fish.ladder.wantPct", 15)));
    static final int REACH = Math.max(1, Integer.getInteger("bots.fish.ladder.reach", 150));
    static final int TRIP = Math.max(1, Integer.getInteger("bots.fish.ladder.trip", 28));
    static final long RESERVE = Math.max(0, Long.getLong("bots.fish.ladder.reserve", 200L));
    static final long FAR_COINS = Math.max(0, Long.getLong("bots.fish.ladder.farCoins", 5_000L));
    /** A trip's bait or feathers (start() tops the pack up to tripMax 56 + 24). */
    static final int BAIT_NEED = 80;
    /** The weight of the ladder row on a fishing turn: above any bounty, so only chooseJob's gates can refuse it. */
    static final double LIFT = 50.0;
    /** The Musa Point dock on Karamja (three Cage/Harpoon spots, npc 333, 1-2 tiles off): a spot only with the flag on. */
    static final int KARA_X = 2924, KARA_Y = 3179;
    static final String KARA_NAME = "the Musa Point fishing dock";

    // ------------------------------------------------------------------ the ladder
    /** AfkTasks.Task names, lowest first; what the line calls each; the Fishing level; tool; 2009 shop price; bait item (0 none). */
    static final String[] RUNG_TASK = {"NET", "BAIT", "LURE", "HARPOON", "CAGE", "HARPOON", "HARPOON"};
    static final String[] RUNG_NAME = {"shrimp", "bait", "fly", "tuna", "lobster", "swordfish", "shark"};
    static final int[] RUNG_LEVEL = {1, 5, 20, 35, 40, 50, 76};
    static final int[] TOOL = {303, 307, 309, 311, 301, 311, 311};
    static final int[] TOOL_SHOP = {5, 5, 5, 5, 20, 5, 5};
    static final int[] BAIT = {0, 313, 314, 0, 0, 0, 0};
    static final int RUNG_FAR = 3, RUNG_CAGE = 4, RUNG_SWORD = 5, RUNG_SHARK = 6;

    /** The highest rung this level fishes (0 = small net). */
    static int topRung(int level) {
        int t = 0;
        for (int i = 0; i < RUNG_LEVEL.length; i++) if (level >= RUNG_LEVEL[i]) t = i;
        return t;
    }
    /** The rung to fish now: the highest one the level allows whose ok[] is set; a swordfish turn is a lobster turn every other time; -1 none. */
    static int pickRung(boolean on, int level, boolean[] ok, boolean alt) {
        if (!on || ok == null) return -1;
        for (int i = Math.min(topRung(level), ok.length - 1); i >= 0; i--) if (ok[i]) return i == RUNG_SWORD && alt && ok[RUNG_CAGE] ? RUNG_CAGE : i;
        return -1;
    }

    // ------------------------------------------------------------------ reach and purse
    static final int NO = 0, WALK = 1, BOAT = 2, FAR = 3;
    /** How the spot is reached (see 3 above): NO, WALK, BOAT or FAR. */
    static int reach(double dist, int reach, boolean acrossSea, double boardDist, int boatNear, long coins, long farCoins, int rung) {
        if (!acrossSea && dist <= reach) return WALK;
        if (acrossSea && boardDist <= boatNear) return BOAT;
        return rung >= RUNG_FAR && coins >= farCoins ? FAR : NO;
    }
    /** What a shop asks for a rung's tool: never under the guide price, so a bought tool cannot be sold on at a gain. */
    static long toolPrice(int rung, int guide) { return Math.max(TOOL_SHOP[rung], Math.max(1, guide)); }
    /** The shop price by item (the lobster pot is 20, every other fishing tool 5). */
    static long toolPriceOf(int item, int guide) { for (int i = 0; i < TOOL.length; i++) if (TOOL[i] == item) return toolPrice(i, guide); return Math.max(1, guide); }
    /** Review 2: the fares of a trip across the sea by boat: the boat out, and the way back at the teleport price when that is dearer (a full pack cannot pocket
     *  the boat fare, so goTo pays the sea-crossing teleport: a law and three airs, 100 gp at least). Not by boat: 0. */
    static long seaFares(boolean boat, int boatFare, long teleFare) { return boat ? Math.max(0, boatFare) + Math.max(Math.max(0, boatFare), teleFare) : 0; }
    /** Coins a rung's trip needs up front: the tool when not owned, the missing bait at the guide price, both legs across the sea (seaFares). */
    static long cost(int rung, boolean hasTool, int toolGuide, int baitHeld, int baitGuide, long seaFares) {
        long c = hasTool ? 0 : toolPrice(rung, toolGuide);
        if (BAIT[rung] != 0) c += (long) Math.max(0, BAIT_NEED - Math.max(0, baitHeld)) * Math.max(1, baitGuide);
        return c + Math.max(0, seaFares);
    }
    static boolean affords(long coins, long cost, long reserve) { return coins - Math.max(0, cost) >= reserve; }

    // ------------------------------------------------------------------ turns and volume
    /** A bot's own offset in 0..every-1, so the fleet does not turn to fishing on the same choice (not the w42 offset: another salt). */
    static int offset(String name, int every) { return every <= 1 || name == null ? 0 : Math.floorMod(name.toLowerCase(java.util.Locale.ROOT).hashCode() * 31 + 44, every); }
    /** Is choice number n (1-based) a fishing turn. */
    static boolean turnDue(int n, int every, int offset) { return n > 0 && (every <= 1 || (n + offset) % every == 0); }
    /** Fishing jobs are under their share of the job starts since boot (0 starts: not under, so no rush at boot). */
    static boolean under(int fishPicks, int picks, int wantPct) { return fishPicks * 100L < (long) picks * wantPct; }
    static double weight(boolean on, double weight, boolean ladderRow) { return on && ladderRow && weight < LIFT ? LIFT : weight; }
    /** The fish a lifted trip wants: at least one pack. */
    static int trip(boolean on, boolean lifted, int want, int trip) { return on && lifted ? Math.max(want, trip) : want; }

    // ------------------------------------------------------------------ counters and the hourly line
    static volatile int picks, fishPicks, turns, capped, noSpot, starts, kara, far, tools, toolPoor;
    static volatile long toolSpent;
    static final int[] BY_RUNG = new int[RUNG_TASK.length];

    /** One started job (Brain.start). */
    static synchronized void picked(boolean fishJob) { picks++; if (fishJob) fishPicks++; }
    /** One ladder job started. */
    static synchronized void started(int rung, boolean onKaramja, boolean farTrip) { starts++; if (rung >= 0 && rung < BY_RUNG.length) BY_RUNG[rung]++; if (onKaramja) kara++; if (farTrip) far++; }
    static synchronized void bought(long paid) { tools++; toolSpent += Math.max(0, paid); }

    static String line() {
        StringBuilder b = new StringBuilder("[W44] on=[fishLadder] starts=" + starts + " turns=" + turns + " capped=" + capped + " noSpot=" + noSpot + " picks=" + picks + " fishPicks=" + fishPicks + " byRung=");
        for (int i = 0; i < RUNG_NAME.length; i++) b.append(i == 0 ? "" : ",").append(RUNG_NAME[i]).append(':').append(BY_RUNG[i]);
        return b.append(" kara=").append(kara).append(" far=").append(far).append(" tools=").append(tools).append(" toolSpent=").append(toolSpent).append(" toolPoor=").append(toolPoor).toString();
    }
}
