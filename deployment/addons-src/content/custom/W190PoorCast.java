package content.custom;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * w190 (-Dbots.magic.poorCast, default off; the test notes; gap-whynot Brief 3): purse floors for poor casters.
 * (a) Enchant: when W8Polish's quarter rule gives 0 casts and coins - 300 still pays one amulet, one cast (like a poor player).
 * (b) Superheat: floor 300 gp (not 1,000) and the whole purse over it (not half); a w91 budget cast may be as small as
 *     BUDGET_MIN (2) casts, a normal cast still needs HEAT_MIN (5).
 * Every existing hour cap still applies (ENCH_HOUR; superheat 400/h; w91 heatBudget 3,000 gp/h fleet, 1,500 gp/h a bot).
 * Flag off: every call returns what the old code returns. The two counters and the hourly line move only with the flag on.
 */
final class W190PoorCast {
    static final boolean ON = Boolean.getBoolean("bots.magic.poorCast");
    static final long FLOOR = 300;
    static final int BUDGET_MIN = 2;
    static final AtomicInteger enchOne = new AtomicInteger(), heatSmall = new AtomicInteger();

    /** The smallest budget cast count line 106 of W10Hooks accepts: 2 with the flag on, HEAT_MIN off. Pure. */
    static int budgetMin(boolean on) { return on ? BUDGET_MIN : W10Skills.HEAT_MIN; }
    static int budgetMin() { return budgetMin(ON); }

    /** Enchant casts with the flag: the old count, or 1 when that is 0 but stock, the hour and coins - 300 allow one. Pure. */
    static int enchQty(boolean on, int stock, int hourUsed, long coins, long unitCost) {
        int n = W8Polish.enchQtyOld(stock, hourUsed, coins, unitCost);
        if (!on || n > 0) return n;
        long room = Math.min(W8Polish.ENCH_MAX, Math.min(stock - W8Polish.ENCH_STOCK_LEFT, W8Polish.ENCH_HOUR - hourUsed));
        return room >= 1 && coins - FLOOR >= Math.max(1, unitCost) ? 1 : 0;
    }
    /** Runtime: enchQty at the flag, counting a cast the old rule refused. */
    static int ench(int stock, int hourUsed, long coins, long unitCost) {
        int n = enchQty(ON, stock, hourUsed, coins, unitCost);
        if (ON && n > 0 && W8Polish.enchQtyOld(stock, hourUsed, coins, unitCost) == 0) enchOne.incrementAndGet();
        return n;
    }

    /** Superheat casts: off = the old heatQty; on = floor 300, the whole purse, and n >= 2 when budget (else n >= HEAT_MIN). Pure. */
    static int heatQty(boolean on, boolean budget, int oreLeft, int coalLeft, int coalPer, int natureLeft, int fireLeft, boolean staff, int hourLeft, long coins, long unit, int max) {
        if (!on) return W10Skills.heatQtyOld(oreLeft, coalLeft, coalPer, natureLeft, fireLeft, staff, hourLeft, coins, unit, max);
        long n = Math.min(Math.min(max, oreLeft), Math.min(natureLeft, hourLeft));
        if (coalPer > 0) n = Math.min(n, Math.max(0, coalLeft) / coalPer);
        if (!staff) n = Math.min(n, Math.max(0, fireLeft) / W10Skills.FIRES);
        if (unit > 0) n = Math.min(n, Math.max(0, coins - FLOOR) / unit);
        return n >= (budget ? BUDGET_MIN : W10Skills.HEAT_MIN) ? (int) n : 0;
    }
    /** Runtime (W10Hooks line 110): heatQty at the flag, counting a try the old rule refused. */
    static int heat(boolean budget, int oreLeft, int coalLeft, int coalPer, int natureLeft, int fireLeft, boolean staff, int hourLeft, long coins, long unit, int max) {
        int n = heatQty(ON, budget, oreLeft, coalLeft, coalPer, natureLeft, fireLeft, staff, hourLeft, coins, unit, max);
        if (ON && n > 0 && W10Skills.heatQtyOld(oreLeft, coalLeft, coalPer, natureLeft, fireLeft, staff, hourLeft, coins, unit, max) == 0) heatSmall.incrementAndGet();
        return n;
    }

    static String line() { return "[PoorCast] hour: enchOne=" + enchOne.get() + " heatSmall=" + heatSmall.get(); }
}
