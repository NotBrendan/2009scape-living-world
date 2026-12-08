package content.custom;

/**
 * w48-prayer (the test notes, 2026-11-25): -Dbots.prayer.ladder, default OFF (uses the bone run of -Dbots.prayerRun
 * and, for the low prayers, the fight hook of the live -Dbots.prayer.stat). Ordinary bots train Prayer the way a 2009
 * player did: bury what they have, buy big bones (dragon bones with a rich purse) on the Grand Exchange, and use the
 * first boost prayers as soon as the level gives them. Pure rules and counters only (no engine class at class init) for
 * TestW48Prayer; the engine side is W48Hooks. With the flag off nothing here is called past a constant-false test: no
 * line, no counter, no RNG draw.
 *
 * Why (q71-q73 OFF arms, 180 min, ~60 bots each): 14-18 bone runs and about 200 bones a world, every one from the bank,
 * 0 bought. The run is a 1-in-4 roll, buys only a surplus and only standing at the Exchange, spends a tenth of the purse
 * and knows two bones. No public altar takes bones in this engine (BoneOfferPlugin is the player's own house altar;
 * PrayerAltarListener only recharges points), so the ladder buries. Stat prayers start at Prayer 13.
 *
 *   1 turn     every EVERY-th trip end (EVERY_HIGH-th from Prayer 43) of a bot under GOAL that stands at a bank is a
 *              prayer turn: its own counter and a name offset, no RNG. The turn waits until a run starts; GAP_MIN
 *              minutes between a bot's runs.
 *   2 banked   the bot's own banked bones first, any kind the engine buries (dragon, baby dragon, big, bat, wolf,
 *              ordinary), the kind worth the most XP as a pack; a pack must be worth MIN_XP (five ordinary bones).
 *   3 bought   else bones from bot stock at the Grand Exchange (Ledger.consume pays the seller at the guide price):
 *              big bones for anyone, dragon and baby dragon bones for a purse of DRAGON_PURSE; the kind that gives
 *              the most XP for the budget, never above the price ceiling of bots.prayerRun.market, KEEP_STOCK left
 *              for players. Away from the Exchange with nothing banked: a walk there (TRIP_REACH tiles at most, only
 *              for a purchase worth TRIP_MIN_XP, and the walk takes one of the hour's HOUR_RUNS), the purchase is
 *              made on arrival.
 *   4 caps     a run costs at most RUN_CAP gp (RICH_RUN_CAP for a dragon purse) and PURSE_PCT % of the purse
 *              (PURSE_PCT_HIGH from Prayer 43) and leaves RESERVE gp; the world's ladder buys at most HOUR_BONES bones
 *              for HOUR_CAP gp in HOUR_RUNS bought runs an hour, inside the bone run's own 300 bones an hour.
 *   5 bury     the bone run's own state machine (one bone every 2 ticks through the engine's Bury option).
 *   6 prayers  only with -Dbots.prayer.ladder.lowPrayers=true (default off): Prayer 4-12, in a fight: Burst of Strength
 *              (4) and Clarity of Thought (7) for melee, Sharp Eye (8) for rangers, Mystic Will (9) for mages, spending
 *              only the points above LOW_KEEP (3); from 13 the stat prayers of bots.prayer.stat take over.
 */
final class W48Prayer {
    private W48Prayer() { }

    static final String FLAG = "bots.prayer.ladder";
    static final boolean ON = Boolean.getBoolean(FLAG);

    static final int EVERY = Math.max(1, Integer.getInteger(FLAG + ".every", 2));
    static final int EVERY_HIGH = Math.max(1, Integer.getInteger(FLAG + ".everyHigh", 4));
    static final int GAP_MIN = Math.max(1, Integer.getInteger(FLAG + ".gapMin", 20));
    /** The ladder stops here (the bone run's own stop, PrayerRun.MAX_PRAYER). */
    static final int GOAL = Math.max(2, Math.min(99, Integer.getInteger(FLAG + ".goal", 70)));
    /** Protect from Melee: under it a bot is keen (more turns, a bigger share of the purse). */
    static final int KEEN_BELOW = 43;
    static final long RESERVE = Math.max(0, Long.getLong(FLAG + ".reserve", 5_000L));
    static final int PURSE_PCT = Math.max(1, Math.min(100, Integer.getInteger(FLAG + ".pursePct", 25)));
    static final int PURSE_PCT_HIGH = Math.max(1, Math.min(100, Integer.getInteger(FLAG + ".pursePctHigh", 10)));
    static final long RUN_CAP = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.cap(FLAG + ".runCap", 5_000L) : Math.max(0, Long.getLong(FLAG + ".runCap", 5_000L)); // w54 F17b
    static final long RICH_RUN_CAP = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.cap(FLAG + ".richRunCap", 20_000L) : Math.max(0, Long.getLong(FLAG + ".richRunCap", 20_000L)); // w54 F17b
    static final long DRAGON_PURSE = Math.max(0, Long.getLong(FLAG + ".dragonPurse", 100_000L));
    static final long HOUR_CAP = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.cap(FLAG + ".hourCap", 20_000L) : Math.max(0, Long.getLong(FLAG + ".hourCap", 20_000L)); // w54 F17b
    static final int HOUR_BONES = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.capInt(FLAG + ".hourBones", 120) : Math.max(0, Integer.getInteger(FLAG + ".hourBones", 120)); // w54 F17b
    static final int HOUR_RUNS = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.capInt(FLAG + ".hourRuns", 6) : Math.max(0, Integer.getInteger(FLAG + ".hourRuns", 6)); // w54 F17b
    static final int KEEP_STOCK = Math.max(0, Integer.getInteger(FLAG + ".keepStock", 20));
    static final int TRIP_REACH = Math.max(1, Integer.getInteger(FLAG + ".tripReach", 300));
    /** A walk to the Exchange is only worth it for a purchase of this much XP (8 big bones). */
    static final int TRIP_MIN_XP = Math.max(0, Integer.getInteger(FLAG + ".tripMinXp", 120));
    /** Buy at any bank (as bots.prayerRun.market does) instead of only at the Grand Exchange. Off: 2009 had no remote buying. */
    static final boolean ANY_BANK = Boolean.getBoolean(FLAG + ".anyBank");
    /** The low boost prayers (rule 6) are OFF unless asked for (review fix 2): nothing refills a bot's points under Prayer 13 yet. */
    static final boolean LOW_PRAYERS = Boolean.getBoolean(FLAG + ".lowPrayers");
    /** Review fix 2: points the low prayers never spend, so the bot reaches Prayer 13 with enough for bots.prayer.stat to start (W6Combat.prayNow wants 3) and so for the altar leg. */
    static final int LOW_KEEP = Math.max(0, Integer.getInteger(FLAG + ".lowKeep", 3));
    /** One run: a pack at most; a pack must be worth five ordinary bones. */
    static final int PACK = 27;
    static final double MIN_XP = 22.5;

    // ------------------------------------------------------------------ the bones (the engine's Bones table: id, XP a bone buried)
    static final int DRAGON = 0, BABY = 1, BIG = 2, BAT = 3, WOLF = 4, NORMAL = 5;
    static final String[] KIND = {"dragon bones", "baby dragon bones", "big bones", "bat bones", "wolf bones", "bones"};
    static final int[] ID = {536, 534, 532, 530, 2859, 526};
    static final double[] XP = {72.0, 30.0, 15.0, 5.3, 4.5, 4.5};
    /** Kinds the ladder buys, best first; the first RICH of them need the dragon purse. */
    static final int[] BUY = {DRAGON, BABY, BIG};
    static final int RICH = 2;
    /** Fallback price ceilings (gp a bone) for a bone without a reference price; dragon, big and ordinary are W5bSkills' own. */
    static final int CEIL_BABY = Math.max(1, Integer.getInteger(FLAG + ".ceilBaby", 1_200));

    static int kindOf(int id) { for (int i = 0; i < ID.length; i++) if (ID[i] == id) return i; return -1; }

    // ------------------------------------------------------------------ the turn
    /** Trip ends between turns at this level: EVERY under Prayer 43, EVERY_HIGH from there. */
    static int every(int prayer) { return prayer < KEEN_BELOW ? EVERY : EVERY_HIGH; }
    /** A stable start in the cycle from the name, so the fleet's turns do not fall on the same trip. */
    static int offset(String name, int every) { return name == null || every <= 1 ? 0 : Math.floorMod(name.toLowerCase(java.util.Locale.ROOT).hashCode() * 31 + 48, every); }
    /** Is the n-th trip end (1-based) a turn. */
    static boolean turnDue(int n, int every, int offset) { return n >= 1 && (every <= 1 || Math.floorMod(n + offset, every) == 0); }

    // ------------------------------------------------------------------ the budget
    /** Share of the purse a run may cost at this level. */
    static int pursePct(int prayer) { return prayer < KEEN_BELOW ? PURSE_PCT : PURSE_PCT_HIGH; }
    static boolean rich(long coins) { return coins >= DRAGON_PURSE; }
    /** Coins one bought run may cost: the run cap (the rich one for a dragon purse), the purse share, the purse less the reserve, what the hour has left. Never negative. */
    static long budget(long coins, int prayer, long hourLeft) {
        long cap = rich(coins) ? Math.max(RUN_CAP, RICH_RUN_CAP) : RUN_CAP;
        long b = Math.min(Math.min(cap, Math.max(0, coins) * pursePct(prayer) / 100), Math.min(coins - W179DragonPurse.reserve(RESERVE), W179DragonPurse.hourLeft(coins, prayer, RESERVE, hourLeft))); // w179: KEEP (1,000) instead of RESERVE, and the hour gp cap, with -Dbots.prayer.dragonPurse
        return Math.max(0, b);
    }

    // ------------------------------------------------------------------ the pick
    /**
     * The banked pick: {kind, n} for the banked kind worth the most XP as one pack (n = min(pack, free, banked)), the
     * better bone on a tie; null when no kind is worth MIN_XP.
     */
    static int[] banked(int[] bank, int free) {
        int best = -1, bn = 0; double bx = 0;
        if (bank != null) for (int i = 0; i < ID.length && i < bank.length; i++) {
            int n = Math.min(Math.min(PACK, free), bank[i]);
            if (n < 1) continue;
            double x = n * XP[i];
            if (x < MIN_XP) continue;
            if (best < 0 || x > bx) { best = i; bn = n; bx = x; }
        }
        return best < 0 ? null : new int[]{best, bn};
    }

    /**
     * The bought pick over BUY: {kind, n, cost} for the kind that gives the most XP inside the budget, the cheaper run on
     * a tie; null = nothing to buy. stock, price and ceil are per BUY row. A kind is skipped when it has no price, is
     * above its ceiling (counted), needs the dragon purse, or fewer bones than MIN_XP is worth would fit. n never passes
     * the pack, the free slots, budget / price, the stock less KEEP_STOCK or the hour's bones.
     */
    static int[] bought(long coins, long budget, int[] stock, int[] price, int[] ceil, int hourBones, int free, boolean count) {
        int best = -1, bn = 0; double bx = 0; long bc = 0;
        if (budget <= 0 || hourBones <= 0 || stock == null || price == null || ceil == null) return null;
        for (int j = 0; j < BUY.length && j < stock.length && j < price.length && j < ceil.length; j++) {
            if (j < RICH && !rich(coins) && !W179DragonPurse.ON) continue; // w179: under the purse only with -Dbots.prayer.dragonPurse (gated by cost below)
            if (price[j] <= 0) continue;
            if (price[j] > ceil[j]) { if (count) overCeil++; continue; }
            long n = Math.min(Math.min(PACK, free), Math.min(budget / price[j], Math.min((long) stock[j] - KEEP_STOCK, hourBones)));
            if (n < 1) continue;
            double x = n * XP[BUY[j]];
            if (x < MIN_XP) continue;
            long cost = n * price[j];
            if (j < RICH && !rich(coins) && !W179DragonPurse.pass(coins, cost, count)) continue; // w179: reached only with the flag on (affordability + the hour gp cap)
            if (best < 0 || x > bx || x == bx && cost < bc) { best = j; bn = (int) n; bx = x; bc = cost; }
        }
        return best < 0 ? null : new int[]{BUY[best], bn, (int) Math.min(Integer.MAX_VALUE, bc)};
    }

    // ------------------------------------------------------------------ the low boost prayers (Prayer 4-12)
    static final int LOW_MIN = 4, LOW_END = 13;
    /** Every low prayer name, for switching off. */
    static final String[] LOW_ALL = {"BURST_OF_STRENGTH", "CLARITY_OF_THOUGHT", "SHARP_EYE", "MYSTIC_WILL"};
    static final String[] NONE = new String[0];
    /** The engine's PrayerType names for a style (0 melee, 1 ranged, 2 magic: W6Combat's) at a Prayer level under 13; none under 4 or from 13. */
    static String[] lowPrayers(int style, int prayer) {
        if (!LOW_PRAYERS || prayer < LOW_MIN || prayer >= LOW_END) return NONE;
        if (style == 1) return prayer >= 8 ? new String[]{"SHARP_EYE"} : NONE;
        if (style == 2) return prayer >= 9 ? new String[]{"MYSTIC_WILL"} : NONE;
        return prayer >= 7 ? new String[]{"BURST_OF_STRENGTH", "CLARITY_OF_THOUGHT"} : new String[]{"BURST_OF_STRENGTH"};
    }
    /** On only in a fight (or the linger after it), and only above the kept points: kept on down to keep + 1, switched on from keep + 3 (no flicker at the line). */
    static boolean lowNow(boolean on, boolean fighting, double points, int keep) { return fighting && (on ? points >= keep + 1 : points >= keep + 3); }

    // ------------------------------------------------------------------ the world's hour (flag on only)
    static long hourKey = -1, hourSpent; static int hourBought, hourRuns;
    static synchronized void roll(long hour) { if (hour != hourKey) { hourKey = hour; hourSpent = 0; hourBought = 0; hourRuns = 0; } }
    /** slot = the caller already holds one of the hour's runs (it walked to the Exchange for this purchase), so a full run count does not shut it out. */
    static synchronized long hourGpLeft(long hour, boolean slot) { roll(hour); return !slot && hourRuns >= HOUR_RUNS ? 0 : Math.max(0, HOUR_CAP - hourSpent); }
    static synchronized int hourBonesLeft(long hour, boolean slot) { roll(hour); return !slot && hourRuns >= HOUR_RUNS ? 0 : Math.max(0, HOUR_BONES - hourBought); }
    /** Review fix 1: an arriving walk holds its run slot only in the hour it set off in. In a later hour its purchase is an ordinary run of that hour: checked against that hour's run count and counted in it. */
    static boolean slotHeld(boolean arrival, long tripHour, long hour) { return arrival && tripHour == hour; }
    /** A walk to the Exchange takes one of the hour's runs when it sets off; false = the hour has none left (no walk). */
    static synchronized boolean tripSlot(long hour) { roll(hour); if (hourRuns >= HOUR_RUNS || hourSpent >= HOUR_CAP || hourBought >= HOUR_BONES) return false; hourRuns++; return true; }
    /** Is a planned purchase {kind, n, cost} worth a walk. */
    static boolean tripWorth(int[] buy) { return buy != null && buy.length >= 2 && buy[0] >= 0 && buy[0] < XP.length && buy[1] * XP[buy[0]] >= TRIP_MIN_XP; }
    /** One bought run: its bones and coins against the hour (and one of its runs, unless a walk took that already). */
    static synchronized void buy(long hour, int bones, long gp, boolean slot) {
        roll(hour); if (!slot) hourRuns++; hourBought += Math.max(0, bones); hourSpent += Math.max(0, gp);
        boughtRuns++; bought += Math.max(0, bones); spent += Math.max(0, gp);
    }

    // ------------------------------------------------------------------ counters (flag on only)
    static final int[] BY_KIND = new int[KIND.length];
    static volatile int turns, runs, bankedRuns, boughtRuns, capped, noSupply, notBank, slots, trips, tripSmall, failed, gaveUp, overCeil, needsRun, lowFights;
    static volatile long bought, spent, buried, xpTenths;
    static synchronized void started(int kind, boolean wasBought) { runs++; if (!wasBought) bankedRuns++; if (kind >= 0 && kind < BY_KIND.length) BY_KIND[kind]++; }
    static synchronized void done(int n, double xp, boolean cut) { buried += Math.max(0, n); xpTenths += Math.round(Math.max(0, xp) * 10); if (cut) gaveUp++; }

    static String line() {
        StringBuilder b = new StringBuilder("[W48] on=[prayerLadder] turns=" + turns + " runs=" + runs + " banked=" + bankedRuns + " boughtRuns=" + boughtRuns + " byBone=");
        for (int i = 0; i < KIND.length; i++) b.append(i == 0 ? "" : ",").append(KIND[i].replace(" bones", "").replace("bones", "ordinary").replace(' ', '_')).append(':').append(BY_KIND[i]);
        return b.append(" bought=").append(bought).append(" spent=").append(spent).append(" buried=").append(buried).append(" xp=").append(xpTenths / 10)
                .append(" capped=").append(capped).append(" noSupply=").append(noSupply).append(" notBank=").append(notBank).append(" slots=").append(slots)
                .append(" trips=").append(trips).append(" tripSmall=").append(tripSmall).append(" failed=").append(failed).append(" gaveUp=").append(gaveUp).append(" overCeil=").append(overCeil)
                .append(" lowFights=").append(lowFights).append(" needsPrayerRun=").append(needsRun).toString();
    }
}
