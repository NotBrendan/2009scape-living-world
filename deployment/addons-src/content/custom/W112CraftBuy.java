package content.custom;

/**
 * w112 (-Dbots.craft.w62low.buy, default OFF; needs -Dbots.craft.w62low and -Dbots.craft.amulets; the test notes,
 * spec p42-docs/the design notes section 3): the w95 low rows (gold ring 5 / necklace 6 / amulet 8) may buy
 * gold bars (2357) off the EXCHANGE shelf. w95 reads own-bank bars only (its gonogo fix 3), and Crafting 5..23 bots are not
 * smelters, so live the low rows have no bar source. This reverses fix 3 on purpose, under two extra rules:
 *   floor     never buy the shelf below bots.craft.w62low.buyFloor bars (default 100), so superheat and the crafters keep bars;
 *   hour cap  at most bots.craft.w62low.buyPerHour bars an hour, fleet-wide (default 30).
 * Inside those, a bot may take W37Craft.STOCK_PCT (50%) of the shelf, the same share every W37 buyer gets.
 *
 * Money: no pay site here. W95CraftLow passes stockOk to W37Craft.take, which pays the selling bots through the existing
 * Ledger.consume path (coins bot -> bot, no mint); the batch is first trimmed by the unchanged W62Amulets.fit
 * (a quarter of the purse at chargePrice, MIN_PURSE kept). Pure rules + counters only; no engine import, no RNG.
 */
final class W112CraftBuy {
    private W112CraftBuy() { }

    static final boolean ASKED = Boolean.getBoolean("bots.craft.w62low.buy");
    static final boolean ON = W95CraftLow.ON && ASKED;
    static final int FLOOR = Math.max(0, Integer.getInteger("bots.craft.w62low.buyFloor", 100));
    static final int PER_HOUR = Math.max(0, Integer.getInteger("bots.craft.w62low.buyPerHour", 30));
    static volatile int bought, skipFloor, skipCap, skipPoor;
    static long hourStart; static int hourBought;

    static {
        if (ASKED && !ON) System.out.println("[W112] w62low.buy asked but -Dbots.craft.w62low (or -Dbots.craft.amulets) is off: no bars will be bought");
    }

    /** Bars one bot may buy: STOCK_PCT of the shelf, never past the floor, never past what the fleet hour cap has left. */
    static int room(int stock, int floor, int pct, int hourLeft) {
        if (stock <= 0 || hourLeft <= 0) return 0;
        return Math.max(0, Math.min(W37Craft.buyable(stock, pct), Math.min(stock - floor, hourLeft)));
    }

    /** Bars the fleet hour cap still allows (the W62 cap shape: the hour restarts 3,600,000 ms after its first use). */
    static synchronized int hourLeft(long now, int perHour) {
        if (now - hourStart >= 3_600_000L) { hourStart = now; hourBought = 0; }
        return Math.max(0, perHour - hourBought);
    }

    static synchronized void use(int bars) { if (bars > 0) { hourBought += bars; bought += bars; } }

    /**
     * W95CraftLow.plan's read (ON only): the room for this bot; a floor/cap skip is counted only when own bars cannot make a run.
     * MarketBrain's stock is a snapshot, so this hour's bought bars are taken off it first (conservative: the floor holds between snapshots).
     */
    static synchronized int room(int stock, long now, int ownBar) {
        int left = hourLeft(now, PER_HOUR), s = stock - hourBought, n = room(s, FLOOR, W37Craft.STOCK_PCT, left);
        if (n <= 0 && ownBar < W62Amulets.MIN_N) { if (s - FLOOR <= 0) skipFloor++; else if (left <= 0) skipCap++; }
        return n;
    }

    /** Appended to the w95 low suffix of the [W62] hour line (only with ON). */
    static String tail() {
        return " lowBought=" + bought + " lowBuySkip=floor:" + skipFloor + ",cap:" + skipCap + ",poor:" + skipPoor;
    }
}
