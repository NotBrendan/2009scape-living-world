package content.custom;

import content.global.skill.crafting.jewellery.JewelleryCrafting;
import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.node.item.Item;
import core.game.world.map.Location;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * w62-amulet-supply (the test notes, from phaseB-diag-B.md section 3 option 1): the supply lane for the live
 * never-fire switches bots.kit.amulets and bots.kitAboveRune's amulet side. Nothing on live made a strung gem amulet, so
 * bots.magic.enchant (and w60's enchant.fix1) never found 1694-1700 in bot stock and kit.amulets never found 1725/1727/1731.
 *
 *   -Dbots.craft.amulets  (new, default OFF; independent of bots.craft.gems): a third W37Craft errand. Crafting 24+, at a bank
 *                         within FURNACE_MAX tiles of a furnace: gold bars + cut gems (own bank first, else bot stock through
 *                         Ledger.consume, the sellers paid) + an amulet mould and balls of wool (bank, bot stock, else a shop at
 *                         the guide price: a coin sink). The bot walks to the furnace, the engine's own JewelleryCrafting.make
 *                         (what the furnace interface calls: its level check, 5-tick pulse, xp) makes the unstrung amulets, the
 *                         bot strings them with the wool (AmuletStringingPlugin's rule: unstrung + wool -> id + 19), walks back
 *                         and the strung amulets go on the Exchange under its name (Ledger.supply; banked while in surplus).
 *
 * It rides on W37Craft: the run is a W37Craft.Run with kind 2 in Brain.w37, so the existing Brain hooks (tick, logout, death,
 * the trip-end plan) carry it. Inputs are paid with the bot's own coins: the whole batch must fit a quarter of the purse and the
 * purse must hold MIN_PURSE (W37Craft's rule), else nothing is bought.
 *
 * Static init reads system properties only (and starts the hour timer with the flag on). No RNG anywhere in this class.
 */
final class W62Amulets {
    private W62Amulets() { }

    static final boolean ON = Boolean.getBoolean("bots.craft.amulets");
    /** w72 (-Dbots.craft.amulets.fix1, needs amulets; default off): a share of bots at Crafting 10..23 take flax turns (spinJob chains them to the wheel) to climb to 24. No random draws. */
    static final boolean FIX1 = ON && Boolean.getBoolean("bots.craft.amulets.fix1");
    static final int FLAX_EVERY = Math.max(1, Integer.getInteger("bots.craft.amulets.fix1.every", 3));
    static final int FLAX_SHARE = Integer.getInteger("bots.craft.amulets.fix1.share", 20);
    static final long LEVEL_GAP = 3_600_000L;
    static volatile int flaxTurns, flaxStarts, levelLines;
    static final Map<String, Long> LEVEL_AT = new java.util.concurrent.ConcurrentHashMap<>();
    static final int KIND = 2;
    static final int GOLD_BAR = 2357, MOULD = 1595, WOOL = 1759;
    /** {cut gem, unstrung amulet, strung amulet, Crafting level} as JewelleryCrafting.JewelleryItem (TestW62Amulets checks the engine's enum). */
    static final int[][] ROWS = {{1607, 1675, 1694, 24}, {1605, 1677, 1696, 31}, {1603, 1679, 1698, 50}, {1601, 1681, 1700, 70}};
    static final String[] NAMES = {"SAPPHIRE_AMULET", "EMERALD_AMULET", "RUBY_AMULET", "DIAMOND_AMULET"};
    static final int MIN_N = 2, MAX_N = 9, FURNACE_MAX = 60, CLICKS = 30, STALL = 15;
    static final long MIN_PURSE = W37Craft.MIN_PURSE, RUN_MS = 8 * 60_000L;
    static final int RUNS_HOUR = Math.max(1, Integer.getInteger("bots.w62.runsPerHour", 6));
    static final int S_WALK = 11, S_MAKE = 12, S_STRING = 13, S_BACK = 14;

    static volatile int runs, made, strung, supplied, banked, looseSupplied, bought, shopBuys, gaveUps;
    static volatile int skipLevel, skipFar, skipNone, skipPoor, skipCap, skipKit;
    static volatile long spent, valueIn, valueOut;
    static long hourStart; static int hourRuns;

    static {
        if (ON) { // the hour line only with the flag on (own daemon timer, as W50Look's)
            long ms = hourMs(Long.getLong("w62.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L));
            java.util.Timer t = new java.util.Timer("w62-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); if (FIX1) System.out.println(flaxHourLine(flaxTurns, flaxStarts, levelLines)); } catch (Throwable ignored) { } } }, ms, ms);
        }
        if (Boolean.getBoolean("bots.craft.amulets.fix1")) { // w75: say once why an asked-for fix1 cannot climb (the a50 pair ran without bots.craft.amulets: 0 turns, 0 lines); nothing read when not asked
            String why = fix1Why(true, ON, W16.SPIN_JOB);
            if (why != null) System.out.println(why);
        }
    }

    /** w75 D5 (as W16.hourMs): Timer.schedule throws on a period <= 0, so -Dw62.hourMs <= 0 is clamped to 1000 ms. */
    static long hourMs(long raw) { return Math.max(1000L, raw); }
    /** w75: the fix1 counter line (with fix1 only): choices that lifted flax, flax jobs started on a turn (= ladder lines), level lines. */
    static String flaxHourLine(int turns, int starts, int lines) { return "[W62] flax hour: turns=" + turns + " starts=" + starts + " lines=" + lines; }
    /** w75: null when fix1 was not asked or has all it needs; else the one boot line naming the missing parent switch. */
    static String fix1Why(boolean asked, boolean amulets, boolean spinJob) {
        if (!asked) return null;
        if (!amulets) return "[W62] fix1 asked but -Dbots.craft.amulets is off: fix1 needs it, no flax turns will be taken";
        if (!spinJob) return "[W62] fix1 on but -Dbots.craft.spinJob is off: flax turns pick flax only (no wheel, no Crafting xp)";
        return null;
    }

    static String hourLine() {
        return "[W62] hour: runs=" + runs + " made=" + made + " strung=" + strung + " supplied=" + supplied + " banked=" + banked + " looseSupplied=" + looseSupplied
                + " bought=" + bought + " shopBuys=" + shopBuys + " spent=" + spent + " valueIn=" + valueIn + " valueOut=" + valueOut + " gaveUp=" + gaveUps
                + " skip=level:" + skipLevel + ",far:" + skipFar + ",none:" + skipNone + ",poor:" + skipPoor + ",cap:" + skipCap + ",kit:" + skipKit
                + (W95CraftLow.ON ? W95CraftLow.tail() : "") + " flags=" + (ON ? "A" : "-"); // w95 (-Dbots.craft.w62low): the low-row suffix only with the flag
    }

    // ------------------------------------------------------------------ pure rules (TestW62Amulets)

    /** The best amulet row: level met, product not in surplus, at least min gems and min bars to hand; highest level wins. -1 = none. */
    static int pick(int level, int[] gems, int bars, boolean[] surplus, int min) {
        int best = -1;
        if (bars < min) return -1;
        for (int i = 0; i < ROWS.length; i++) {
            if (ROWS[i][3] > level || surplus[i] || gems[i] < min) continue;
            if (best < 0 || ROWS[i][3] > ROWS[best][3]) best = i;
        }
        return best;
    }

    /** Coins a batch of n must spend: bars, gems and wool the bot does not own, plus the mould when it has none. */
    static long cost(int n, int ownBar, long barP, int ownGem, long gemP, int ownWool, long woolP, boolean mould, long mouldP) {
        return Math.max(0, n - ownBar) * Math.max(1, barP) + Math.max(0, n - ownGem) * Math.max(1, gemP) + Math.max(0, n - ownWool) * Math.max(1, woolP)
                + (mould ? 0 : Math.max(1, mouldP));
    }

    /** The largest batch <= n (and >= min, else 0) whose purchases fit a quarter of the purse (purse >= minPurse); buying nothing always fits. */
    static int fit(int n, int min, long purse, long minPurse, int ownBar, long barP, int ownGem, long gemP, int ownWool, long woolP, boolean mould, long mouldP) {
        for (; n >= min; n--) {
            long c = cost(n, ownBar, barP, ownGem, gemP, ownWool, woolP, mould, mouldP);
            if (c == 0 || purse >= minPurse && c <= purse / 4) return n;
        }
        return 0;
    }

    /** Batch size: the smallest limit; under min -> 0 (W37Craft.batch's rule). Slots: 3 a unit (bar, gem, wool) and 1 for the mould. */
    static int batch(int min, int freeSlots, int mouldInPack, int gems, int bars) {
        return W37Craft.batch(min, MAX_N, (freeSlots - (mouldInPack > 0 ? 0 : 1)) / 3, gems, bars);
    }

    /** Index of the nearest tile {x, y, z} on the same plane within max tiles (Euclidean, as Location.getDistance). -1 = none. */
    static int nearest(int x, int y, int z, int[][] tiles, int max) {
        int best = -1; double bd = Double.MAX_VALUE;
        for (int i = 0; i < tiles.length; i++) {
            if (tiles[i][2] != z) continue;
            double d = Math.hypot(tiles[i][0] - x, tiles[i][1] - y);
            if (d <= max && d < bd) { bd = d; best = i; }
        }
        return best;
    }

    /** AmuletStringingPlugin: the strung amulet is the unstrung id + 19 (onyx aside, not made here). */
    static int strungOf(int unstrung) { return unstrung + 19; }

    /** The designed value-add of a batch (guide prices): what crafting adds to the Exchange stock's value over the inputs it used up. */
    static long valueAdd(int n, long strungV, long gemV, long barV, long woolV) { return (long) n * (strungV - gemV - barV - woolV); }

    static synchronized boolean capOk(long now, int perHour) {
        if (now - hourStart >= 3_600_000L) { hourStart = now; hourRuns = 0; }
        return hourRuns < perHour;
    }
    static synchronized void capUse() { hourRuns++; }

    // ------------------------------------------------------------------ w72: the Crafting ladder (bots.craft.amulets.fix1)
    /** Pure: a flax turn: flag on, Crafting 10 to 23 (the sapphire amulet's level - 1), in the share, the turn due (W16's rule). */
    static boolean flaxTurn(boolean on, int crafting, int count, int every, boolean inShare) {
        return on && crafting >= W16.SPIN_LEVEL && crafting <= ROWS[0][3] - 1 && inShare && W16.turnDue(count, every);
    }
    /** The lane line (the fire line), one per flax turn taken. */
    static String ladderLine(String name, int crafting) { return "[W62] ladder " + name + " takes a flax turn (Crafting " + crafting + ", amulets at " + ROWS[0][3] + ")"; }
    static String levelLine(String name, int crafting) { return "[W62] level " + name + " has Crafting " + crafting + ", amulets need " + ROWS[0][3]; }
    /** Visibility only: at most one level line per bot per hour. */
    static void levelSay(String name, int crafting, long now) {
        Long t = LEVEL_AT.get(name);
        if (t != null && now - t < LEVEL_GAP) return;
        LEVEL_AT.put(name, now); levelLines++;
        System.out.println(levelLine(name, crafting));
    }

    // ------------------------------------------------------------------ in world

    /** Per-run state beyond W37Craft.Run's fields (the furnace and the bank tile it came from). */
    static final class Extra { Location furnace, bank; int clicks, strung0, unstrung0; long coins0; }
    static final Map<W37Craft.Run, Extra> EXTRA = Collections.synchronizedMap(new IdentityHashMap<>());

    static int inPack(Player p, int id) { return p.getInventory().getAmount(id); }
    static int own(Player p, int id) { return p.getBank().getAmount(id) + inPack(p, id); }
    static String nm(int id) { return MarketBrain.name(id).toLowerCase(Locale.ROOT); }
    static long buyP(int id) { return Math.max(1, MarketBrain.chargePrice(id)); }
    static long shopP(int id) { return Math.max(MarketBrain.chargePrice(id), MarketBrain.value(id)); }

    static int[][] furnaceTiles() {
        Location[] f = AfkTasks.FURNACES;
        int[][] t = new int[f.length][];
        for (int i = 0; i < f.length; i++) t[i] = new int[]{f[i].getX(), f[i].getY(), f[i].getZ()};
        return t;
    }

    /** W37Craft.plan's third errand (it already checked: not busy, not in combat, at a bank, 7 free slots). Null = nothing to do. */
    static W37Craft.Run plan(Player p, long now) {
        if (!ON) return null;
        int level = p.getSkills().getLevel(Skills.CRAFTING);
        if (level < ROWS[0][3] && W95CraftLow.ON) { W37Craft.Run low = W95CraftLow.plan(p, now, level); if (low != null) return low; } // w95 (-Dbots.craft.w62low): gold ring 5 / necklace 6 / amulet 8 under the same caps
        if (level < ROWS[0][3]) { skipLevel++; if (FIX1 && p != null) levelSay(p.getUsername(), level, now); return null; } // w72 (-Dbots.craft.amulets.fix1): once per bot per hour, the level it lacks
        Location at = p.getLocation();
        int fi = nearest(at.getX(), at.getY(), at.getZ(), furnaceTiles(), FURNACE_MAX);
        if (fi < 0) { skipFar++; return null; }
        if (!capOk(now, RUNS_HOUR)) { skipCap++; return null; }
        long purse = Ledger.Wallet.coins(p);
        int pct = W37Craft.STOCK_PCT;
        int[] gems = new int[ROWS.length], ownG = new int[ROWS.length]; boolean[] glut = new boolean[ROWS.length];
        for (int i = 0; i < ROWS.length; i++) {
            ownG[i] = own(p, ROWS[i][0]);
            glut[i] = MarketBrain.isSurplus(ROWS[i][2]);
            gems[i] = ownG[i] + W37Craft.buyable(MarketBrain.stockOf(ROWS[i][0]), pct);
        }
        int ownBar = own(p, GOLD_BAR), bars = ownBar + W37Craft.buyable(MarketBrain.stockOf(GOLD_BAR), pct);
        int row = pick(level, gems, bars, glut, MIN_N);
        if (row < 0) { skipNone++; if (purse < MIN_PURSE) skipPoor++; return null; }
        int gem = ROWS[row][0];
        boolean mould = own(p, MOULD) > 0;
        int n = batch(MIN_N, p.getInventory().freeSlots(), inPack(p, MOULD), gems[row], bars);
        n = fit(n, MIN_N, purse, MIN_PURSE, ownBar, buyP(GOLD_BAR), ownG[row], buyP(gem), own(p, WOOL), shopP(WOOL), mould, shopP(MOULD));
        if (n <= 0) { skipPoor++; return null; }
        W37Craft.Run r = new W37Craft.Run(); r.kind = KIND; r.row = row; r.coins0 = purse; r.reserved = true; if (W52Coin.RESERVE_FIX) r.w52Budget = W52Coin.runBudget(purse, W37Craft.MIN_PURSE); // t87rc: w52 follow-up budget (0 unless set) would trim every reserved amulet buy to nothing
        int shop0 = W37Craft.shopBuys;
        if (inPack(p, MOULD) < 1 && W37Craft.take(p, MOULD, 1, true, true, r) < 1) { skipKit++; return null; } // the mould before any gem is paid for
        W37Craft.take(p, gem, n - inPack(p, gem), true, false, r);
        W37Craft.take(p, GOLD_BAR, n - inPack(p, GOLD_BAR), true, false, r);
        r.n = Math.min(inPack(p, gem), inPack(p, GOLD_BAR));
        if (r.n >= 1) W37Craft.take(p, WOOL, r.n - inPack(p, WOOL), true, true, r);
        int shop = Math.max(0, W37Craft.shopBuys - shop0);
        if (r.n < 1) { skipNone++; putAway(p, row); return null; }
        Extra x = new Extra(); x.furnace = AfkTasks.FURNACES[fi]; x.bank = at; x.coins0 = purse;
        x.strung0 = inPack(p, ROWS[row][2]); x.unstrung0 = inPack(p, ROWS[row][1]);
        EXTRA.put(r, x);
        r.step = S_WALK; r.left = r.n; r.made0 = x.unstrung0;
        r.xp0 = p.getSkills().getExperience(Skills.CRAFTING); r.lvl0 = p.getSkills().getStaticLevel(Skills.CRAFTING);
        capUse(); runs++; bought += r.bought; shopBuys += shop;
        long cost = Math.max(0, purse - Ledger.Wallet.coins(p)); spent += cost;
        valueIn += (long) r.n * (MarketBrain.value(gem) + MarketBrain.value(GOLD_BAR) + MarketBrain.value(WOOL));
        System.out.println("[W62] amulet " + p.getUsername() + " -> " + r.n + " x " + nm(ROWS[row][1]) + " at the furnace " + x.furnace + ", Crafting " + level
                + (r.bought + shop > 0 ? " (bought " + r.bought + " from bot stock, " + shop + " from a shop, " + cost + " gp)" : " (own)"));
        return r;
    }

    /** W37Craft.tick for kind 2: one step a think. */
    static void tick(SmartAdventurers.Brain b, long now) {
        W37Craft.Run r = b.w37; Player p = b.bot;
        if (W95CraftLow.ON && r != null && W95CraftLow.isLow(r.row)) { W95CraftLow.tick(b, now); return; } // w95: a low row (only made with -Dbots.craft.w62low)
        Extra x = EXTRA.get(r);
        if (r == null || x == null) { if (r != null) end(b, true, "lost state"); return; }
        if (now - r.start > RUN_MS) { end(b, true, "time"); return; }
        if (p.inCombat()) { end(b, true, "attacked"); return; }
        b.nextThink = now + 1_200;
        int[] w = ROWS[r.row];
        switch (r.step) {
            case S_WALK: {
                if (p.getLocation().getDistance(x.furnace) <= 2.5) { r.step = S_MAKE; r.stall = 0; r.left = Math.min(inPack(p, w[0]), inPack(p, GOLD_BAR)) + 1; return; }
                if (walk(p, x, x.furnace)) end(b, true, "could not reach the furnace " + x.furnace);
                return;
            }
            case S_MAKE: {
                int left = Math.min(inPack(p, w[0]), inPack(p, GOLD_BAR));
                if (left <= 0) { r.step = S_STRING; return; }
                if (left < r.left) { r.left = left; r.stall = 0; return; }
                boolean running = p.getPulseManager().hasPulseRunning();
                if (++r.stall > STALL) { r.step = S_STRING; return; } // what was made is still strung and sold
                if (!running && (r.stall == 1 || r.stall == 8)) {
                    try { p.faceLocation(x.furnace); JewelleryCrafting.make(p, JewelleryCrafting.JewelleryItem.valueOf(NAMES[r.row]), left); } // the furnace interface's own call
                    catch (Throwable t) { System.out.println("[W62] make for " + p.getUsername() + ": " + t); }
                }
                return;
            }
            case S_STRING: {
                for (int k = 0; k < 2; k++) {
                    if (inPack(p, w[1]) < 1 || inPack(p, WOOL) < 1) { r.step = S_BACK; x.clicks = 0; return; }
                    if (p.getSkills().getLevel(Skills.CRAFTING) < w[3]) { r.step = S_BACK; x.clicks = 0; return; }
                    if (p.getInventory().remove(new Item(w[1], 1), new Item(WOOL, 1))) p.getInventory().add(new Item(strungOf(w[1]), 1)); // AmuletStringingPlugin.handle
                }
                return;
            }
            default: { // S_BACK
                if (p.getLocation().getDistance(x.bank) <= 6) { end(b, false, ""); return; }
                if (walk(p, x, x.bank)) end(b, false, ""); // could not get back: sold from where it stands (the W37 errands do the same)
            }
        }
    }

    /** One walk click toward to unless already moving; true = out of clicks. */
    static boolean walk(Player p, Extra x, Location to) {
        if (++x.clicks > CLICKS) return true;
        if (p.getWalkingQueue().isMoving()) return false;
        try { core.game.world.map.path.Pathfinder.find(p, to).walk(p); } catch (Throwable ignored) { }
        return false;
    }

    /** Puts the row's inputs, the mould and any unstrung amulets from the pack back in the bank. */
    static void putAway(Player p, int row) {
        for (int id : new int[]{ROWS[row][0], GOLD_BAR, WOOL, MOULD, ROWS[row][1]}) {
            int k = inPack(p, id);
            if (k > 0 && p.getInventory().remove(new Item(id, k)) && !p.getBank().add(new Item(id, k))) p.getInventory().add(new Item(id, k));
        }
    }

    /** W37Craft.end for kind 2: strung amulets (and loose unstrung ones) go on sale under the bot's name, the rest to the bank. */
    static void end(SmartAdventurers.Brain b, boolean gaveUp, String why) {
        W37Craft.Run r = b.w37; Player p = b.bot;
        if (r == null) return;
        if (W95CraftLow.ON && W95CraftLow.isLow(r.row)) { W95CraftLow.end(b, gaveUp, why); return; } // w95: a low row (only made with -Dbots.craft.w62low)
        b.w37 = null;
        Extra x = EXTRA.remove(r);
        try { if (p.getPulseManager().hasPulseRunning()) p.getPulseManager().clear(); } catch (Throwable ignored) { }
        int[] w = ROWS[r.row];
        int s0 = x == null ? 0 : x.strung0, u0 = x == null ? 0 : x.unstrung0;
        int str = Math.max(0, inPack(p, w[2]) - s0), unstr = Math.max(0, inPack(p, w[1]) - u0), made1 = str + unstr; // strung ones were unstrung first
        int sold = sell(p, w[2], str, false);
        int loose = sell(p, w[1], unstr, true);
        putAway(p, r.row);
        double xp = p.getSkills().getExperience(Skills.CRAFTING) - r.xp0;
        long cost = Math.max(0, r.coins0 - Ledger.Wallet.coins(p));
        made += made1; strung += str; if (gaveUp) gaveUps++;
        valueOut += (long) sold * MarketBrain.value(w[2]) + (long) loose * MarketBrain.value(w[1]);
        System.out.println("[W62] amulet " + p.getUsername() + (gaveUp ? " gave up (" + why + "), " : " ") + "made " + str + " x " + nm(w[2])
                + String.format(Locale.ROOT, " (+%.1f xp), crafting %d->%d, unstrung %d, sold %d, loose sold %d, spent %d gp", xp, r.lvl0, p.getSkills().getStaticLevel(Skills.CRAFTING), made1, sold, loose, cost));
        BotChat.clearActivity(p);
    }

    static boolean tradeable(int id) { try { return core.game.ge.PriceIndex.canTrade(id); } catch (Throwable t) { return false; } }
    /** n units of id from the pack onto the Exchange under the bot's name (banked while in surplus). Returns the units supplied. */
    static int sell(Player p, int id, int n, boolean loose) {
        if (n <= 0 || !p.getInventory().remove(new Item(id, n))) return 0;
        if (!MarketBrain.isSurplus(id) && tradeable(id)) { // review fix: Ledger.supply books no lot when the Exchange refuses the item (PriceIndex), so those units would vanish: banked instead
            try { Ledger.supply(p, id, n); if (loose) looseSupplied += n; else supplied += n; return n; }
            catch (Throwable t) { if (!p.getBank().add(new Item(id, n))) p.getInventory().add(new Item(id, n)); return 0; }
        }
        if (!p.getBank().add(new Item(id, n))) p.getInventory().add(new Item(id, n));
        banked += n;
        return 0;
    }
}
