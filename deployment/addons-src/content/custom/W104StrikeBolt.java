package content.custom;

import java.util.function.IntUnaryOperator;
import java.util.function.LongPredicate;

/**
 * w104-strikebolt (the test notes; design p42-docs/the design notes): Magic M3
 * step 2. One -D flag, default OFF; with it off every caller runs train-99's code unchanged (each hook tests ON first).
 *
 *   -Dbots.magic.strikeBolt          a MAGIC-style bot wearing the basic staff (1379, -Dbots.magic.anyStaff) casts the best
 *                                    strike or bolt its Magic level allows (W41Magic.LADDER steps 0-7: Wind / Water /
 *                                    Earth / Fire Strike 1-13, Wind / Water / Earth / Fire Bolt 17-35; Magic 41+ stays on
 *                                    Fire Bolt, no blast) in place of the wind strike lock. The basic staff gives no free
 *                                    rune (W41Magic.row(i, 0)). The pick is W41Magic's F1 rule: runes held for 40 casts
 *                                    first, else the best step whose 40 casts fit the budget, else Wind Strike. The budget
 *                                    is the purse quarter AND the room left under both hourly caps, so a cap lowers the
 *                                    step before it refuses a buy. Runes come through the existing supply paths only
 *                                    (bot stock at the Exchange: the runecrafter is paid; a rune shop at guide: coins leave)
 *   -Dbots.magic.strikeBolt.perHour  fleet gp an hour the lane may plan for runes (default 10,000)
 *   -Dbots.magic.strikeBolt.perBot   gp an hour one bot may plan (default 2,500)
 *
 * Step 0 (Wind Strike) is today's behaviour: never booked, never capped, no line. With -Dbots.magic.ladder also on, a
 * booking must ALSO pass W41Magic.spend, so both lanes together stay inside the ladder's 18,000 gp hour.
 * Sink only: no coin, item or xp is made here. Lines (both match FIRE_RE when the step is above Wind Strike): one buy line
 * per booked buy, one armed line per trip the lane arms a strike/bolt (bought or held runes: a basic-staff mage is poor, so
 * held, looted runes are the usual case); one refused line per bot per 10 min; and a tail on the hourly [W6Magic] line
 * (tail() is "" with the flag off). Plain java, no engine import (TestW104StrikeBolt).
 */
final class W104StrikeBolt {
    private W104StrikeBolt() { }

    static final boolean ON = Boolean.getBoolean("bots.magic.strikeBolt");
    static final long PER_HOUR = Math.max(0, Long.getLong("bots.magic.strikeBolt.perHour", 10_000L));
    static final long PER_BOT = Math.max(0, Long.getLong("bots.magic.strikeBolt.perBot", 2_500L));
    /** The top ladder step (Fire Bolt) and the Magic level that reaches it but not blast (W41Magic.top(40) = 7). */
    static final int TOP = 7, TOP_MAGIC = 40, NO_STAFF_RUNE = 0;
    static final long HOUR_MS = 3_600_000L, REFUSE_MS = 600_000L;
    /** spend() results. */
    static final int OK = 0, CAP_BOT = 1, CAP_FLEET = 2, BAD_COST = 3, CAP_LADDER = 4;

    static volatile int trips, bought, casts, cappedBot, cappedFleet, cappedLadder, fellBack, refusedLines;
    static volatile long planned, hourAt, hourGp;
    static final int[] PICKS = new int[TOP + 1];

    /** The best step a Magic level may take on a basic staff: W41Magic.top capped at Fire Bolt. */
    static int top(int magic) { return Math.min(TOP, W41Magic.top(magic)); }
    /** A step as the Brain's spell row on a basic staff: every rune charged (7 numbers for a water/earth/fire spell). */
    static int[] row(int i) { return W41Magic.row(Math.max(0, Math.min(TOP, i)), NO_STAFF_RUNE); }
    /** The step of a spell id (0..7), -1 when it is not a strike or bolt. */
    static int step(int spellId) { int i = W41Magic.indexOf(spellId); return i > TOP ? -1 : i; }
    /** W41Magic's F1 pick with the level held under blast: held for 40 casts, else 40 casts in budget, else 0. */
    static int pick(int magic, IntUnaryOperator held, long budget, IntUnaryOperator price) {
        return W41Magic.pick(Math.min(TOP_MAGIC, Math.max(1, magic)), NO_STAFF_RUNE, held, budget, price);
    }
    /** The best step it can cast once from what it holds (capped at Fire Bolt); -1 none. */
    static int castable(int magic, IntUnaryOperator held) { return W41Magic.bestCastable(Math.min(TOP_MAGIC, Math.max(1, magic)), NO_STAFF_RUNE, held); }

    /** Room left under a cap in an hour that started at {@code at} (a stale hour is empty). */
    static long room(long used, long at, long now, long cap) { return now - at > HOUR_MS ? cap : Math.max(0, cap - used); }
    /** The pick's budget: the purse quarter, never over a cap's room. */
    static long budget(long purseQuarter, long botRoom, long fleetRoom) { return Math.max(0, Math.min(purseQuarter, Math.min(botRoom, fleetRoom))); }
    /** Pure hour rule: a cost fits (no overflow, a negative cost never does). */
    static boolean hourRoom(long used, long cost, long cap) { return cost >= 0 && used >= 0 && cost <= cap - used; }

    /** The fleet's room now (for the pick's budget). */
    static synchronized long fleetRoom(long now) { return room(hourGp, hourAt, now, PER_HOUR); }
    /** One bot's room now; {@code bot} = {hour start, gp booked} (null = nothing booked yet). */
    static long botRoom(long[] bot, long now) { return bot == null ? PER_BOT : room(bot[1], bot[0], now, PER_BOT); }

    /**
     * Books a planned rune buy against the bot's hour and the fleet hour (and the ladder's, when {@code ladder} is given),
     * or refuses it. {@code bot} = {hour start, gp booked}, updated in place. Nothing is booked on a refusal.
     */
    static synchronized int spend(long now, long cost, long[] bot, LongPredicate ladder) {
        if (cost < 0) return BAD_COST;
        if (now - bot[0] > HOUR_MS) { bot[0] = now; bot[1] = 0; }
        if (now - hourAt > HOUR_MS) { hourAt = now; hourGp = 0; }
        if (!hourRoom(bot[1], cost, PER_BOT)) { cappedBot++; return CAP_BOT; }
        if (!hourRoom(hourGp, cost, PER_HOUR)) { cappedFleet++; return CAP_FLEET; }
        if (ladder != null && !ladder.test(cost)) { cappedLadder++; return CAP_LADDER; }
        bot[1] += cost; hourGp += cost; planned += cost; bought++;
        return OK;
    }
    /**
     * fix1 (review must-fix 1): the casts a trip's rune list is sized to. Once the trip is booked, every later supplyNeeds call
     * (planShopTrip, the Exchange check, suppliesFromExchange) reuses the booked count and is never booked again; before that,
     * max(40, min(the purse's trip casts, room / cast cost)).
     */
    static int tripCasts(boolean booked, int bookedCasts, int casts, long room, long castCost) {
        if (booked) return Math.max(0, bookedCasts);
        return (int) Math.max(W41Magic.TRIP_MIN, Math.min(casts, room / Math.max(1, castCost)));
    }
    /** fix1: the rune list for n casts of a row (all its runes, the third too): each rune held under 20 casts' worth is topped up to n casts. */
    static void fill(int[] row, int n, IntUnaryOperator held, java.util.List<int[]> out) {
        out.clear();
        for (int k = 1; k + 1 < row.length; k += 2) { int h = Math.max(0, held.applyAsInt(row[k])); if (h < 20 * row[k + 1]) out.add(new int[]{row[k], n * row[k + 1] - h}); }
    }
    /** A booked buy's casts. */
    static synchronized void booked(int n) { casts += Math.max(0, n); }
    /** A lane trip (newTrip: its first pass) armed with a step (-1: not armed), and whether that step is below the pick. */
    static synchronized void trip(int step, boolean fell, boolean newTrip) {
        if (newTrip) trips++;
        if (step < 0 || step > TOP) return;
        PICKS[step]++;
        if (fell) fellBack++;
    }

    static String name(int[] row) { return W41Magic.name(row[0]); }
    /** The fire line (a booked strike/bolt buy; never written for Wind Strike, which is never booked). */
    static String buyLine(String bot, int[] row, int magic, int n, long cost, long hour) {
        return "[Magic] strikebolt " + bot + " " + name(row) + " (Magic " + magic + ", basic staff) " + n + " casts for " + cost + " gp (hour " + hour + "/" + PER_HOUR + ")";
    }
    /** The armed line (a trip armed with a strike/bolt above Wind Strike; never written for Wind Strike). */
    static String armedLine(String bot, int[] row, int magic, int held) {
        return "[Magic] strikebolt " + bot + " " + name(row) + " (Magic " + magic + ", basic staff) armed, " + held + " casts held";
    }
    static String refusedLine(String bot, int[] row, long cost, int why) {
        String w = why == CAP_BOT ? "bot hour" : why == CAP_FLEET ? "fleet hour" : why == CAP_LADDER ? "ladder hour" : "bad cost";
        return "[Magic] strikebolt " + bot + " refused: " + cost + " gp of runes for " + name(row) + " is over the " + w + " (" + hourGp + "/" + PER_HOUR + " gp)";
    }
    /** The fire regexp (switch row): a trip armed with, or a booked buy of, a step above Wind Strike. */
    static final String FIRE_RE = "^\\[Magic\\] strikebolt .+ ((Water|Earth|Fire) Strike|(Wind|Water|Earth|Fire) Bolt) \\(Magic \\d+, basic staff\\) (\\d+ casts for \\d+ gp|armed, \\d+ casts held)";

    /** Appended to the hourly [W6Magic] line: "" with the flag off (the line is byte-identical). */
    static String tail() {
        if (!ON) return "";
        StringBuilder b = new StringBuilder(" [StrikeBolt] trips=").append(trips).append(" picks=");
        for (int i = 0; i < PICKS.length; i++) b.append(i == 0 ? "" : ",").append(PICKS[i]);
        return b.append(" bought=").append(bought).append(" casts=").append(casts).append(" planned=").append(planned)
                .append(" cappedBot=").append(cappedBot).append(" cappedFleet=").append(cappedFleet).append(" cappedLadder=").append(cappedLadder)
                .append(" fellBack=").append(fellBack).append(" refused=").append(refusedLines)
                .append(" hourGp=").append(hourGp).append('/').append(PER_HOUR).append(" perBot=").append(PER_BOT).toString();
    }
    /** Tests only. */
    static synchronized void reset() {
        trips = bought = casts = cappedBot = cappedFleet = cappedLadder = fellBack = refusedLines = 0;
        planned = hourAt = hourGp = 0; java.util.Arrays.fill(PICKS, 0);
    }
}
