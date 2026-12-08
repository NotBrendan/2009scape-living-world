package content.custom;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * w119 (-Dbots.magic.offTrip, default off; the test notes; re-rank 2026-12-04 evening section 2).
 * A mirror of the live bots.ranged.melee (W8Polish.rangedTrip / SmartAdventurers.w8RangedTrip / w8RangedBack) for Magic:
 * about 1 melee bot in 5 (the same name hash as W8Polish.rangedMelee, residue 3 instead of 2, so the two sets never overlap)
 * takes every EVERY-th fight trip with a purse >= PURSE gp as an off-trip: a basic staff (1379) and MIN_CASTS-100 Wind Strike casts,
 * bought through the existing W6 Magic pay path (SmartAdventurers.w6BasicStaff, W6Magic.basicPlan), autocast on for the
 * trip; its melee weapon goes back on at the next trip start. A fleet hour cap (-Dbots.magic.offTrip.perHour, default
 * 6,000 gp) books the planned staff + rune cost before anything is paid. Counters and the hour line only with the flag on.
 * w119f (the test notes): the rule numbers are -D knobs whose defaults are the w119 constants
 * (every 3, purse 1,000, levelGap 15, minCasts 40), so with no knob set the rule is unchanged. The ab119f pair sets
 * bots.magic.offTrip.every=1, .levelGap=30, .minCasts=20 on its ON arm.
 * Pure rules only: no engine import, no coin call (money moves only in w6BasicStaff's existing Wallet.pay / Ledger.consume).
 */
final class W119OffTrip {
    private W119OffTrip() { }

    static final boolean ON = Boolean.getBoolean("bots.magic.offTrip");
    static final long PER_HOUR = Math.max(0, Long.getLong("bots.magic.offTrip.perHour", 6_000L));
    static final int MOD = 5, RESIDUE = 3;
    static final int EVERY = Math.max(1, Integer.getInteger("bots.magic.offTrip.every", 3));
    static final int PURSE = Math.max(0, Integer.getInteger("bots.magic.offTrip.purse", 1_000));
    static final int LEVEL_GAP = Math.max(0, Integer.getInteger("bots.magic.offTrip.levelGap", 15));
    static final int MIN_CASTS = Math.max(1, Integer.getInteger("bots.magic.offTrip.minCasts", 40));

    static final AtomicInteger TRIPS = new AtomicInteger(), NO_KIT = new AtomicInteger(), CAPPED = new AtomicInteger(),
            BACKS = new AtomicInteger(), BACK_OWN = new AtomicInteger(), BACK_FALLBACK = new AtomicInteger();
    static final AtomicLong BOOKED_GP = new AtomicLong(), MAG_XP = new AtomicLong();
    static long hourKey = Long.MIN_VALUE, hourUsed;

    static {
        if (ON) { // the hour line only with the flag on (own daemon timer, as W86Sinew)
            long ms = Long.getLong("a4s.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w119-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    /** About 1 melee bot in 5, fixed by its name: W8Polish.rangedMelee's hash with residue 3 (ranged.melee takes 2). */
    static boolean offBot(String name) { return name != null && Math.floorMod(name.toLowerCase(Locale.ROOT).hashCode() * 31 + 7, MOD) == RESIDUE; }

    /** An off-trip: one of those bots, its every EVERY-th fight trip (1-based; default 3), purse >= PURSE (1,000), a hunt Wind Strike can take (npc level <= Magic + LEVEL_GAP, default 15). */
    static boolean offTrip(boolean on, String name, int fightTrip, int magicLevel, int npcLevel, long coins) {
        return on && offBot(name) && fightTrip > 0 && fightTrip % EVERY == 0 && coins >= PURSE && npcLevel <= magicLevel + LEVEL_GAP;
    }

    /** The planned outlay of a W6Magic.basicPlan result {staff gp, casts}: staff + casts x cast price (0 for null). */
    static long planCost(long[] plan, long castPrice) { return plan == null ? 0 : Math.max(0, plan[0]) + Math.max(0, plan[1]) * Math.max(1, castPrice); }

    /** Casts in hand after the plan: held when it already holds MIN (20), else held + bought. Under MIN_CASTS (default 40) = no off-trip. */
    static boolean enoughCasts(long[] plan, int heldCasts) { return plan != null && Math.max(0, heldCasts) + Math.max(0, plan[1]) >= MIN_CASTS; }

    /** The fleet hour book: true = booked (cost <= what is left of PER_HOUR this clock hour). A refusal books nothing. */
    static synchronized boolean book(long now, long cost) {
        long h = Math.floorDiv(now, 3_600_000L);
        if (h != hourKey) { hourKey = h; hourUsed = 0; }
        long c = Math.max(0, cost);
        if (hourUsed + c > PER_HOUR) { CAPPED.incrementAndGet(); return false; }
        hourUsed += c; BOOKED_GP.addAndGet(c);
        return true;
    }

    static synchronized long hourUsed(long now) { return Math.floorDiv(now, 3_600_000L) == hourKey ? hourUsed : 0; }

    static String tripLine(String bot, int magic, long staffGp, long casts, int held, int npcLevel, String hunt, long coinsLeft, long plannedGp) {
        return "[OffTrip] " + bot + " takes a basic staff" + (staffGp > 0 ? " (bought " + staffGp + " gp)" : "") + " and " + (Math.max(0, held) + casts)
                + " wind strikes (bought " + casts + ", planned " + plannedGp + " gp) to " + hunt + " (npc " + npcLevel + ", Magic " + magic + ", " + coinsLeft + " gp left)";
    }

    /** One line per off-trip end: the weapon worn now (F5) and the Magic xp gained since the off-trip start (F3). */
    static String backLine(String bot, int wornId, String wornName, boolean ownWeapon, int magXp, int magicFrom, int magicTo) {
        return "[OffTrip] back " + bot + " wears " + wornName + " (" + wornId + ", " + (ownWeapon ? "own" : "fallback") + ") mag=" + Math.max(0, magXp)
                + " Magic " + magicFrom + "->" + magicTo;
    }

    static String hourLine() {
        return "[OffTrip] hour: trips=" + TRIPS.get() + " noKit=" + NO_KIT.get() + " capped=" + CAPPED.get() + " backs=" + BACKS.get() + " backOwn=" + BACK_OWN.get()
                + " backFallback=" + BACK_FALLBACK.get() + " bookedGp=" + BOOKED_GP.get() + " magXp=" + MAG_XP.get() + " cap=" + PER_HOUR + "/h";
    }
}
