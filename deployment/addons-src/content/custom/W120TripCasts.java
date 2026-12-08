package content.custom;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * w120 (-Dbots.magic.tripCasts, default off; the test notes; re-rank 2026-12-04 evening section 2 pick 4).
 * For a MAGIC-style bot (train-5 style5 path) the trip rune buy in SmartAdventurers.supplyNeeds sizes the casts with
 * half the purse above 300 (in place of a quarter, supplyBudget) and a cap of 300 casts (in place of 150). The extra
 * casts over the old size are booked against a fleet clock-hour cap (-Dbots.magic.tripCasts.perHour, default 8,000 gp)
 * once per trip before anything is bought; a refusal keeps the old size. Money moves only in the existing rune buy paths
 * (finishShop / shopTick Wallet.pay, suppliesFromExchange Ledger.consume): this class has no engine import and no coin call.
 * Lines only with the flag on: one '[TripCasts] ' line per raised or capped trip.
 */
final class W120TripCasts {
    private W120TripCasts() { }

    static final boolean ON = Boolean.getBoolean("bots.magic.tripCasts");
    static final long PER_HOUR = Math.max(0, Long.getLong("bots.magic.tripCasts.perHour", 8_000L));
    static final int MIN_CASTS = 40, BASE_CAP = 150, CAP = 300, BASE_DIV = 4, DIV = 2;

    static final AtomicInteger RAISED = new AtomicInteger(), SAME = new AtomicInteger(), CAPPED = new AtomicInteger();
    static final AtomicLong BOOKED_GP = new AtomicLong(), EXTRA_CASTS = new AtomicLong();
    static long hourKey = Long.MIN_VALUE, hourUsed;

    /** The old size (flag off): max(40, min(150, budget / cast price)), budget = a quarter of the purse above 300. */
    static int baseCasts(long budget, long castGp) { return (int) Math.max(MIN_CASTS, Math.min(BASE_CAP, Math.max(0, budget) / Math.max(1, castGp))); }

    /** The new size: max(40, min(300, (purse / 2) / cast price)), purse = coins - 300. */
    static int wantCasts(long purse, long castGp) { return (int) Math.max(MIN_CASTS, Math.min(CAP, Math.max(0, purse) / DIV / Math.max(1, castGp))); }

    /** The planned extra outlay of a raise: (want - base) casts x cast price (0 when want <= base). */
    static long extraCost(int base, int want, long castGp) { return Math.max(0, (long) want - base) * Math.max(1, castGp); }

    /** The fleet clock-hour book: true = booked (cost fits what is left of PER_HOUR). A refusal books nothing and is counted. */
    static synchronized boolean book(long now, long cost) {
        long h = Math.floorDiv(now, 3_600_000L);
        if (h != hourKey) { hourKey = h; hourUsed = 0; }
        long c = Math.max(0, cost);
        if (hourUsed + c > PER_HOUR) { CAPPED.incrementAndGet(); return false; }
        hourUsed += c; BOOKED_GP.addAndGet(c);
        return true;
    }

    /** What the book holds for the clock hour of now (0 for another hour). */
    static synchronized long hourUsed(long now) { return Math.floorDiv(now, 3_600_000L) == hourKey ? hourUsed : 0; }

    /** One line per raised trip. */
    static String line(String bot, int spellId, int base, int want, long castGp, long extraGp, long used) {
        return "[TripCasts] " + bot + " casts " + base + "->" + want + " spell=" + spellId + " castGp=" + castGp + " extraGp=" + extraGp + " hour=" + used + "/" + PER_HOUR
                + " raised=" + RAISED.get() + " same=" + SAME.get() + " capped=" + CAPPED.get() + " bookedGp=" + BOOKED_GP.get();
    }

    /** One line per trip the hour cap refused (the old size is bought). */
    static String cappedLine(String bot, int spellId, int base, int want, long extraGp, long used) {
        return "[TripCasts] capped " + bot + " casts " + base + " (wanted " + want + ") spell=" + spellId + " extraGp=" + extraGp + " hour=" + used + "/" + PER_HOUR + " capped=" + CAPPED.get();
    }
}
