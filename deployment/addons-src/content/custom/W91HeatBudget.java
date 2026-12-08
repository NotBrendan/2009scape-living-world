package content.custom;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * w91 (-Dbots.magic.superheat.budget, default off; the test notes): a superheat training budget. When the ONLY
 * thing that stops a superheat try is the value ceiling (W10Skills.heatRowShort == 10, "why=ceil": the inputs cost more than
 * ceilX times the bar), the best bar the bot's Smithing allows is cast anyway, at a loss of (cast cost - bar price) gp a cast,
 * inside a fleet gp/h loss cap and a per-bot gp/h loss cap. Every other block (level, glut, ore, coal, nature, fire, hour,
 * purse, room, buy) still blocks: they run on the old path after the row is chosen. A coin sink only: the casts buy their
 * inputs and hand in their bars through the old superheat calls in W10Hooks; this class moves no coins.
 * Pure: no engine import.
 */
final class W91HeatBudget {
    static final boolean ON = Boolean.getBoolean("bots.magic.superheat.budget");
    /** Fleet loss cap, gp an hour (default 3000). */
    static final int FLEET_GP_HOUR = Math.max(0, Integer.getInteger("bots.magic.superheat.budget.gpHour", 3000));
    /** Per-bot loss cap, gp an hour (default 1500). */
    static final int BOT_GP_HOUR = Math.max(0, Integer.getInteger("bots.magic.superheat.budget.botGpHour", 1500));
    static final long HOUR_MS = 3_600_000L;
    static final int WHY_CEIL = 10;

    static volatile int heatBudgetRuns, heatBudgetCasts, heatBudgetCapHit;
    static volatile long heatBudgetLossGp;
    /** {window start ms, gp booked in it}: the fleet, and each bot by name. */
    static final long[] FLEET = new long[2];
    static final Map<String, long[]> BOT = new ConcurrentHashMap<>();

    /** The row the budget may cast: the best row this Smithing allows, only when heatRowShort said ceil (10); else -1. Pure. */
    static int row(int whyShort, int smithing, int[][] rows) {
        if (!ON || whyShort != WHY_CEIL) return -1;
        for (int i = rows.length - 1; i >= 0; i--) if (smithing >= rows[i][1]) return i;
        return -1;
    }

    static long left(long[] w, long now, int cap) {
        if (now - w[0] >= HOUR_MS || now < w[0]) return cap;
        return Math.max(0, cap - w[1]);
    }

    /** gp a cast loses (cost over the bar price), at least 1 so a loss of 0 still counts against the cap. Pure. */
    static long lossPer(long castCost, int barPrice) { return Math.max(1L, castCost - Math.max(1, barPrice)); }

    /** Casts the caps leave for this bot now at lossPer gp a cast (0 when off). */
    static synchronized int casts(String bot, long now, long lossPer) {
        if (!ON) return 0;
        long[] b = BOT.get(bot);
        long gp = Math.min(left(FLEET, now, FLEET_GP_HOUR), b == null ? BOT_GP_HOUR : left(b, now, BOT_GP_HOUR));
        return (int) Math.min(Integer.MAX_VALUE, gp / Math.max(1L, lossPer));
    }

    static void book(long[] w, long now, long gp) {
        if (now - w[0] >= HOUR_MS || now < w[0]) { w[0] = now; w[1] = 0; }
        w[1] += gp;
    }

    /** k casts made on the budget at lossPer gp each: booked against both caps and counted. */
    static synchronized void cast(String bot, long now, int k, long lossPer) {
        if (!ON || k <= 0) return;
        long gp = (long) k * Math.max(1L, lossPer);
        book(FLEET, now, gp);
        book(BOT.computeIfAbsent(bot, x -> new long[2]), now, gp);
        heatBudgetRuns++; heatBudgetCasts += k; heatBudgetLossGp += gp;
    }

    /** gp booked in the fleet window now. */
    static synchronized long fleetUsed(long now) { return now - FLEET[0] >= HOUR_MS || now < FLEET[0] ? 0 : FLEET[1]; }

    /** The hourly suffix (ON only; the caller appends it behind the flag). */
    static String tail(long now) {
        return " heatBudget(runs=" + heatBudgetRuns + " heatBudgetCasts=" + heatBudgetCasts + " heatBudgetLossGp=" + heatBudgetLossGp
                + " heatBudgetCapHit=" + heatBudgetCapHit + " hourGp=" + fleetUsed(now) + "/" + FLEET_GP_HOUR + " botGp=" + BOT_GP_HOUR + ")";
    }
}
