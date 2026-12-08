package content.custom;

/**
 * w61-trees-fire (the test notes, 2026-11-27): finish bots.farming.trees2fire so a nest seed becomes a tree run on live
 * (trees.save OFF). Default off: -Dbots.farming.trees2fire.fix1=true, and it does nothing without -Dbots.farming.trees2fire and the
 * tree runs (-Dbots.farming.trees.run). Pure rules, counters and the hour line only (W61Hooks holds the engine glue); static init
 * reads system properties and, only with the flag on, starts the hour timer.
 *
 * The chain of a nest seed, link by link (Brain.planTreeRun), and the fix at each wall:
 *   nest     a woodcutter's nest seed went to the finder only. With the save off only an oak fits a shift (oak 200 min + 30 margin;
 *            willow 310 min is above the longest shift of 5 h, apple 990 min), and the finder may be under Farming 15 (oak row).
 *            Fix: with the save off the nest holds an acorn (wantSeed), and goes to the finder when it can plant it, else to the
 *            online bot that can (pickTaker: near a tree site first, then the highest Farming). Never bot stock, never coins.
 *   site     PLANT_R 120 from the bank: Edgeville (138 to Varrock castle) and the like never plant. Fix: a bot that owns a tree seed
 *            or sapling looks PLANT_R2 (180) far.
 *   seat     Farming.seat (bots.farming.max 8) is held by allotment crops for hours: the top live skip (fleetCap). Fix: a bot that
 *            owns a tree seed or sapling may take one of EXTRA_SEATS seats above the cap for the run itself (freed as any seat).
 *   fit      the in-shift check (W36Silent.checkDue: grown + margin) must fall before the shift ends: an oak needs 230 min left of a
 *            2-5 h shift. Fix: the pick takes the best row that is sourced AND fits, and a plant may stretch the shift by at most
 *            STRETCH_MIN so the check is kept (the shift goes back if no sapling is had after all).
 * Each link is logged once per bot per hour for bots that own a tree seed or sapling: "[W61] trees <bot> <link> ok|blocked <reason>".
 */
final class W61Trees {
    private W61Trees() { }

    static boolean flag(String k) { return Boolean.getBoolean(k); }

    static final boolean FIX = flag("bots.farming.trees2fire") && flag("bots.farming.trees2fire.fix1");
    static final int PLANT_R2 = Math.max(1, Integer.getInteger("bots.farming.trees2fire.fix1.radius", 180));
    static final int EXTRA_SEATS = Math.max(0, Integer.getInteger("bots.farming.trees2fire.fix1.seats", 2));
    static final int STRETCH_MIN = Math.max(0, Integer.getInteger("bots.farming.trees2fire.fix1.stretchMin", 120));
    /** A stretched shift ends this long after the check is due, so a trip end can still reach it. */
    static final long CHECK_SLACK_MS = 30 * 60_000L;
    static final int ACORN = 5312;

    static final String[] LINKS = {"level", "site", "slots", "seat", "tools", "sourced", "fit", "run"};
    static final int L_LEVEL = 0, L_SITE = 1, L_SLOTS = 2, L_SEAT = 3, L_TOOLS = 4, L_SOURCED = 5, L_FIT = 6, L_RUN = 7;
    static final long[] BLOCKED = new long[LINKS.length];
    static volatile long traced, runs, nestsSeen, routed, swapped, kept, noTaker, extraSeats, stretches, fitMiss;
    private static int nestsAt;

    static {
        if (FIX) { // the hour line only with the flag on (own daemon timer, as W50Look)
            long ms = Long.getLong("w61.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w61-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    // ------------------------------------------------------------------ nest
    /** The seed a nest holds: with the save off only the oak's check fits a shift, so an acorn; else the nest's own seed. */
    static int wantSeed(boolean saveOn, int seed) { return seed <= 0 ? 0 : saveOn ? seed : ACORN; }
    /** The Farming level a seed's row needs (W8Polish tables), 0 unknown. */
    static int needLevel(int seed) {
        for (int[] r : W8Polish.TREE_ROWS) if (r[1] == seed) return r[0];
        for (int[] r : W8Polish.FRUIT_ROWS) if (r[1] == seed) return r[0];
        return 0;
    }
    /** Who keeps the nest seed: index 0 is the finder, kept when it can plant it (level) and owns under cap; else the bot that can,
     *  near a tree site first, then the highest Farming, then the first. -1 none. No random draw. */
    static int pickTaker(int[] levels, int[] owned, boolean[] near, int need, int cap) {
        if (need <= 0 || levels.length == 0) return -1;
        if (levels[0] >= need && owned[0] < cap) return 0;
        int best = -1;
        for (int i = 1; i < levels.length; i++) {
            if (levels[i] < need || owned[i] >= cap) continue;
            if (best < 0 || near[i] && !near[best] || near[i] == near[best] && levels[i] > levels[best]) best = i;
        }
        return best;
    }
    /** A new nest since the last call (W36Silent.nests), once per nest. */
    static synchronized boolean nestNew(int nests) { if (nests > nestsAt) { nestsAt = nests; return true; } return false; }

    // ------------------------------------------------------------------ seat and fit
    /** One of the extra seats for a bot that owns a tree seed or sapling, while the seats taken are under max + extra. */
    static boolean extraSeat(int active, int max, int extra, boolean ownsSeed) { return ownsSeed && active < max + extra; }
    /** The shift end a plant needs: unchanged when the check is due before it, due + slack when that is at most stretchMs later, -1 never. */
    static long stretchTo(long now, long due, long shiftEnd, long stretchMs) {
        if (due <= now) return -1;
        if (due < shiftEnd) return shiftEnd;
        long to = due + CHECK_SLACK_MS;
        return to - shiftEnd <= stretchMs ? to : -1;
    }

    /** Review fix: the stretch left in this shift: every stretch together ends at most stretchMs after the shift's own end (origEnd),
     *  so plants staggered between checks cannot chain stretches without end. */
    static long allowMs(long origEnd, long shiftEnd, long stretchMs) { return Math.max(0L, origEnd + stretchMs - shiftEnd); }

    // ------------------------------------------------------------------ the link lines
    /** The link a W9Trees skip reason stops at; a noSapling with a sourced row that did not fit is the fit link. -1 unknown. */
    static int linkOf(int reason, boolean fitMissed) {
        switch (reason) {
            case W9Trees.R_LEVEL: return L_LEVEL;
            case W9Trees.R_FAR: case W9Trees.R_NO_SITE: return L_SITE;
            case W9Trees.R_SLOTS: return L_SLOTS;
            case W9Trees.R_CAP: return L_SEAT;
            case W9Trees.R_SPADE: return L_TOOLS;
            case W9Trees.R_SAPLING: return fitMissed ? L_FIT : L_SOURCED;
            case W9Trees.R_FIT: return L_FIT;
            default: return -1;
        }
    }
    /** The lines of one tree attempt: every link before the stop ok, the stop blocked (with the reason); stop -1 = a run started. */
    static java.util.List<String> lines(String bot, int stop, String reason) {
        java.util.List<String> out = new java.util.ArrayList<>();
        int last = stop < 0 ? L_RUN : stop;
        for (int i = 0; i <= last; i++) out.add("[W61] trees " + bot + " " + LINKS[i] + (i == stop ? " blocked " + reason : " ok"));
        return out;
    }
    private static final java.util.Map<String, Long> SEEN = new java.util.HashMap<>();
    /** A line key at most once an hour. */
    static synchronized boolean once(String key, long now) {
        Long at = SEEN.get(key);
        if (at != null && now - at < 3_600_000L) return false;
        if (SEEN.size() > 20_000) SEEN.clear();
        SEEN.put(key, now);
        return true;
    }
    /** Count one traced attempt and print its link lines (each at most once per bot per hour). */
    static synchronized void report(String bot, int stop, String reason, long now) {
        traced++;
        if (stop < 0) runs++; else BLOCKED[stop]++;
        for (String l : lines(bot, stop, reason)) if (once(l, now)) System.out.println(l);
    }

    static String hourLine() {
        StringBuilder b = new StringBuilder("[W61] hour: traced=").append(traced).append(" runs=").append(runs).append(" nests=").append(nestsSeen)
                .append(" routed=").append(routed).append(" swapped=").append(swapped).append(" kept=").append(kept).append(" noTaker=").append(noTaker)
                .append(" extraSeats=").append(extraSeats).append(" stretches=").append(stretches).append(" fitMiss=").append(fitMiss).append(" blocked=[");
        for (int i = 0; i < L_RUN; i++) b.append(i == 0 ? "" : ",").append(LINKS[i]).append(':').append(BLOCKED[i]);
        return b.append("] flags=").append(FIX ? "trees2fire.fix1" : "").toString();
    }
}
