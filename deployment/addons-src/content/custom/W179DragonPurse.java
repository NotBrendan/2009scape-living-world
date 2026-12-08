package content.custom;

/**
 * w179 bots.prayer.dragonPurse (the test notes), default off; effective only with bots.prayer.ladder.
 *
 * Affordability instead of fixed purse floors, for the W48 ladder's bought runs:
 *  1. budget: W48Prayer.budget keeps KEEP (1,000 gp) instead of RESERVE (5,000 gp), so a bot with 1,001-5,000 gp (the live
 *     norm, ~0.8-2.6k a bot) gets a budget (25% of the purse, at most purse - KEEP) instead of 0.
 *  2. rich rungs: dragon / baby dragon bones need DRAGON_PURSE (100,000 gp); a bot under it may still take them when the run's
 *     real cost (n x Exchange price) leaves >= KEEP gp.
 * Everything else in the pick (run cap, hour caps, KEEP_STOCK, ceilings, the big-bones rung) is W48Prayer's own and unchanged.
 * Coin class: TRANSFER (Ledger.consume pays the sellers). Static init touches no engine class and draws no RNG.
 */
public final class W179DragonPurse {
    private W179DragonPurse() { }

    static final String FLAG = "bots.prayer.dragonPurse";
    static final boolean ON = Boolean.getBoolean(FLAG) && W48Prayer.ON;
    /** Coins the purse must still hold after a bought run (replaces RESERVE in the budget, and gates the rich rungs). */
    static final long KEEP = Math.max(0, Long.getLong(FLAG + ".keep", 1_000L));

    /** fix2: gp a world may spend on W179-enabled buys (budget path + dragon rung) in one clock hour; money-safe once bone prices are real. */
    static final long GP_CAP = Math.max(0, Long.getLong(FLAG + ".gpCap", 6_000L));

    /** Can a bot holding coins pay cost and keep keep gp. */
    static boolean affords(long coins, long cost, long keep) { return cost > 0 && coins - cost >= keep; }
    /** The reserve W48Prayer.budget keeps: KEEP with the lever, else W48's own. */
    static long reserve(long w48Reserve) { return ON ? KEEP : w48Reserve; }
    static long hourNow() { return System.currentTimeMillis() / 3_600_000L; }
    /** gp the hour's cap has left. */
    static synchronized long gpLeft(long hour) { roll(hour); return Math.max(0, GP_CAP - hourGp); }
    /** F1 fix: the purses whose budget the lever lifts - W48's own budget is bound by the reserve (coins - RESERVE under the run cap and
     *  the purse share), i.e. coins <= RESERVE and the 5,001-6,666 gp band at 25%. Their W179 buys are capped and counted. */
    static boolean lifted(long coins, int prayer, long w48Reserve) {
        long cap = W48Prayer.rich(coins) ? Math.max(W48Prayer.RUN_CAP, W48Prayer.RICH_RUN_CAP) : W48Prayer.RUN_CAP;
        return coins - w48Reserve < Math.min(cap, Math.max(0, coins) * W48Prayer.pursePct(prayer) / 100);
    }
    /** W48Prayer.budget: the hour a lifted purse (lifted()) may spend; anyone else: h unchanged. A cap at 0 counts capped. */
    static long hourLeft(long coins, int prayer, long w48Reserve, long h) {
        if (!ON || !lifted(coins, prayer, w48Reserve)) return h;
        long left = gpLeft(hourNow());
        if (left <= 0) capped();
        return Math.min(h, left);
    }
    /** The dragon rung for a bot under the purse: 0 = allowed, 1 = refused (cannot pay and keep KEEP), 2 = capped (over the hour's gp). */
    static int gate(long coins, long cost) {
        if (!affords(coins, cost, KEEP)) return 1;
        return cost > gpLeft(hourNow()) ? 2 : 0;
    }
    /** W48Prayer.bought: may a bot under the purse take this rich-rung run; a refusal is counted when count (a real pick). */
    static boolean pass(long coins, long cost, boolean count) { int g = gate(coins, cost); if (g != 0 && count) refuse(g); return g == 0; }
    /** Counts a gate refusal (1 refused, 2 capped). */
    static void refuse(int why) { if (why == 2) capped(); else refuse(); }
    /** Which W179 rule a bought run needed, or null (W48's own rules would have bought it too). */
    static String tag(int kind, boolean rich, long coins, int prayer, long w48Reserve) {
        if (kind < W48Prayer.RICH && !rich) return "dragon";
        if (lifted(coins, prayer, w48Reserve)) return "budget";
        return null;
    }

    // ------------------------------------------------------------------ counters (one world)
    static int buys, refused, dragon, baby, budget, capped;
    static long units, gp, hourKey = -1; static int hourBuys, hourCapped; static long hourGp;

    /** W48Prayer.bought: a rich rung the purse could not afford (counted only on a real pick). */
    static synchronized void refuse() { refused++; }
    static synchronized void capped() { capped++; hourCapped++; }

    /** A new clock hour: prints the hour line for the one that ended (if anything happened in it) and resets the hour counters. */
    static synchronized void roll(long hour) {
        if (hour == hourKey) return;
        if (hourKey >= 0 && (hourBuys > 0 || hourCapped > 0)) System.out.println(hourLine());
        hourKey = hour; hourBuys = 0; hourGp = 0; hourCapped = 0;
    }
    static synchronized String hourLine() {
        return "[W179] hour " + hourKey + " buys=" + hourBuys + " gp=" + hourGp + "/" + GP_CAP + " capped=" + hourCapped + " total buys=" + buys + " gp=" + gp + " capped=" + capped + " refused=" + refused;
    }

    /** A bought run that needed a W179 rule: counts it and returns the line. */
    static synchronized String bought(String tag, String bot, long hour, int kind, int n, long paid, long purse) {
        roll(hour);
        buys++; hourBuys++; units += n; gp += paid; hourGp += paid;
        if ("dragon".equals(tag)) { if (kind == W48Prayer.DRAGON) dragon++; else baby++; } else budget++;
        return line(tag, bot, n, W48Prayer.KIND[kind], paid, purse, hourBuys, hourGp, buys, gp);
    }

    static String line(String tag, String bot, int n, String bone, long paid, long purse, int hBuys, long hGp, int all, long allGp) {
        return "[W179] " + tag + " " + bot + " buys " + n + " x " + bone + " for " + paid + " gp (purse " + purse + ", hour " + hBuys + " buys " + hGp + " gp, total " + all + " buys " + allGp + " gp)";
    }

    static synchronized String state() {
        return "buys=" + buys + " units=" + units + " gp=" + gp + " dragon=" + dragon + " baby=" + baby + " budget=" + budget + " refused=" + refused + " capped=" + capped;
    }
}
