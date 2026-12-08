package content.custom;

/**
 * w96 (-Dbots.craft.dhideKeep, default off): the artisan crafter's reserve for dragonhide and tanned dragon leather.
 * Artisans keeps KEEP_INPUT (50) of every crafting input on the Exchange (Artisans.java L419 plan, L481 buy, both through
 * W3Skills.keep), so a blue d'hide body (2499, 3 x 2505) is only planned once 2505 shelf stock reaches 53 - and blue hide
 * arrives only as blue dragon drops, so the row sat at 0 (the test notes). With the flag on the reserve for
 * the 4 leathers is the small keep -Dbots.craft.dhideKeep.n (default 5, 0..50) and for the 4 raw hides HIDE_KEEP (10, the
 * W5b rawKeep; w96 fix1, review go/no-go 5a); every other input, trade and the crafter2 path (W5bSkills, which already cuts
 * these keeps and adds its own on L420) are unchanged.
 * Pure: no engine import. Flag off: keep() returns keepIn and no counter moves.
 */
final class W96Dhide {
    private W96Dhide() { }

    static final boolean ON = Boolean.getBoolean("bots.craft.dhideKeep");
    static final int N = Math.max(0, Math.min(50, Integer.getInteger("bots.craft.dhideKeep.n", 5)));
    /** w96 fix1: raw dragonhide keeps 10 (W5b rawKeep), leather keeps N. */
    static final int HIDE_KEEP = 10;
    /** Black, red, blue, green dragonhide. */
    static final int[] HIDE = {1747, 1749, 1751, 1753};
    /** Green, blue, red, black dragon leather (the d'hide vamb/chaps/body rows' only input). */
    static final int[] LEATHER = {1745, 2505, 2507, 2509};

    /** w96 fix1b: honest-margin gate knob (Integer, unset = null = no gate); read at the Artisans plan-loop hook only with ON. */
    static final Integer MIN_MARGIN = Integer.getInteger("bots.craft.dhideKeep.minMargin");
    static volatile int marginSkips; // d'hide rows the minMargin gate skipped (plan scans; counts skips, not batches)

    static volatile int keepCut; // keep() calls that lowered a reserve (plan + buy checks; counts calls, not batches)

    static boolean hide(int id) { for (int h : HIDE) if (h == id) return true; return false; }
    static boolean leather(int id) { for (int l : LEATHER) if (l == id) return true; return false; }
    static boolean dhide(int id) { return hide(id) || leather(id); }

    /** The reserve for one input when on and crafter2 is off, crafting only: min(keepIn, hideKeep) for a hide, min(keepIn, n) for a leather, else keepIn. */
    static int keep(boolean on, boolean crafter2, String trade, int inputId, int keepIn, int n, int hideKeep) {
        if (!on || crafter2 || !"crafting".equalsIgnoreCase(trade) || !dhide(inputId)) return keepIn;
        return Math.min(keepIn, hide(inputId) ? hideKeep : n);
    }
    /** b0062ee1 rule (one keep n for hides and leather alike); kept for the pure-rule checks, not used live since fix1. */
    static int keep(boolean on, boolean crafter2, String trade, int inputId, int keepIn, int n) {
        return keep(on, crafter2, trade, inputId, keepIn, n, n);
    }
    static int keep(boolean crafter2, String trade, int inputId, int keepIn) {
        int k = keep(ON, crafter2, trade, inputId, keepIn, N, HIDE_KEEP);
        if (k != keepIn) keepCut++;
        return k;
    }

    /**
     * w96 fix1 helper, wired by fix1b (Artisans plan loop, after the W5b branchSkips line, only when ON and MIN_MARGIN is set;
     * on = !crafter2 there, as keep() steps aside): the honest-margin gate for a crafting row with a dragonhide/leather input.
     * minMargin null = no gate (true). Otherwise true only if value(product) - sum(value(in) x amt) >= minMargin.
     * Rows without a d'hide input, other trades, flag off: true.
     */
    static boolean rowOk(boolean on, Integer minMargin, String trade, int product, int[] inIds, int[] inAmts, java.util.function.IntUnaryOperator value) {
        if (!on || minMargin == null || inIds == null || !"crafting".equalsIgnoreCase(trade)) return true;
        boolean d = false; for (int in : inIds) if (dhide(in)) d = true;
        if (!d) return true;
        long in = 0; for (int k = 0; k < inIds.length; k++) in += (long) value.applyAsInt(inIds[k]) * inAmts[k];
        return value.applyAsInt(product) - in >= minMargin;
    }

    /**
     * w96 fix2 (ab96 FAIL, the test notes; p42-docs/the design notes s3): the d'hide
     * armour rows (any row with a dragon LEATHER input; tanning a hide is not capped) drained the crafter wallet on unsold bodies
     * and cut its other crafting 41%. With ON, crafter2 off: at most CAP_HOUR d'hide items per rolling hour (world, counted when
     * buyInputs takes the inputs) and one plan's d'hide batch may cost at most WALLET_PCT % of the crafter's purse at plan time
     * (guide value of the inputs). Flag off: never called.
     */
    static final int CAP_HOUR = Math.max(0, Math.min(100, Integer.getInteger("bots.craft.dhideKeep.capHour", 3)));
    static final int WALLET_PCT = Math.max(0, Math.min(100, Integer.getInteger("bots.craft.dhideKeep.walletPct", 20)));
    static long hourStart; static int madeHour; // rolling-hour window of d'hide items taken into a batch (Artisans is synchronized around both calls)
    static volatile int capCuts; // plan scans where the cap or the wallet share lowered a d'hide row's batches (calls, not batches)

    static boolean leatherRow(String trade, int[] inIds) {
        if (inIds == null || !"crafting".equalsIgnoreCase(trade)) return false;
        for (int in : inIds) if (leather(in)) return true;
        return false;
    }
    static void roll(long now) { if (now - hourStart >= 3_600_000L) { hourStart = now; madeHour = 0; } }

    /** Batches a d'hide armour row may plan: min(times, items left this hour / amount, WALLET_PCT % of purse / batch cost); purse < 0 = no wallet guard. */
    static int capTimes(boolean on, String trade, int[] inIds, int[] inAmts, int amount, int times, long purse, long now, java.util.function.IntUnaryOperator value) {
        return capTimes(on, trade, inIds, inAmts, amount, times, purse, now, value, CAP_HOUR, WALLET_PCT);
    }
    static int capTimes(boolean on, String trade, int[] inIds, int[] inAmts, int amount, int times, long purse, long now, java.util.function.IntUnaryOperator value, int capHour, int walletPct) {
        if (!on || times <= 0 || !leatherRow(trade, inIds)) return times;
        roll(now);
        long t = Math.min(times, Math.max(0, capHour - madeHour) / Math.max(1, amount));
        if (purse >= 0) {
            long cost = 0; for (int k = 0; k < inIds.length; k++) cost += (long) Math.max(1, value.applyAsInt(inIds[k])) * inAmts[k];
            t = Math.min(t, purse * walletPct / 100 / Math.max(1, cost));
        }
        if (t < times) capCuts++;
        return (int) Math.max(0, t);
    }
    /** buyInputs took the inputs for items d'hide armour pieces: count them against this hour's cap. */
    static void made(boolean on, String trade, int[] inIds, int items, long now) {
        if (!on || !leatherRow(trade, inIds)) return;
        roll(now); madeHour += Math.max(0, items);
    }

    /** Hourly [W3] line suffix: empty with the flag off (the line stays byte-identical). */
    static String tail() { return ON ? " dhideKeep=" + N + " dhideKeepCut=" + keepCut + (MIN_MARGIN != null ? " dhideMinMargin=" + MIN_MARGIN + " dhideMarginSkip=" + marginSkips : "")
            + " dhideCapHour=" + CAP_HOUR + " dhideWalletPct=" + WALLET_PCT + " dhideMadeHour=" + madeHour + " dhideCapCut=" + capCuts : ""; }
}
