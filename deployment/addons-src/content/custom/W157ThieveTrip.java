package content.custom;

import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * w157 (-Dbots.thieve.tripPicks, default OFF; the test notes, the test notes): a bot's pickpocket trip is
 * sized in pockets, not in the 14 coins every coin job stopped at.
 *
 * Before: coins have no market target, so SmartAdventurers' trip target for pp_man / pp_farmer / pp_warrior / pp_guard was
 * max(14, 0) = 14 collected. A warrior's pocket is 18 coins, so a trip (a walk to Al Kharid and the toll) ended after ONE pick
 * (26 xp); a farmer trip after 2, a man trip after 5. W7c already sizes a knight trip to 30 pockets; this does the same for the
 * four ordinary rows: PICKS pockets a trip.
 *
 * A world ceiling bounds the mint: COINS_HOUR (-Dbots.thieve.tripPicks.coinsHour, default 2,500) planned pocket coins per real hour.
 * Static init reads the flag and the ceiling (and starts the hour timer with the flag on). No RNG anywhere in this class.
 * Flag off: SmartAdventurers never calls in (its one hook line is behind ON), nothing is printed, no timer.
 */
final class W157ThieveTrip {
    private W157ThieveTrip() { }

    static final boolean ON = Boolean.getBoolean("bots.thieve.tripPicks");
    /** Pockets a trip. */
    static final int PICKS = 10;

    static final String[] KEYS = {"pp_man", "pp_farmer", "pp_warrior", "pp_guard"};
    /** What the Runner counts for one picked pocket (coins; a farmer's 9 coins and now and then a seed: 20 counted over 2 picks in the pair logs). */
    static final int[] UNIT = {3, 10, 18, 30};
    /** Thieving xp of one picked pocket, in tenths (8 / 14.5 / 26 / 46.8). */
    static final int[] XP10 = {80, 145, 260, 468};

    /** w157 fix1 (review must-fix 1): world ceiling of planned pocket coins per real hour; a trip over it runs at the base size, no fire line. */
    static final int COINS_HOUR = Integer.getInteger("bots.thieve.tripPicks.coinsHour", 2500);
    static long winStart; static int winCoins, capped, coinsPlanned;

    static int trips, picksPlanned;
    static final int[] byRow = new int[KEYS.length];
    /** bot -> Thieving xp at its first sized trip (weak: a bot that is gone drops out, its gain is kept in gone). */
    private static final Map<Player, long[]> FIRST = new WeakHashMap<>();

    static {
        if (ON) { // the hour line only with the flag on (own daemon timer, as W62Amulets')
            long ms = hourMs(Long.getLong("w157.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L));
            java.util.Timer t = new java.util.Timer("w157-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { String l; synchronized (W157ThieveTrip.class) { l = hourLine(xpNow()); } System.out.println(l); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    /** Timer.schedule throws on a period <= 0. */
    static long hourMs(long raw) { return Math.max(1000L, raw); }

    /** Pure: the row's index, -1 for every job this lever leaves alone (knights, master farmers, stalls, wool, everything else). */
    static int row(String key) {
        if (key == null) return -1;
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return -1;
    }

    /** Pure: what one pocket of this row counts for; 0 = not a row of this lever. */
    static int unit(String key) { int r = row(key); return r < 0 ? 0 : UNIT[r]; }

    /** Pure: the trip target. Flag off, or not one of the four rows: the base, untouched. */
    static int trip(boolean on, String key, int base) { int u = unit(key); return on && u > 0 ? PICKS * u : base; }

    /** The ceiling rule on an explicit cap (unit-tested): fixed 3,600,000 ms window; the trip that would pass the cap is refused and counted in capped. */
    static synchronized boolean allow(long now, int target, int cap) {
        if (now - winStart >= 3_600_000L) { winStart = now; winCoins = 0; }
        if (winCoins + target > cap) { capped++; return false; }
        winCoins += target; coinsPlanned += target; return true;
    }

    static synchronized boolean allow(long now, int target) { return allow(now, target, COINS_HOUR); }

    /** Pure: Thieving xp (whole) of n pockets of this row. */
    static int xpOf(String key, int n) { int r = row(key); return r < 0 || n <= 0 ? 0 : XP10[r] * n / 10; }

    static String fireLine(String bot, String key, int target, int base, int level) {
        return "[W157] trip " + bot + " pickpockets " + key + " for " + PICKS + " pockets (target " + target + ", was " + Math.min(14, base) + ", Thieving " + level + ")";
    }

    static String hourLine(long xp) {
        return "[W157] hour: trips=" + trips + " man=" + byRow[0] + " farmer=" + byRow[1] + " warrior=" + byRow[2] + " guard=" + byRow[3]
            + " picksPlanned=" + picksPlanned + " thieveXp=" + xp + " coinsPlanned=" + coinsPlanned + " capped=" + capped + " coinsHour=" + COINS_HOUR;
    }

    /** Thieving xp gained since their first sized trip by the bots that took one (read by the hour timer). */
    static synchronized long xpNow() {
        long sum = 0;
        for (Map.Entry<Player, long[]> e : FIRST.entrySet()) {
            Player p = e.getKey();
            if (p == null) continue;
            long[] v = e.getValue();
            try { v[1] = Math.max(v[1], (long) p.getSkills().getExperience(Skills.THIEVING) - v[0]); } catch (Throwable ignored) { }
            sum += v[1];
        }
        return sum;
    }

    /** The one hook (SmartAdventurers, trip sizing; only called with ON and unit(key) > 0): under the hour ceiling it counts, says the fire line and returns the target; over it, the base. */
    static synchronized int start(Player p, String key, int base) {
        int target = trip(true, key, base);
        int r = row(key);
        if (r < 0) return base;
        if (!allow(System.currentTimeMillis(), target)) return base; // over the hour ceiling: an ordinary 14-coin trip, no fire line, not counted
        trips++; byRow[r]++; picksPlanned += PICKS;
        int level = 0;
        try {
            level = p.getSkills().getStaticLevel(Skills.THIEVING);
            if (!FIRST.containsKey(p)) FIRST.put(p, new long[]{(long) p.getSkills().getExperience(Skills.THIEVING), 0});
        } catch (Throwable ignored) { }
        System.out.println(fireLine(p.getUsername(), key, target, base, level));
        return target;
    }
}
