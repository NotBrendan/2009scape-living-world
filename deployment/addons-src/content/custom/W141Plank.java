package content.custom;

/**
 * w141 (-Dbots.con.plankSupply, default off; the test notes): the con.ladder plank supply. W46Hooks.geTrip
 * refused the walk to the Exchange for any bot more than W46Con.TRIP_REACH (300) tiles away, so a building turn that came up
 * while the bot trained anywhere past Varrock-Falador-Lumbridge counted W46Con.noSupply and stayed pending: in ab134c (46 bots)
 * only 8 bots ever walked for planks, 9 trips against 64 noSupply. W7cHooks.geTrip (the plain plank run) has no such reach.
 *
 * Live (journal 12-05, the test notes) the wall is the purse: a run keeps W46Con.RESERVE (5,000) plus a
 * missing house and parlour (2,000) and must still fit 10 sawn planks (about 1,150 gp), so no bot under about 8,150 gp ever
 * started one (all 4 live runs: 8,111-9,693 gp left; noSupply 1,300 against 5 runs), while logs (581-963) and nails
 * (263-420) sat on the Exchange. The sawmill is the plank maker; bots could not afford to use it.
 *
 * Flag on: (1) W46Con.RESERVE defaults to RESERVE (2,500) instead of 5,000 (an explicit -Dbots.con.ladder.reserve still
 * wins), so the floor drops to about 5,650 gp; every other W46 cap (RUN_CAP, PURSE_PCT, HOUR_CAP, HOUR_RUNS) is unchanged
 * and the coins still go to the sawmill (destroyed) and the Exchange sellers. (2) the reach is REACH (default 1500, whole
 * mainland) and the walk's deadline grows with the distance (deadline), so a long walk is not cut off by the 8 minutes a
 * short one gets. Each noSupply also gets its reason counted (line()). No RNG,
 * no coins: the purchase is still W46Hooks.run at the Exchange, under every W46Con cap. Flag off: only ON is read (every
 * other use in W46* sits behind it) and W46 behaves exactly as before, its tally line unchanged.
 */
final class W141Plank {
    private W141Plank() { }

    static final String FLAG = "bots.con.plankSupply";
    static final boolean ON = Boolean.getBoolean(FLAG);
    static final int REACH = Math.max(1, Integer.getInteger(FLAG + ".reach", 1_500));
    /** W46Con.RESERVE's default with the flag on (gp kept back from a ladder run). */
    static final long RESERVE = Math.max(0, Long.getLong(FLAG + ".reserve", 2_500L));
    /** Walking pace allowed for, ms a tile (a walk runs about 600 ms a tile; double that for paths that bend). */
    static final int MS_PER_TILE = Math.max(1, Integer.getInteger(FLAG + ".msPerTile", 1_200));
    static final long MAX_MS = 20 * 60_000L, FAST_MAX_MS = 6 * 60_000L;

    /** The reach geTrip allows: REACH with the flag on, else W46Con's own. */
    static int reach(boolean on, int base) { return on ? Math.max(base, REACH) : base; }

    /** The walk's deadline from now (ms): at least the old one (base), plus the pace for the distance, at most MAX (FAST: its own). */
    static long deadline(double distance, boolean fast, long base) {
        long want = 60_000L + (long) Math.ceil(Math.max(0, distance)) * (fast ? MS_PER_TILE / 4 : MS_PER_TILE);
        return Math.max(base, Math.min(fast ? FAST_MAX_MS : MAX_MS, want));
    }

    // ------------------------------------------------------------------ why a turn found no planks (flag on only)
    static volatile int far, upstairs, dungeon, none, poor, atGE, longWalks;

    /** run() found no plan and no walk: trip = the Exchange would have had some; here = already at the Exchange. */
    static synchronized void miss(boolean trip, boolean here, long budget) {
        if (trip) return; // geTrip counted its own refusal
        if (here) atGE++;
        else if (budget < 1_000) poor++;
        else none++;
    }

    static String line() {
        return " w141=[plankSupply reach=" + REACH + " reserve=" + W46Con.RESERVE + " far=" + far + " upstairs=" + upstairs + " dungeon=" + dungeon + " none=" + none
                + " poor=" + poor + " atGE=" + atGE + " longWalks=" + longWalks + "]";
    }
}
