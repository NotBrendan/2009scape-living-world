package content.custom;

import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.node.item.Item;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * w60-alch-enchant-fire (the test notes, from phaseB-diag-A.md section 2): the never-fire lane for
 * bots.magic.alchAll and bots.magic.enchant. Both parents are live, so each fix sits behind its parent AND a default-off sub-flag:
 *   bots.magic.alchAll.fix1  highAlch: a bow over its shelf target (not 3x surplus), alch >= the bow's guide (the nature rune is
 *                            the training cost, as players), n sized to the purse, the day cap booked on the gross minted coins,
 *                            one "[Magic] alch <bot> skipped: <reason>" line per refusal (the 10-min nextAlch pacing).
 *   bots.magic.enchant.fix1  Artisans.buyInputs: a CRAFTING batch the purse can't cover shrinks to what it can (min 1) instead
 *                            of waiting for sales forever; w8Enchant: one "[W8] enchant <bot> skipped: <reason>" line per refusal.
 * Static init reads system properties only (and starts the hour timer with a flag on). No RNG anywhere in this class.
 */
final class W60Fire {
    private W60Fire() { }

    static final boolean ALCH = Boolean.getBoolean("bots.magic.alchAll") && Boolean.getBoolean("bots.magic.alchAll.fix1");
    static final boolean ENCH = Boolean.getBoolean("bots.magic.enchant") && Boolean.getBoolean("bots.magic.enchant.fix1");
    /** w72 (-Dbots.magic.alchAll.fix2, needs alchAll + alchAll.fix1; default off): most casts first in alchPick, and a Magic 55+ bot under SAVE gp walks instead of a convenience teleport. */
    static final boolean ALCH2 = ALCH && Boolean.getBoolean("bots.magic.alchAll.fix2");
    static final long SAVE = Long.getLong("bots.magic.alchAll.fix2.save", 1000);
    static final int ALCH_LEVEL = 55;
    /** The teleport reasons a saving mage gives up (Ledger.payTeleport's why: named reasons and callerKind's "Class$Inner.method"). Never a flee, rescue, sea crossing, stranded-home or anything else. */
    static final java.util.Set<String> SAVE_WHYS = java.util.Collections.unmodifiableSet(new java.util.HashSet<>(java.util.Arrays.asList("artisan-home", "artisan-bank", "SmartAdventurers$Brain.loiter")));
    static volatile int alchSaves;
    static final boolean ANY = ALCH || ENCH;
    static final long KEEP = 300, SKIP_GAP = 10 * 60_000L;
    static final int ALCH_MAX = 10, NAT_FLOOR = 60, FIRE = 554, NAT = 561;

    static volatile int alchPlans, alchSkips, alchPurse, alchDayBooked, alchDayRefused, enchSkips, shrinks, shrinkRefused;
    static volatile long alchDayGp;

    static {
        if (ANY) { // the hour line only with a lane flag on (own daemon timer, like W50Look's)
            long ms = Long.getLong("w60.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w60-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String hourLine() {
        return "[W60] hour: alchPlans=" + alchPlans + " alchSkips=" + alchSkips + (ALCH ? " alchPurse=" + alchPurse : "") + (ALCH2 ? " save=" + alchSaves : "") + " alchDayBooked=" + alchDayBooked + " alchDayGp=" + alchDayGp
                + " alchDayRefused=" + alchDayRefused + " enchSkips=" + enchSkips + " shrinks=" + shrinks + " shrinkRefused=" + shrinkRefused
                + " flags=" + (ALCH ? "alchAll.fix1 " : "") + (ALCH2 ? "alchAll.fix2 " : "") + (ENCH ? "enchant.fix1" : "");
    }

    // ------------------------------------------------------------------ alch (pure rules)
    /** The player rule: alch a bow when the alch pays at least the bow's guide (the nature rune is what the training costs). */
    static boolean alchOk(int alch, int bowValue) { return alch > 0 && alch >= bowValue; }
    /** Casts the purse buys: (coins - 300) / one cast's cost, at most 10; 0 = not even one. */
    static int nFromPurse(long coins, long castCost) {
        if (castCost <= 0) return 0;
        return (int) Math.max(0, Math.min(ALCH_MAX, (coins - KEEP) / castCost));
    }
    /** One cast's cost: the bow, a nature rune and, without a fire staff, five fire runes (each at the higher of guide and consume's price). */
    static long castCost(int bowP, int natP, int fireP, boolean fireStaff) { return (long) bowP + natP + (fireStaff ? 0 : 5L * fireP); }

    /**
     * The bow and the casts, or null with the reason in why. Per bow: stock over its shelf floor (w70: target - ALCH_MAX:
     * fletchers fill only TO target, so "over target" never came true; a full shelf may be alched down by one batch and the
     * fletcher refills it; w71 D5: never under half the target, so a small shelf, target 10 or less, is not emptied), alch >= guide,
     * the purse, the fire runes (no fire staff), the day's room on gross minted coins.
     * w71 D6: of the bows that pass, the best alch margin wins (alch - one cast's cost), ties by the larger spare, then by order
     * (was: the first that passes, so with every shelf at target id 839, alch 48, won every batch). Every cap is as before.
     * Returns {index into bows, n}.
     */
    static int[] alchPick(int[] bows, int[] stock, int[] target, int[] bowP, int[] alchV, int natStock, int natP, int fireStock, int fireP,
                          boolean fireStaff, long coins, long dayLeft, StringBuilder why) {
        return alchPick(bows, stock, target, bowP, alchV, natStock, natP, fireStock, fireP, fireStaff, coins, dayLeft, why, false);
    }
    /** w72 (alchAll.fix2): castsFirst = the bow with the most casts for the purse wins, then the margin, then the spare (a rich mage, n = 10 on every bow, still picks by margin); false = w71 D6 as is. */
    static int[] alchPick(int[] bows, int[] stock, int[] target, int[] bowP, int[] alchV, int natStock, int natP, int fireStock, int fireP,
                          boolean fireStaff, long coins, long dayLeft, StringBuilder why, boolean castsFirst) {
        if (natStock < NAT_FLOOR) { why.append("nature runes in stock ").append(natStock).append(" < ").append(NAT_FLOOR); return null; }
        int over = 0, cheap = 0; String purse = null, fire = null, day = null;
        int bi = -1, bn = 0, bSpare = 0; long bMargin = 0;
        for (int i = 0; i < bows.length; i++) {
            int spare = stock[i] - floor(target[i]);
            if (spare < 1) continue;
            over++;
            if (!alchOk(alchV[i], bowP[i])) continue;
            cheap++;
            long cost = castCost(bowP[i], natP, fireP, fireStaff);
            int n = Math.min(nFromPurse(coins, cost), spare);
            if (n < 1) { if (purse == null) purse = "coins " + coins + " gp, one cast needs " + cost + " + " + KEEP + " kept"; continue; }
            if (!fireStaff) { n = Math.min(n, (fireStock - 50) / 5); if (n < 1) { if (fire == null) fire = "fire runes in stock " + fireStock + " (no fire staff)"; continue; } }
            if (alchV[i] > 0) n = (int) Math.min(n, Math.max(0, dayLeft) / alchV[i]);
            if (n < 1) { if (day == null) day = "day cap: " + Math.max(0, dayLeft) + " gp left"; continue; }
            long margin = alchV[i] - cost;
            if (castsFirst ? bi < 0 || n > bn || n == bn && (margin > bMargin || margin == bMargin && spare > bSpare) : bi < 0 || margin > bMargin || margin == bMargin && spare > bSpare) { bi = i; bn = n; bSpare = spare; bMargin = margin; }
        }
        if (bi >= 0) return new int[]{bi, bn};
        if (purse != null) why.append(purse);
        else if (fire != null) why.append(fire);
        else if (day != null) why.append(day);
        else if (over == 0) why.append("no bow over its shelf floor (target - ").append(ALCH_MAX).append(", never under half)");
        else why.append("alch under guide for all ").append(over).append(" bows over the floor");
        return null;
    }

    /** w71 D5: the shelf floor alching stops at: target - ALCH_MAX, and at least half the target (rounded up) stays for the bots that buy from the shelf. */
    static int floor(int target) { return Math.max(0, Math.max(target - ALCH_MAX, (target + 1) / 2)); }

    // ------------------------------------------------------------------ alch (hooks)
    static int price(int id) { return Math.max(MarketBrain.value(id), Ledger.price(id)); }
    static boolean fireStaff(Player bot) {
        Item w = null; try { w = bot.getEquipment().get(3); } catch (Throwable ignored) { }
        return w != null && (w.getId() == 1387 || w.getId() == 1393 || w.getId() == 1401 || w.getId() == 3053 || w.getId() == 3054);
    }
    /** highAlch, flag on: {bow id, n}, or null after one skip line (highAlch's nextAlch is already 10 min on). */
    static int[] alchPlan(Player bot, int[] bows) {
        int L = bows.length; int[] stock = new int[L], target = new int[L], bowP = new int[L], alchV = new int[L];
        for (int i = 0; i < L; i++) {
            stock[i] = MarketBrain.stockOf(bows[i]); target[i] = MarketBrain.target(bows[i]); bowP[i] = price(bows[i]);
            try { alchV[i] = core.cache.def.impl.ItemDefinition.forId(bows[i]).getAlchemyValue(true); } catch (Throwable ignored) { }
        }
        long coins = Ledger.Wallet.coins(bot);
        long dayLeft = Ledger.ALCH_DAILY_CAP - dayUsed(new java.text.SimpleDateFormat("yyyyMMdd").format(new java.util.Date()), Ledger.alchDay, Ledger.alchedToday); // review fix: a new day reads 0 used (alchRoom, which resets it, is only reached after this check passes)
        StringBuilder why = new StringBuilder();
        int[] p = alchPick(bows, stock, target, bowP, alchV, MarketBrain.stockOf(NAT), price(NAT), MarketBrain.stockOf(FIRE), price(FIRE), fireStaff(bot), coins, dayLeft, why, ALCH2); // w72: most casts first with alchAll.fix2
        if (p == null) { alchSkips++; if (purseWhy(why)) alchPurse++; System.out.println("[Magic] alch " + bot.getUsername() + " skipped: " + why); return null; }
        alchPlans++;
        System.out.println("[W60] alch plan " + bot.getUsername() + ": " + p[1] + " x " + bows[p[0]] + " (stock " + stock[p[0]] + ", floor " + floor(target[p[0]]) + ")"); // w70: the one line only fix1 prints on a pick
        return new int[]{bows[p[0]], p[1]};
    }
    /** w70: is this skip reason the mage's purse (alchPick's "coins N gp, one cast needs ..." line)? Counted as alchPurse in the hour line. */
    static boolean purseWhy(CharSequence why) { return why != null && why.toString().startsWith("coins "); }

    // ------------------------------------------------------------------ w72: the teleport reserve (alchAll.fix2)
    /** Pure: does a mage keep its coins for a cast instead of paying this teleport? On, Magic 55+, under save gp, and only a convenience reason. */
    static boolean saveSkip(boolean on, int magic, long coins, long save, String why) { return on && magic >= ALCH_LEVEL && coins < save && why != null && SAVE_WHYS.contains(why); }
    /** The lane line (the fire line). */
    static String saveLine(String name, long coins, String why) { return "[W60] alch save " + name + " keeps " + coins + " gp for a cast: walks (" + why + ")"; }
    /** Ledger.payTeleport0 hook (behind ALCH2): true = refuse this fare (the callers' existing "cannot pay": the bot walks). At most one line per bot per 10 min. Never throws. */
    static boolean saveHook(Player p, String why) {
        try {
            if (p == null || !p.isArtificial()) return false;
            long coins = Ledger.Wallet.coins(p);
            if (!saveSkip(ALCH2, p.getSkills().getStaticLevel(Skills.MAGIC), coins, SAVE, why)) return false;
            alchSaves++;
            if (skipDue(SKIP_AT, "s:" + p.getUsername(), System.currentTimeMillis())) System.out.println(saveLine(p.getUsername(), coins, why));
            return true;
        } catch (Throwable t) { return false; }
    }
    /** Coins booked today: Ledger.alchedToday only while Ledger.alchDay is today (alchRoom's own rollover rule, same date format). */
    static long dayUsed(String today, String alchDay, long alchedToday) { return today.equals(alchDay) ? alchedToday : 0; }
    /** The day cap booked on the gross minted coins (the old line books alch - cost, negative under the player rule). */
    static boolean dayBook(Player bot, long gross) {
        if (!Ledger.alchRoom(gross)) { alchDayRefused++; alchSkips++; System.out.println("[Magic] alch " + bot.getUsername() + " skipped: day cap, " + Ledger.alchedToday + " + " + gross + " > " + Ledger.ALCH_DAILY_CAP); return false; }
        alchDayBooked++; alchDayGp += gross; return true;
    }

    // ------------------------------------------------------------------ enchant
    static final Map<String, Long> SKIP_AT = new ConcurrentHashMap<>();
    /** At most one skip line per name and key per 10 min. Pure on the map given. */
    static boolean skipDue(Map<String, Long> at, String key, long now) {
        Long t = at.get(key);
        if (t != null && now - t < SKIP_GAP) return false;
        at.put(key, now); return true;
    }
    static void enchSkip(Player bot, String why) {
        if (!skipDue(SKIP_AT, "e:" + bot.getUsername(), System.currentTimeMillis())) return;
        enchSkips++; System.out.println("[W8] enchant " + bot.getUsername() + " skipped: " + why);
    }
    /** w8Enchant, no row: the stock of each unenchanted amulet the bot's Magic allows. */
    static void enchNoRow(Player bot, int magic, int[] stock) {
        StringBuilder s = new StringBuilder("no unenchanted amulet over ").append(W8Polish.ENCH_STOCK_LEFT).append(" in stock for Magic ").append(magic).append(" (");
        for (int i = 0; i < W8Polish.ENCH.length; i++) s.append(i > 0 ? ", " : "").append(W8Polish.ENCH[i][0]).append('=').append(stock[i]).append(magic >= W8Polish.ENCH[i][2] ? "" : " lvl");
        enchSkip(bot, s.append(')').toString());
    }
    /** w8Enchant, n = 0: which of enchQty's limits closed it. */
    static void enchNoQty(Player bot, int stockRow, int hourUsed, long coins, long unit) {
        String why = stockRow - W8Polish.ENCH_STOCK_LEFT < 1 ? "stock " + stockRow
                : W8Polish.ENCH_HOUR - hourUsed < 1 ? "hour cap " + hourUsed + "/" + W8Polish.ENCH_HOUR
                : "coins " + coins + " gp, a quarter of (coins - 300) under one cast at " + unit + " gp";
        enchSkip(bot, why);
    }

    // ------------------------------------------------------------------ crafter batches
    /** The largest t <= times (>= 1) whose inputs, less what the bank holds, the coins cover at unit prices; 0 = not even one. */
    static int affordableTimes(int times, long coins, int[] unitVal, int[] inAmts, int[] inBank) {
        for (int t = times; t >= 1; t--) {
            long cost = 0;
            for (int k = 0; k < unitVal.length; k++) cost += (long) unitVal[k] * Math.max(0, inAmts[k] * t - inBank[k]);
            if (coins >= cost) return t;
        }
        return 0;
    }
    /** Artisans.buyInputs, a CRAFTING plan: plan.times shrunk to what the purse buys (no change when it already can, or not even one). */
    static void shrinkCrafting(Artisans.Plan plan, Player who) {
        int L = plan.r.inIds.length; int[] val = new int[L], bank = new int[L];
        for (int k = 0; k < L; k++) {
            val[k] = MarketBrain.value(plan.r.inIds[k]);
            try { bank[k] = who.getBank().getAmount(plan.r.inIds[k]); } catch (Throwable ignored) { }
        }
        long coins = Ledger.Wallet.coins(who);
        int t = affordableTimes(plan.times, coins, val, plan.r.inAmts, bank);
        if (t == plan.times) return;
        if (t < 1) {
            shrinkRefused++;
            if (skipDue(SKIP_AT, "c:" + who.getUsername(), System.currentTimeMillis())) System.out.println("[W60] crafter " + who.getUsername() + " can't afford one " + plan.r.name + " with " + coins + " gp");
            return;
        }
        shrinks++;
        System.out.println("[W60] crafter " + who.getUsername() + " " + plan.r.name + " batch " + plan.times + " -> " + t + " (" + coins + " gp)");
        plan.times = t;
    }
}
