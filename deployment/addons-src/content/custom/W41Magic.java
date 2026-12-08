package content.custom;

import java.util.function.IntUnaryOperator;

/**
 * w41-magic (the test notes): the 2009 combat-spell ladder for ordinary mages. One -D flag, default OFF; with it
 * off every caller runs train-81's code unchanged (the hooks test ON, or a row longer than the old five numbers, which
 * only this class makes).
 *
 *   -Dbots.magic.ladder          a mage wearing its staff of fire casts the best spell of the twelve-step ladder its Magic
 *                                level allows (Wind / Water / Earth / Fire Strike 1-13, Bolt 17-35, Blast 41-59) in place
 *                                of train-5's four steps (wind strike, fire strike, fire bolt, fire blast). The rules
 *                                around the pick stay train-5's: runes it already holds for 40 casts first, else the best
 *                                step whose 40 casts fit a quarter of the purse over 300 gp, bought through the same
 *                                paths (bot stock at the Exchange, else a rune shop at guide: coins leave the game).
 *                                Nothing is made: every rune is one the bot held or paid for
 *   -Dbots.magic.ladder.perHour  coins the whole fleet may plan for ladder runes in an hour (default 18,000; w54 F16). Over it a
 *                                trip's rune buy is refused (one "[Magic] ladder .. refused" line per bot per 10 min): the
 *                                mage casts what it holds, or takes train-5's melee fallback for that trip
 *
 * One line per cast batch (a fight trip that was armed by the ladder), at the trip's end:
 *   [Magic] ladder <bot> cast <n> x <Spell> (Magic <lvl>, <xp> xp, <why>)
 * This class holds the flag, the table, the pure rules and the counters (plain java, TestW41Magic); the hooks are in
 * SmartAdventurers.Brain (w41*) and one line in AfkTasks.Runner.
 */
final class W41Magic {
    private W41Magic() { }

    static final boolean ON = Boolean.getBoolean("bots.magic.ladder");
    static final long HOUR_CAP = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.cap("bots.magic.ladder.perHour", 18_000L) : Math.max(0, Long.getLong("bots.magic.ladder.perHour", 18_000L)); // w54 F16: 18,000 (was 150,000); F17b: above it only on a farm world with -Dbots.caps.seedOnly
    static final int AIR = 556, WATER = 555, EARTH = 557, FIRE = 554, MIND = 558, CHAOS = 562, DEATH = 560;
    static final int FIRE_STAFF = 1387, TRIP_MIN = 40;

    /**
     * {spell id (the standard book's button), Magic level, catalyst rune, element rune (0: a wind spell), element runes,
     * air runes, base xp x10}: the engine's AirSpell / WaterSpell / EarthSpell / FireSpell rows, weakest first.
     */
    static final int[][] LADDER = {
        {1, 1, MIND, 0, 0, 1, 55}, {4, 5, MIND, WATER, 1, 1, 75}, {6, 9, MIND, EARTH, 2, 1, 95}, {8, 13, MIND, FIRE, 3, 2, 115},
        {10, 17, CHAOS, 0, 0, 2, 135}, {14, 23, CHAOS, WATER, 2, 2, 165}, {17, 29, CHAOS, EARTH, 3, 2, 195}, {20, 35, CHAOS, FIRE, 4, 3, 225},
        {24, 41, DEATH, 0, 0, 3, 255}, {27, 47, DEATH, WATER, 3, 3, 285}, {33, 53, DEATH, EARTH, 4, 3, 315}, {38, 59, DEATH, FIRE, 5, 4, 345},
    };
    static final String[] NAMES = {"Wind Strike", "Water Strike", "Earth Strike", "Fire Strike", "Wind Bolt", "Water Bolt", "Earth Bolt", "Fire Bolt",
        "Wind Blast", "Water Blast", "Earth Blast", "Fire Blast"};
    /** The four spells train-5 already cast (spell(): wind strike, fire strike, fire bolt, fire blast). */
    static boolean oldStep(int spellId) { return spellId == 1 || spellId == 8 || spellId == 20 || spellId == 38; }

    static volatile int trips, batches, casts, newTrips, newCasts, capped, refusedLines, fallbacks;
    static volatile long planned, hourAt, hourGp;
    static final int[] BY_STEP = new int[LADDER.length];

    static boolean isRune(int id) { return id == AIR || id == WATER || id == EARTH || id == FIRE || id == MIND || id == CHAOS || id == DEATH; }
    static int indexOf(int spellId) { for (int i = 0; i < LADDER.length; i++) if (LADDER[i][0] == spellId) return i; return -1; }
    static String name(int spellId) { int i = indexOf(spellId); return i < 0 ? "spell " + spellId : NAMES[i]; }
    /** The best step a Magic level may cast (0 under level 5). */
    static int top(int magic) { int t = 0; for (int i = 0; i < LADDER.length; i++) if (magic >= LADDER[i][1]) t = i; return t; }

    /**
     * A step as the Brain's spell row: {spell id, catalyst, 1, air, n} and, when the spell needs an element rune the worn
     * staff does not give, two more numbers {.., element, n}. With a staff of fire the fire and wind spells are the old
     * five-number rows (fire strike = {8, 558, 1, 556, 2}, exactly spell()'s); water and earth spells have seven.
     */
    static int[] row(int i, int staffRune) {
        int[] l = LADDER[Math.max(0, Math.min(LADDER.length - 1, i))];
        boolean el = l[3] != 0 && l[3] != staffRune, air = staffRune != AIR;
        if (air && el) return new int[]{l[0], l[2], 1, AIR, l[5], l[3], l[4]};
        if (air) return new int[]{l[0], l[2], 1, AIR, l[5]};
        if (el) return new int[]{l[0], l[2], 1, l[3], l[4]};
        return new int[]{l[0], l[2], 1, l[2], 1}; // a staff of air and a wind spell: the catalyst alone (written twice to keep the shape)
    }
    /** Coins one cast costs at these prices (each rune at 1 gp or more). */
    static long castCost(int[] row, IntUnaryOperator price) {
        long c = 0;
        for (int k = 1; k + 1 < row.length; k += 2) { if (k == 3 && row[3] == row[1]) continue; c += (long) Math.max(1, price.applyAsInt(row[k])) * row[k + 1]; }
        return Math.max(1, c);
    }
    /** Casts of a row the held runes pay for. */
    static int castsHeld(int[] row, IntUnaryOperator held) {
        int n = Integer.MAX_VALUE;
        for (int k = 1; k + 1 < row.length; k += 2) n = Math.min(n, Math.max(0, held.applyAsInt(row[k])) / Math.max(1, row[k + 1]));
        return n == Integer.MAX_VALUE ? 0 : n;
    }
    /**
     * The trip's step, train-5's F1 rule over twelve steps: from the level's best down, the first whose runes are held for
     * 40 casts; else the first whose 40 casts fit the budget; else wind strike (the caller then buys nothing it cannot pay).
     */
    static int pick(int magic, int staffRune, IntUnaryOperator held, long budget, IntUnaryOperator price) {
        int top = top(magic);
        for (int i = top; i >= 0; i--) if (castsHeld(row(i, staffRune), held) >= TRIP_MIN) return i;
        for (int i = top; i >= 0; i--) if (TRIP_MIN * castCost(row(i, staffRune), price) <= budget) return i;
        return 0;
    }
    /** At the trip start, when the picked step has no cast in hand: the best step it can cast at least once from what it holds; -1 none. */
    static int bestCastable(int magic, int staffRune, IntUnaryOperator held) {
        for (int i = top(magic); i >= 0; i--) if (castsHeld(row(i, staffRune), held) >= 1) return i;
        return -1;
    }
    /** Casts in a finished batch: catalyst runes gone from the pack, never more than the Magic xp gained can hold (a death takes runes too), 0 with no xp. */
    static int batchCasts(int[] row, int cat0, int catNow, int magicXp) {
        int i = indexOf(row[0]);
        if (i < 0 || magicXp <= 0) return 0;
        int used = Math.max(0, cat0 - Math.max(0, catNow)) / Math.max(1, row[2]);
        return (int) Math.min(used, (long) magicXp * 10 / LADDER[i][6]);
    }

    /** The hour as a pure rule (for the unit). */
    static boolean hourRoom(long used, long cost, long cap) { return cost >= 0 && used + cost <= cap; }
    /** The fleet's hour: books a planned rune buy, or refuses it (the hour resets an hour after its first buy). */
    static synchronized boolean spend(long now, long cost) {
        if (now - hourAt > 3_600_000L) { hourAt = now; hourGp = 0; }
        if (!hourRoom(hourGp, cost, HOUR_CAP)) { capped++; return false; }
        hourGp += cost; planned += cost;
        return true;
    }
    /** A batch's counters. */
    static synchronized void booked(int spellId, int n) {
        batches++; casts += n;
        int i = indexOf(spellId); if (i >= 0) BY_STEP[i] += n;
        if (!oldStep(spellId)) { newTrips++; newCasts += n; }
    }

    static String batchLine(String bot, int[] row, int magic, int n, String why) {
        return "[Magic] ladder " + bot + " cast " + n + " x " + name(row[0]) + " (Magic " + magic + ", " + why + ")";
    }
    static String refusedLine(String bot, int[] row, long cost) {
        return "[Magic] ladder " + bot + " refused: " + cost + " gp of runes for " + name(row[0]) + " is over the fleet hour (" + hourGp + "/" + HOUR_CAP + " gp)";
    }
    static String line() {
        StringBuilder b = new StringBuilder("[W41] on=[").append(ON ? "ladder" : "").append("] trips=").append(trips).append(" batches=").append(batches).append(" casts=").append(casts)
                .append(" newTrips=").append(newTrips).append(" newCasts=").append(newCasts).append(" fallbacks=").append(fallbacks).append(" capped=").append(capped)
                .append(" planned=").append(planned).append(" hourGp=").append(hourGp).append('/').append(HOUR_CAP).append(" steps=");
        for (int i = 0; i < BY_STEP.length; i++) b.append(i == 0 ? "" : ",").append(BY_STEP[i]);
        return b.toString();
    }

    static {
        if (ON) try { // the hourly counter line, only with the flag on (no timer, thread or line with it off)
            java.util.Timer t = new java.util.Timer("w41-magic", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(line()); } catch (Throwable ignored) { } } }, 120_000L, 3_600_000L);
        } catch (Throwable ignored) { }
    }
}
