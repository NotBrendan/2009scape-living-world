package content.custom;

/**
 * w43-thieve (the test notes, 2026-11-24): -Dbots.thieve.ladder, default OFF. Ordinary bots train Thieving at the
 * Ardougne market stalls the way a 2009 player did, by level. Needs -Dbots.thieve.stalls (the older switch that lets a bot
 * run a stall at all: seats, the combat gate, food); without it this flag does nothing but say so in its hourly line.
 * Pure rules and counters only (no engine class, no other class at class init) for TestW43Thieve. With the flag off nothing
 * here is called past a constant-false test: no line, no counter, no extra RNG draw.
 *
 * Why: bots.thieve.stalls works (11 stall jobs in the b61 pair) but was never shipped, it knows two stalls (baker, silk),
 * picks them by market bounty and not by level, and a bot never steps away from a guard.
 *
 *   1 rows     the fur, silver and gem stalls become bot jobs too (W5bSkills.stallProducts: the engine's own stall loot).
 *   2 turn     every EVERY-th job choice of a bot with Thieving 5+ that is not broke, in a crew or on an order is a
 *              stall turn (its own counter and a name offset, no RNG). The turn waits until a ladder job really starts.
 *   3 stall    on a stall turn the row of the best stall for its level gets the weight LIFT: baker 5, silk 20, fur 35,
 *              silver 50, gem 75. A stall whose seats are taken or whose row is blacklisted is stepped down. Only a bot
 *              within REACH tiles of the market (a walk that worked in b61), or one a teleport takes there (past the
 *              runner's teleport distance with TELE_COINS in hand), is lifted: no long walk across the mountain.
 *   4 volume   no lift while stall jobs are WANT_PCT % of the job starts since boot or more; the market's 3 seats
 *              (bots.thieve.stalls) and the shared market cap with the knights (bots.thieve.ardy) still hold, and each
 *              stall has its own seats (gem 1, silver 1, the others 2).
 *   5 trip     every bot stall job is a short trip sized to the stall's respawn (28 cakes, 28 silk, 20 furs, 12 silver
 *              ore, 4 gems), banked and sold through the ledger like every haul. Pickpocket jobs are untouched: no row,
 *              weight or trip of theirs changes, and a stall turn replaces whatever the bot would have picked.
 *   6 guards   a bot that is caught steps away from the guard and waits, as the players' AFK run does (it used to stand
 *              and fight, then flee by paid teleport); caught 8 times, or hit for 60 ticks, ends the trip. It also waits
 *              out a slow stall's respawn instead of leaving with nothing.
 *              Review fix: the seats of the fur, silver and gem stalls hold for every pick of those rows (a bounty
 *              pick, a crew, an errand), not only for a ladder turn.
 *   7 broke    the three new stalls are never a broke bot's job (its haul is sold to a shop for new coins).
 */
final class W43Thieve {
    private W43Thieve() { }

    static final String FLAG = "bots.thieve.ladder", NEEDS = "bots.thieve.stalls";
    static final boolean ON = Boolean.getBoolean(FLAG);
    /** The older switch this one builds on, read here so this class needs no other class. */
    static final boolean BASE = Boolean.getBoolean(NEEDS);
    static final boolean ACTIVE = ON && BASE;

    static int num(String k, int def, int lo, int hi) { return Math.max(lo, Math.min(hi, Integer.getInteger(k, def))); }
    static final int EVERY = num(FLAG + ".every", 5, 1, 1000);
    static final int WANT_PCT = num(FLAG + ".wantPct", 6, 1, 100);
    static final int REACH = num(FLAG + ".reach", 220, 1, 320);
    /** Coins a bot needs before a turn sends it by teleport (the runner teleports from 5,000). */
    static final long TELE_COINS = Math.max(5_000L, Long.getLong(FLAG + ".teleCoins", 6_000L));
    /** Runner pulses (3 ticks each) a bot waits at an empty stall before it gives up: longer than the gem stall's 300 ticks. */
    static final int WAIT = num(FLAG + ".wait", 140, 20, 400);
    /** The weight of the ladder row on a stall turn: above any bounty, so only chooseJob's gates can refuse it. */
    static final double LIFT = 50.0;

    // ------------------------------------------------------------------ the stall ladder
    /** AfkTasks.Task names, task keys, lowest first; the Thieving level, the engine's respawn in ticks, a trip, the seats. */
    static final String[] TIER_TASK = {"ST_BAKER", "ST_SILK", "ST_FUR", "ST_SILVER", "ST_GEM"};
    static final String[] TIER_KEY = {"stall_baker", "stall_silk", "stall_fur", "stall_silver", "stall_gem"};
    static final String[] TIER_NAME = {"baker", "silk", "fur", "silver", "gem"};
    static final int[] TIER_LEVEL = {5, 20, 35, 50, 75};
    static final int[] TIER_RESPAWN = {4, 13, 25, 50, 300};
    static final int[] TIER_TRIP = {28, 28, 20, 12, 4};
    static final int[] TIER_SEATS = {2, 2, 2, 1, 1};
    /** The engine's loot of the three stalls this flag opens (Stall enum, javap-checked: the same ids as AfkTasks.STALL_LOOT). */
    static final int[] FUR_LOOT = {6814, 958}, SILVER_LOOT = {442}, GEM_LOOT = {1623, 1605, 1603, 1601};

    static int tierOf(String key) {
        if (key != null) for (int i = 0; i < TIER_KEY.length; i++) if (TIER_KEY[i].equals(key)) return i;
        return -1;
    }
    /** A stall only this flag opens to bots (fur, silver, gem). */
    static boolean newRow(String key) { return tierOf(key) >= 2; }
    /** Products of a stall this flag opens; null for every other key and with the flag off. */
    static int[] products(boolean on, String key) {
        if (!on || key == null) return null;
        switch (tierOf(key)) { case 2: return FUR_LOOT.clone(); case 3: return SILVER_LOOT.clone(); case 4: return GEM_LOOT.clone(); default: return null; }
    }
    /** The highest tier this level steals from; -1 under Thieving 5 (pickpocketing, as now). */
    static int topTier(int level) {
        int t = -1;
        for (int i = 0; i < TIER_LEVEL.length; i++) if (level >= TIER_LEVEL[i]) t = i;
        return t;
    }
    /** The tier to steal from now: the highest one the level allows whose ok[] is set (row there, a free seat); -1 none. */
    static int pickTier(boolean on, int level, boolean[] ok) {
        if (!on || ok == null) return -1;
        for (int i = Math.min(topTier(level), ok.length - 1); i >= 0; i--) if (ok[i]) return i;
        return -1;
    }
    /** A seat is free at this stall. */
    static boolean seat(int tier, int botsThere) { return tier >= 0 && tier < TIER_SEATS.length && botsThere < TIER_SEATS[tier]; }
    /** One of the three new stalls (fur, silver, gem) with its own seats taken: no bot may pick it now, on a turn or not. Baker and silk keep the market's seats only. */
    static boolean stallFull(boolean on, String key, int botsThere) { int t = tierOf(key); return on && t >= 2 && !seat(t, botsThere); }
    /** The trip of a bot stall job with the flag on; the base figure for any other key or with the flag off. */
    static int trip(boolean on, String key, int base) { int t = tierOf(key); return on && t >= 0 ? TIER_TRIP[t] : base; }
    /** Ticks a full trip of this tier takes at the stall when nobody shares it. */
    static int tripTicks(int tier) { return TIER_TRIP[tier] * TIER_RESPAWN[tier]; }

    // ------------------------------------------------------------------ turns, reach and volume
    /** A bot's own offset in 0..every-1, so the fleet does not turn to the stalls on the same choice. */
    static int offset(String name, int every) { return every <= 1 || name == null ? 0 : Math.floorMod(name.toLowerCase(java.util.Locale.ROOT).hashCode() * 31 + 43, every); }
    /** Is choice number n (1-based) a stall turn. */
    static boolean turnDue(int n, int every, int offset) { return n > 0 && (every <= 1 || (n + offset) % every == 0); }
    /** Stall jobs are under their share of the job starts since boot (0 starts: not under, so no rush at boot). */
    static boolean under(int stallPicks, int picks, int wantPct) { return stallPicks * 100L < (long) picks * wantPct; }
    /** May a turn send a bot this far: a walk inside the reach, or a teleport trip (past the runner's teleport distance) it can pay. */
    static boolean inReach(double dist, long coins, int reach, int teleportMin, long teleCoins) { return dist <= reach || dist > teleportMin && coins >= teleCoins; }
    static double weight(boolean on, double weight, boolean ladderRow) { return on && ladderRow && weight < LIFT ? LIFT : weight; }
    /** A broke bot never takes one of the new stalls (its haul would be sold to a shop for new coins). */
    static boolean brokeRefused(boolean on, boolean broke, String key) { return on && broke && newRow(key); }
    /** Runner pulses to wait at an empty stall. */
    static int wait(boolean on, int base) { return on ? Math.max(base, WAIT) : base; }

    // ------------------------------------------------------------------ counters and the hourly line
    static volatile int picks, stallPicks, turns, capped, noSeat, far, lowCombat, starts, brokeSkips, caught, seatSkips;
    static final int[] BY_TIER = new int[TIER_TASK.length];

    /** One started job (Brain.start). */
    static synchronized void picked(boolean stallJob) { picks++; if (stallJob) stallPicks++; }
    /** One ladder job started. */
    static synchronized void started(String key) { starts++; int t = tierOf(key); if (t >= 0) BY_TIER[t]++; }

    static String line() {
        StringBuilder b = new StringBuilder("[W43] on=[thieveLadder" + (BASE ? "" : " IDLE: needs -D" + NEEDS + "=true") + "] starts=" + starts + " turns=" + turns + " capped=" + capped + " noSeat=" + noSeat + " far=" + far
                + " lowCombat=" + lowCombat + " picks=" + picks + " stallPicks=" + stallPicks + " byTier=");
        for (int i = 0; i < TIER_NAME.length; i++) b.append(i == 0 ? "" : ",").append(TIER_NAME[i]).append(':').append(BY_TIER[i]);
        return b.append(" caught=").append(caught).append(" brokeSkips=").append(brokeSkips).append(" seatSkips=").append(seatSkips).toString();
    }
}
