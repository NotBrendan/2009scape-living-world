package content.custom;

import core.game.node.entity.player.Player;

/**
 * w87 D4 (the design notes section 6): shop-bought chain inputs, sand and soda ash ONLY.
 * Flag -Dartisans.shopInputs.d4 (default off) is read in Artisans (Artisans.D4), so with it off this class never loads and
 * Artisans.buyInputs runs its train-96 path (the staple test and the L481 pay line are unchanged text).
 *
 * With the flag on, an artisan whose Exchange stock of bucket of sand (1783) or soda ash (1781) is short (the molten glass
 * row, crafting 1775) may buy the shortfall from a shop through the existing Artisans shop branch (the one existing pay site),
 * only if admit() says so:
 *   - fleet-wide shop-input gp this hour + this buy <= capHour (-Dartisans.shopInputs.d4.capHour, default 5000 gp);
 *   - this bot's gp this hour + this buy <= BOT_CAP (500 gp), and its buys this hour < BOT_BUYS (10, under CoinWatch maxPaid 25);
 *   - fleet buys this hour < buysHour (-Dartisans.shopInputs.d4.buysHour, default 40, under CoinWatch maxKind 60);
 *   - the bot keeps its broke floor: coins - batch cost - pending shop gp - this buy >= FLOOR (SmartAdventurers.Brain.BROKE_LINE,
 *     400 gp), so a bot under the floor never shop-buys.
 * A refusal makes buyInputs return false before anything is taken or paid (the recipe is skipped; the artisan's normal
 * bank wait follows, no retry loop). Spend is booked only after that pay returned true (book/paid), under ONE CoinWatch
 * kind, KIND = "shop-input", with a "[Paid] <bot> shop-input <gp> gp" line per buy.
 * Lines: one "[W87] flags: ..." at load; "[W87] hour: buys=N gp=N refusedByCap=N brokeSkips=N ..." each hour (daemon timer).
 */
final class W87Shop {
    static final boolean ON = Boolean.getBoolean("artisans.shopInputs.d4");
    static final long CAP_HOUR = Math.max(0L, Long.getLong("artisans.shopInputs.d4.capHour", 5000L)); // fleet-wide gp an hour
    static final long BOT_CAP = 500; // gp per bot per hour (first step, go/no-go section 6)
    static final int BOT_BUYS = 10; // buys per bot per hour (CoinWatch per-bot paid alarm is 25)
    static final int BUYS_HOUR = Math.max(0, Integer.getInteger("artisans.shopInputs.d4.buysHour", 40)); // fleet buys an hour (CoinWatch per-kind alarm is 60)
    static final int FLOOR = SmartAdventurers.Brain.BROKE_LINE; // compile-time constant (400): SmartAdventurers is not loaded
    static final long HOUR_MS = Math.max(60_000L, Long.getLong("artisans.shopInputs.d4.hourMs", 3_600_000L));
    static final String KIND = "shop-input";
    static final int SODA_ASH = 1781, SAND = 1783;
    static final java.util.Set<Integer> ALLOW = java.util.Collections.unmodifiableSet(new java.util.HashSet<>(java.util.Arrays.asList(SODA_ASH, SAND)));

    static final int OK = 0, CAP = 1, BROKE = 2;
    // the cap window (clock hour of HOUR_MS) and its spend
    static long window = -1, fleetGp, fleetBuys;
    static final java.util.Map<String, long[]> BOT = new java.util.HashMap<>(); // bot -> {gp, buys} this window
    // counters since the last hour line, and totals
    static long buys, gp, refusedByCap, brokeSkips, totalBuys, totalGp;

    static {
        if (ON) {
            System.out.println(flagsLine());
            java.util.Timer t = new java.util.Timer("w87-hour", true);
            t.scheduleAtFixedRate(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, HOUR_MS, HOUR_MS);
        }
    }

    static String flagsLine() {
        return "[W87] flags: d4=" + ON + " capHour=" + CAP_HOUR + " botCap=" + BOT_CAP + " botBuys=" + BOT_BUYS + " buysHour=" + BUYS_HOUR
                + " floor=" + FLOOR + " allow=" + SODA_ASH + "," + SAND + " kind=" + KIND + " hourMs=" + HOUR_MS;
    }

    /** True for an input only D4 lets a shop sell: on the allow-list and not already a shop staple (staples keep the old path, uncapped). */
    static boolean d4(int id, boolean staple) { return !staple && ALLOW.contains(id); }

    static void roll(long now) {
        long w = now / HOUR_MS;
        if (w != window) { window = w; fleetGp = 0; fleetBuys = 0; BOT.clear(); }
    }

    /** May this bot buy gp of a D4 input now? Books nothing; counts a refusal. coins = its purse, committed = the batch's
     *  Exchange cost plus shop gp already admitted for this batch. No pending batch inputs (see the 7-arg form). */
    static synchronized int admit(String bot, long coins, long committed, long gpNow, long now) {
        return admit(bot, coins, committed, 0, 0, gpNow, now);
    }

    /** w87b (review F1): pendingGp / pendingBuys = the D4 shop gp and buys already admitted for this same batch (not yet
     *  booked, since nothing is paid before every input is admitted). They count against every cap, so a batch is admitted
     *  only if ALL its shop inputs fit: per bot gp <= BOT_CAP and buys <= BOT_BUYS, fleet gp <= CAP_HOUR and buys <= BUYS_HOUR. */
    static synchronized int admit(String bot, long coins, long committed, long pendingGp, int pendingBuys, long gpNow, long now) {
        roll(now);
        if (coins - committed - gpNow < FLOOR) { brokeSkips++; return BROKE; }
        if (!fits(bot, pendingGp + gpNow, pendingBuys + 1)) { refusedByCap++; return CAP; }
        return OK;
    }

    /** Would gp more shop gold in n more buys stay under all four hour caps (booked spend + this)? Books and counts nothing. */
    static synchronized boolean fits(String bot, long gp, int n) {
        long[] b = BOT.get(bot); long bGp = b == null ? 0 : b[0], bBuys = b == null ? 0 : b[1];
        return fleetGp + gp <= CAP_HOUR && bGp + gp <= BOT_CAP && fleetBuys + n <= BUYS_HOUR && bBuys + n <= BOT_BUYS;
    }

    /** Artisans' hook (check loop): admit, true = go on. pendingGp / pendingBuys = this batch's D4 inputs admitted so far. */
    static boolean admit(Player who, long coins, long committed, long pendingGp, int pendingBuys, long gpNow) {
        return admit(who.getUsername(), coins, committed, pendingGp, pendingBuys, gpNow, System.currentTimeMillis()) == OK;
    }

    /** w87b (review F2): the batch count for a plan whose D4 inputs are bounded by the hour caps instead of Exchange stock.
     *  unitGp[k] = shop price of one unit of input k (0 = not a D4 input, ignored), amts[k] = per batch, avail[k] = Exchange
     *  units usable. Returns the largest t <= times whose shop shortfall (sum max(0, t x amt - avail) x unitGp, one buy per
     *  short input) fits(); 0 = none fits (the plan is skipped). Books and counts nothing. */
    static synchronized int clamp(String bot, long[] unitGp, int[] amts, int[] avail, int times, long now) {
        roll(now);
        for (int t = times; t > 0; t--) {
            long g = 0; int n = 0;
            for (int k = 0; k < amts.length; k++) {
                if (unitGp[k] <= 0) continue;
                long shortK = Math.max(0L, (long) t * amts[k] - Math.max(0, avail[k]));
                if (shortK > 0) { g += shortK * unitGp[k]; n++; }
            }
            if (n == 0 || fits(bot, g, n)) return t;
        }
        return 0;
    }

    /** Artisans' choose() hook: clamp() at the shop prices buyInputs will pay (max(1, value) a unit). choose() plans for a
     *  trade, not a bot, so the per-bot caps are those of a bot with nothing booked this hour (bot = null); this bot's own
     *  booked spend is enforced by admit() in buyInputs (refused = recipe skipped, the normal bank wait). */
    static int clamp(int[] ids, int[] amts, int[] avail, boolean[] d4, int times) {
        long[] unitGp = new long[ids.length];
        for (int k = 0; k < ids.length; k++) if (d4[k]) unitGp[k] = Math.max(1, MarketBrain.value(ids[k]));
        return clamp(null, unitGp, amts, avail, times, System.currentTimeMillis());
    }

    /** Books a buy whose pay already succeeded. */
    static synchronized void book(String bot, long paid, long now) {
        roll(now);
        fleetGp += paid; fleetBuys++;
        long[] b = BOT.computeIfAbsent(bot, k -> new long[2]); b[0] += paid; b[1]++;
        buys++; gp += paid; totalBuys++; totalGp += paid;
    }

    /** Artisans' hook, right after the L481 pay line returned (the pay succeeded): book, one CoinWatch kind, one [Paid] line. */
    static void paid(Player who, int id, int n, long paid) {
        book(who.getUsername(), paid, System.currentTimeMillis());
        CoinWatch.paid(who, KIND);
        System.out.println("[Paid] " + who.getUsername() + " " + KIND + " " + paid + " gp (" + n + " x " + MarketBrain.name(id) + ", D4)");
    }

    /** Unit tests: a clean window and counters. */
    static synchronized void resetForTest() { window = -1; fleetGp = 0; fleetBuys = 0; BOT.clear(); buys = 0; gp = 0; refusedByCap = 0; brokeSkips = 0; totalBuys = 0; totalGp = 0; }

    static synchronized String hourLine() {
        String s = "[W87] hour: buys=" + buys + " gp=" + gp + " refusedByCap=" + refusedByCap + " brokeSkips=" + brokeSkips
                + " totalBuys=" + totalBuys + " totalGp=" + totalGp + " capHour=" + CAP_HOUR;
        buys = 0; gp = 0; refusedByCap = 0; brokeSkips = 0;
        return s;
    }
}
