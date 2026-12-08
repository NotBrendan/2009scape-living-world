package content.custom;

import content.global.skill.crafting.jewellery.JewelleryCrafting;
import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.node.item.Item;
import core.game.world.map.Location;

import java.util.Locale;

/**
 * w95 (-Dbots.craft.w62low, default OFF; needs -Dbots.craft.amulets; the test notes, skill-gap plan C3): the W62 ladder's
 * low rows. W62Amulets' lowest row is the sapphire amulet at Crafting 24, so a bot at Crafting 5..23 never ran the errand
 * (skip=level). With the flag on, such a bot at a bank near a furnace makes plain gold jewellery instead:
 *   gold ring 5 (ring mould 1592), gold necklace 6 (necklace mould 1597), gold amulet (unstrung) 8 (amulet mould 1595).
 * Gold bars only (no gem, no wool, not strung). The highest row the level meets wins; from Crafting 24 the existing gem rows
 * are the only rows (this class is never asked).
 *
 * Money: no new pay site. Inputs come through W37Craft.take (gold bars from the own bank only - gonogo fix 3; the mould from the
 * bank, bot stock, else a shop at the guide price) and the output goes out through W62Amulets.sell (the one Ledger.supply call). Every W62 cap applies:
 * W62Amulets.capOk/capUse (the same hourly count bots.w62.runsPerHour), W62Amulets.fit (a quarter of the purse, MIN_PURSE),
 * plus its own sub-cap bots.w62.lowPerHour (default runsPerHour / 2, so gem rows keep the rest), W37Craft.batch (MAX_N), the
 * per-bot W37Craft gap (the caller), reserved buys (the mould). Counters valueIn/valueOut (guide prices) in the hour suffix.
 *
 * The run is a W37Craft.Run of kind W62Amulets.KIND with row = W62Amulets.ROWS.length + i; W62Amulets.tick/end hand such a run
 * here (only with ON). Static init reads system properties only. No RNG.
 */
final class W95CraftLow {
    private W95CraftLow() { }

    static final boolean ASKED = Boolean.getBoolean("bots.craft.w62low");
    static final boolean ON = W62Amulets.ON && ASKED;
    static final int GOLD_BAR = W62Amulets.GOLD_BAR;
    /** {product, mould, Crafting level} as JewelleryCrafting.JewelleryItem (TestW95CraftLow checks the engine's enum). */
    static final int[][] ROWS = {{1635, 1592, 5}, {1654, 1597, 6}, {1673, 1595, 8}};
    static final String[] NAMES = {"GOLD_RING", "GOLD_NECKLACE", "GOLD_AMULET"};
    static final int BASE = W62Amulets.ROWS.length;

    /** gonogo fix 3: low runs get their own sub-cap inside W62's fleet hour cap, so they cannot take every slot from the gem rows (default half of bots.w62.runsPerHour). */
    static final int LOW_HOUR = Math.max(1, Integer.getInteger("bots.w62.lowPerHour", Math.max(1, W62Amulets.RUNS_HOUR / 2)));
    static volatile int runs, made, supplied, gaveUps, skipFar, skipNone, skipPoor, skipCap, skipKit;
    static volatile long spent, valueIn, valueOut;
    static long hourStart; static int hourRuns;

    static {
        if (ASKED && !ON) System.out.println("[W95] w62low asked but -Dbots.craft.amulets is off: no low rows will run");
    }

    // ------------------------------------------------------------------ pure rules (TestW95CraftLow)

    /** Low rows only below the first W62 gem row (Crafting 24): the gem rows win from there. */
    static boolean below(int level) { return level < W62Amulets.ROWS[0][3]; }

    /** The best low row: level met, product not in surplus, at least min bars to hand; highest level wins. -1 = none. */
    static int pick(int level, int bars, boolean[] surplus, int min) {
        if (bars < min || !below(level)) return -1;
        int best = -1;
        for (int i = 0; i < ROWS.length; i++) {
            if (ROWS[i][2] > level || surplus[i]) continue;
            if (best < 0 || ROWS[i][2] > ROWS[best][2]) best = i;
        }
        return best;
    }

    /** Batch: W37Craft.batch with W62's MAX_N; one slot a bar (the product takes the bar's slot), one for the mould. */
    static int batch(int min, int freeSlots, int mouldInPack, int bars) {
        return W37Craft.batch(min, W62Amulets.MAX_N, freeSlots - (mouldInPack > 0 ? 0 : 1), bars);
    }

    /** W62Amulets.fit (the same purse rule) with no gem and no wool to buy. */
    static int fit(int n, int min, long purse, int ownBar, long barP, boolean mould, long mouldP) {
        return W62Amulets.fit(n, min, purse, W62Amulets.MIN_PURSE, ownBar, barP, W62Amulets.MAX_N, 1, W62Amulets.MAX_N, 1, mould, mouldP);
    }

    /** The low sub-cap (W62Amulets.capOk's rule on its own count). */
    static synchronized boolean lowCapOk(long now, int perHour) {
        if (now - hourStart >= 3_600_000L) { hourStart = now; hourRuns = 0; }
        return hourRuns < perHour;
    }
    static synchronized void lowCapUse() { hourRuns++; }

    static boolean isLow(int row) { return row >= BASE && row < BASE + ROWS.length; }

    /** The hourly suffix (W62Amulets.hourLine adds it only with ON). */
    static String tail() {
        return " low=runs:" + runs + ",made:" + made + ",supplied:" + supplied + ",spent:" + spent + ",valueIn:" + valueIn + ",valueOut:" + valueOut + ",gaveUp:" + gaveUps
                + ",skip:far:" + skipFar + ",none:" + skipNone + ",poor:" + skipPoor + ",cap:" + skipCap + ",kit:" + skipKit + (W112CraftBuy.ON ? W112CraftBuy.tail() : "") + (W194CraftFar.ON ? W194CraftFar.tail() : ""); // w112: lowBought/lowBuySkip only with -Dbots.craft.w62low.buy; w194: far=/by= only with -Dbots.craft.w62low.far
    }

    static String startLine(String name, int n, int row, Location furnace, int level, int bought, int shop, long cost) {
        return "[W62] low " + name + " -> " + n + " x " + NAMES[row].toLowerCase(Locale.ROOT).replace('_', ' ') + " at the furnace " + furnace + ", Crafting " + level
                + (bought + shop > 0 ? " (bought " + bought + " from bot stock, " + shop + " from a shop, " + cost + " gp)" : " (own)");
    }

    // ------------------------------------------------------------------ in world

    /** Called from W62Amulets.plan (ON only) for a bot under Crafting 24. Null = nothing to do. */
    static W37Craft.Run plan(Player p, long now, int level) {
        if (!ON || p == null || level < ROWS[0][2] || !below(level)) return null;
        Location at = p.getLocation();
        int fi = W62Amulets.nearest(at.getX(), at.getY(), at.getZ(), W62Amulets.furnaceTiles(), W62Amulets.FURNACE_MAX);
        W194CraftFar.Row far = null;
        if (fi < 0) { far = W194CraftFar.ON ? W194CraftFar.admit(at.getX(), at.getY(), at.getZ(), now) : null; if (far == null) { skipFar++; return null; } fi = far.furnace; } // w194 (-Dbots.craft.w62low.far): a routed far bank walks a fixed road; off = the give-up as before
        if (!W62Amulets.capOk(now, W62Amulets.RUNS_HOUR) || !lowCapOk(now, LOW_HOUR)) { skipCap++; return null; } // the fleet W62 cap and the low sub-cap (gonogo fix 3)
        long purse = Ledger.Wallet.coins(p);
        boolean[] glut = new boolean[ROWS.length];
        for (int i = 0; i < ROWS.length; i++) glut[i] = MarketBrain.isSurplus(ROWS[i][0]);
        int ownBar = W62Amulets.own(p, GOLD_BAR), buy = W112CraftBuy.ON ? W112CraftBuy.room(MarketBrain.stockOf(GOLD_BAR), now, ownBar) : 0, bars = ownBar + buy; // gonogo fix 3: own-bank bars only (no bot-stock bar buy: a pure xp lane, no value-add to track); w112 (-Dbots.craft.w62low.buy): + shelf bars above the floor, under the fleet bar cap
        int row = pick(level, bars, glut, W62Amulets.MIN_N);
        if (row < 0) { skipNone++; if (purse < W62Amulets.MIN_PURSE) skipPoor++; return null; }
        int mouldId = ROWS[row][1];
        boolean mould = W62Amulets.own(p, mouldId) > 0;
        int n = batch(W62Amulets.MIN_N, p.getInventory().freeSlots(), W62Amulets.inPack(p, mouldId), bars);
        n = fit(n, W62Amulets.MIN_N, purse, ownBar, W62Amulets.buyP(GOLD_BAR), mould, W62Amulets.shopP(mouldId));
        if (n <= 0) { skipPoor++; if (buy > 0) W112CraftBuy.skipPoor++; return null; } // w112: a buy the quarter purse cannot pay
        W37Craft.Run r = new W37Craft.Run(); r.kind = W62Amulets.KIND; r.row = BASE + row; r.coins0 = purse; r.reserved = true; if (W52Coin.RESERVE_FIX) r.w52Budget = W52Coin.runBudget(purse, W37Craft.MIN_PURSE);
        int shop0 = W37Craft.shopBuys;
        if (W62Amulets.inPack(p, mouldId) < 1 && W37Craft.take(p, mouldId, 1, true, true, r) < 1) { skipKit++; return null; } // the mould before any bar is paid for
        int bought0 = r.bought; W37Craft.take(p, GOLD_BAR, n - W62Amulets.inPack(p, GOLD_BAR), buy > 0, false, r); if (buy > 0) W112CraftBuy.use(r.bought - bought0); // w112: bot stock only with room (never a shop)
        r.n = W62Amulets.inPack(p, GOLD_BAR);
        int shop = Math.max(0, W37Craft.shopBuys - shop0);
        if (r.n < 1) { skipNone++; putAway(p, row); return null; }
        W62Amulets.Extra x = new W62Amulets.Extra(); x.furnace = AfkTasks.FURNACES[fi]; x.bank = at; x.coins0 = purse;
        x.strung0 = W62Amulets.inPack(p, ROWS[row][0]);
        W62Amulets.EXTRA.put(r, x);
        r.step = W62Amulets.S_WALK; r.left = r.n; r.made0 = x.strung0;
        r.xp0 = p.getSkills().getExperience(Skills.CRAFTING); r.lvl0 = p.getSkills().getStaticLevel(Skills.CRAFTING);
        if (far != null) W194CraftFar.start(r, far); // w194: walk state + the far hour cap
        W62Amulets.capUse(); lowCapUse(); runs++; valueIn += (long) r.n * MarketBrain.value(GOLD_BAR);
        long cost = Math.max(0, purse - Ledger.Wallet.coins(p)); spent += cost;
        System.out.println(startLine(p.getUsername(), r.n, row, x.furnace, level, r.bought, shop, cost) + (far != null ? W194CraftFar.startSuffix(far, at.getX(), at.getY()) : ""));
        return r;
    }

    /** W62Amulets.tick for a low row: walk, make (the furnace interface's own call), walk back. */
    static void tick(SmartAdventurers.Brain b, long now) {
        W37Craft.Run r = b.w37; Player p = b.bot;
        W62Amulets.Extra x = W62Amulets.EXTRA.get(r);
        if (r == null || x == null) { if (r != null) end(b, true, "lost state"); return; }
        if (now - r.start > W62Amulets.RUN_MS) { end(b, true, "time"); return; }
        if (p.inCombat()) { end(b, true, "attacked"); return; }
        b.nextThink = now + 1_200;
        int i = r.row - BASE;
        switch (r.step) {
            case W62Amulets.S_WALK: {
                if (W194CraftFar.ON) { // w194: a far run walks its waypoints first, 30 clicks a leg
                    W194CraftFar.Far f = W194CraftFar.of(r);
                    int st = W194CraftFar.step(f, p.getLocation().getX(), p.getLocation().getY());
                    if (st == 1) { x.clicks = 0; return; }
                    if (st == 0) { int[] w = f.row.via[f.leg]; Location to = Location.create(w[0], w[1], 0); if (W62Amulets.walk(p, x, to)) end(b, true, "could not reach the far waypoint " + to); return; }
                }
                if (p.getLocation().getDistance(x.furnace) <= 2.5) { r.step = W62Amulets.S_MAKE; r.stall = 0; r.left = W62Amulets.inPack(p, GOLD_BAR) + 1; return; }
                if (W62Amulets.walk(p, x, x.furnace)) end(b, true, "could not reach the furnace " + x.furnace);
                return;
            }
            case W62Amulets.S_MAKE: {
                int left = W62Amulets.inPack(p, GOLD_BAR);
                if (left <= 0) { r.step = W62Amulets.S_BACK; x.clicks = 0; return; }
                if (left < r.left) { r.left = left; r.stall = 0; return; }
                boolean running = p.getPulseManager().hasPulseRunning();
                if (++r.stall > W62Amulets.STALL) { r.step = W62Amulets.S_BACK; x.clicks = 0; return; }
                if (!running && (r.stall == 1 || r.stall == 8)) {
                    try { p.faceLocation(x.furnace); JewelleryCrafting.make(p, JewelleryCrafting.JewelleryItem.valueOf(NAMES[i]), left); }
                    catch (Throwable t) { System.out.println("[W95] make for " + p.getUsername() + ": " + t); }
                }
                return;
            }
            default: { // S_BACK
                if (W194CraftFar.ON && W194CraftFar.of(r) != null) { end(b, false, ""); return; } // w194: a far run ends at the furnace (sold from where it stands)
                if (p.getLocation().getDistance(x.bank) <= 6) { end(b, false, ""); return; }
                if (W62Amulets.walk(p, x, x.bank)) end(b, false, "");
            }
        }
    }

    static void putAway(Player p, int row) {
        for (int id : new int[]{GOLD_BAR, ROWS[row][1], ROWS[row][0]}) {
            int k = W62Amulets.inPack(p, id);
            if (k > 0 && p.getInventory().remove(new Item(id, k)) && !p.getBank().add(new Item(id, k))) p.getInventory().add(new Item(id, k));
        }
    }

    /** W62Amulets.end for a low row: the made jewellery goes on sale through W62Amulets.sell, the rest to the bank. */
    static void end(SmartAdventurers.Brain b, boolean gaveUp, String why) {
        W37Craft.Run r = b.w37; Player p = b.bot;
        if (r == null) return;
        b.w37 = null;
        W62Amulets.Extra x = W62Amulets.EXTRA.remove(r);
        try { if (p.getPulseManager().hasPulseRunning()) p.getPulseManager().clear(); } catch (Throwable ignored) { }
        int i = r.row - BASE, prod = ROWS[i][0];
        int made1 = Math.max(0, W62Amulets.inPack(p, prod) - (x == null ? 0 : x.strung0));
        int sold = W62Amulets.sell(p, prod, made1, false);
        putAway(p, i);
        double xp = p.getSkills().getExperience(Skills.CRAFTING) - r.xp0;
        long cost = Math.max(0, r.coins0 - Ledger.Wallet.coins(p));
        if (W194CraftFar.ON) W194CraftFar.end(r, made1, gaveUp); // w194: far made/gaveUp, state dropped
        made += made1; supplied += sold; valueOut += (long) sold * MarketBrain.value(prod); if (gaveUp) gaveUps++;
        System.out.println("[W62] low " + p.getUsername() + (gaveUp ? " gave up (" + why + "), " : " ") + "made " + made1 + " x " + NAMES[i].toLowerCase(Locale.ROOT).replace('_', ' ')
                + String.format(Locale.ROOT, " (+%.1f xp), crafting %d->%d, sold %d, spent %d gp", xp, r.lvl0, p.getSkills().getStaticLevel(Skills.CRAFTING), sold, cost));
        BotChat.clearActivity(p);
    }
}
