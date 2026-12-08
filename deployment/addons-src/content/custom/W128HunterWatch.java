package content.custom;

import core.game.node.entity.player.Player;

/**
 * w128 (BUILD LANE 3, 2026-12-05; live audit 12-05 row 3, the test notes): -Dbots.hunter.watchFix, default OFF.
 *
 * Cause (Watchdog.tick L216-232 on 8cfebff7): a bot that stays within 8 tiles and gains no xp is "still". A crimson swift hunter
 * waiting on its snare does exactly that between catches. A dry 20-min trip meets STUCK_MS as Hunter.RUN_MS ends, the bank walk
 * makes trying() true, rescue() teleports it and the TRAPS merge (L446) learns the 8x8 cell (2600-2607, 2912-2919: the whole swift spot).
 * After two such rescues the cell is a learned trap: the limit drops to 5 min and every dry 5 minutes prints an idle give-up
 * (idle() does not end the Hunter run; it carries on to its own 20-min end, so the line is a false alarm that repeats).
 *
 * Fix: while a bot's Hunter run is in HUNT or COLLECT, has at least one trap laid and stands in the spot box (anchor radius
 * RADIUS + 3), its Watchdog anchor is kept fresh: no idle give-up, no rescue, so no new TRAPS count from hunters. Capped at
 * Hunter.RUN_MS + 10 min after the hunt began, so a run stuck in COLLECT falls back to the normal Watchdog.
 * fix1 (ab128 FAIL read 12-06): a run with no trap out and no trap item left (the 1 snare lost) stood idle to the 20-min end
 * (3 give-ups 5 min apart); with the flag on Hunter.hunt sends it to COLLECT (bank, end), counted as noKit.
 * One line per clock hour, flag on only: "[HunterWatch] hour: kept=N bots=B outside=M noKit=K". Flag off: never called.
 */
final class W128HunterWatch {
    private W128HunterWatch() { }

    static final boolean ON = Boolean.getBoolean("bots.hunter.watchFix");
    static final long CAP_MS = Hunter.RUN_MS + 10 * 60_000L;
    static final int BOX = Hunter.RADIUS + 3;

    static long kept, outside, noKit, hour = -1;
    static final java.util.Set<String> BOTS = new java.util.HashSet<>();

    /** Pure: a hunter waiting on its traps (HUNT or COLLECT, traps out, in the spot box, within the cap since the hunt began). */
    static boolean waiting(int phase, int traps, double distToArea, long huntMs, long capMs) {
        return (phase == Hunter.HUNT || phase == Hunter.COLLECT) && traps > 0 && distToArea <= BOX && huntMs >= 0 && huntMs <= capMs;
    }

    /** Pure (fix1): no trap out and no trap item in the pack: nothing left to hunt with. */
    static boolean noKit(int trapsOut, int itemsHeld) { return trapsOut <= 0 && itemsHeld <= 0; }

    /** fix1: counts one no-kit trip end (Hunter.hunt, flag on only). */
    static synchronized void noKitEnd() { noKit++; }

    /** Pure: the hourly line. */
    static String line(long kept, int bots, long outside, long noKit) {
        return "[HunterWatch] hour: kept=" + kept + " bots=" + bots + " outside=" + outside + " noKit=" + noKit;
    }

    /** Counts one check (keptNow = anchor kept) at now (ms); the first call of a new clock hour returns the last hour's line. */
    static synchronized String count(String bot, boolean keptNow, long now) {
        long h = now / 3_600_000L;
        String out = null;
        if (hour >= 0 && h != hour) { out = line(kept, BOTS.size(), outside, noKit); kept = 0; outside = 0; noKit = 0; BOTS.clear(); }
        hour = h;
        if (keptNow) { kept++; BOTS.add(bot); } else outside++;
        return out;
    }

    /** Hunter.tick0 hook (called only when ON): keep the Watchdog anchor fresh while the bot waits on its traps. Never throws. */
    static void keep(Player p, Hunter.Run r, long now) {
        if (!ON || p == null || r == null) return;
        try {
            if (r.phase != Hunter.HUNT && r.phase != Hunter.COLLECT) return;
            boolean w = waiting(r.phase, Hunter.traps(p).size(), p.getLocation().getDistance(r.area), now - (r.until - Hunter.RUN_MS), CAP_MS);
            if (w) {
                Watchdog.Seen s = Watchdog.SEEN.get(Watchdog.key(p));
                if (s != null) { s.since = now; s.anchor = p.getLocation(); }
            }
            String out = count(Watchdog.key(p), w, now);
            if (out != null) System.out.println(out);
        } catch (Throwable ignored) { }
    }
}
