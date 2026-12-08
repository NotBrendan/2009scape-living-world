package content.custom;

import core.game.container.Container;
import core.game.container.impl.BankContainer;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/**
 * w51 coin conservation (train-87 Lane A part 1), offline main(): args[0] = the addons custom dir (source-shape checks).
 * Needs a read-only cache copy for bank containers (-Dw51.cache, default the rs-harness copy run-units.sh also uses).
 * Fake players (Unsafe, no session) with real Bank/Container objects; the Exchange is a recording sink (W51Coin.SINK) since a
 * headless run has no GE database. Every money path asserts coins = wallets + OFFLINE queue before and after, plus goods
 * (bank + pack + Exchange units). Flags off: the old leak is asserted exactly (pins today's behaviour). Flags on: conserved.
 * Run twice: no flags, then -Dbots.coin.settleOwed=true -Dbots.coin.giveBack=true -Dbots.coin.settleStock=true
 * -Dbots.coin.playerLoss=true -Dbots.coin.addFail=true -Dbots.coin.buyInputs=true (each with -Dclerk.fix2=true and without).
 */
public final class TestW51Coin {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW51Coin] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static void eq(String what, long got, long want) { check(what + " = " + want + (got == want ? "" : " (got " + got + ")"), got == want); }

    // ---- fakes ----
    static Object unsafeNew(Class<?> c) throws Exception {
        Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe"); f.setAccessible(true);
        Object u = f.get(null);
        return u.getClass().getMethod("allocateInstance", Class.class).invoke(u, c);
    }
    static void setField(Object o, String name, Object v) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try { Field f = c.getDeclaredField(name); f.setAccessible(true); f.set(o, v); return; } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
    static int seq;
    static final java.util.List<Player> ALL = new java.util.ArrayList<>();
    static Player who(String base, boolean bot, boolean online) throws Exception { return whoAs(Player.class, base, bot, online); }
    static Player whoAs(Class<? extends Player> cls, String base, boolean bot, boolean online) throws Exception {
        Player b = (Player) unsafeNew(cls);
        setField(b, "name", "w51 " + base + " " + (++seq));
        b.timers = new core.game.system.timer.TimerManager(b);
        b.varpManager = new core.game.node.entity.player.VarpManager(b); b.varpMap = new HashMap<>(); b.saveVarp = new HashMap<>();
        setField(b, "packetDispatch", new core.game.node.entity.player.link.PacketDispatch(b));
        setField(b, "details", unsafeNew(core.game.node.entity.player.info.PlayerDetails.class));
        setField(b, "bank", new BankContainer(b));
        setField(b, "inventory", new Container(28));
        setField(b, "artificial", bot);
        setField(b, "active", online);
        ALL.add(b);
        return b;
    }
    /** Shrinks the bank to n slots (keeping its coin stack) and fills the rest with items the tests never use: every new item id is refused. */
    static void fillBank(Player p, int n) throws Exception {
        Container c = p.getBank();
        int coins = c.getAmount(995); // the coin stack stays (one of the n slots)
        setField(c, "items", new Item[n]); setField(c, "capacity", n);
        if (coins > 0) c.add(new Item(995, coins));
        for (int i = coins > 0 ? 1 : 0; i < n; i++) c.add(new Item(FILLER[i]));
    }
    static void fillPack(Player p) throws Exception {
        Container c = p.getInventory();
        setField(c, "items", new Item[1]); setField(c, "capacity", 1);
        c.add(new Item(FILLER[5]));
    }
    static final int[] FILLER = {4151, 1038, 1040, 1042, 1044, 1046};

    // ---- the Exchange sink and the totals ----
    static final Map<Integer, Long> STOCK = new HashMap<>();          // units by item id
    static final Map<String, Long> STOCK_BY = new HashMap<>();        // units by supplier:id
    static long stock(int id) { return STOCK.getOrDefault(id, 0L); }
    static long stockOf(Player p, int id) { return STOCK_BY.getOrDefault(p.getUsername() + ":" + id, 0L); }
    static long coins() {
        long t = 0;
        for (Player p : ALL) t += Ledger.Wallet.coins(p);
        for (long v : Ledger.Wallet.OFFLINE.values()) t += v;
        return t;
    }
    static long owed(Player p) { return Ledger.Wallet.OFFLINE.getOrDefault(p.getUsername().toLowerCase(java.util.Locale.ROOT), 0L); }
    static long held(int id) { long t = 0; for (Player p : ALL) t += p.getBank().getAmount(id) + (long) p.getInventory().getAmount(id); return t; }
    static long goods(int id) { return held(id) + stock(id); }
    static void value(int id, int v) { MarketBrain.VALUE_CACHE.put(id, new long[]{v, System.currentTimeMillis() + 3_600_000L}); }

    static final int LOGS = 1511, VIAL = 227, SHRIMP = 315, NAT = 561, AIR = 556, MIND = 558;
    static String src;

    /** w64 (c): a refused supply is counted, never reported as stocked, and settleStock puts the goods back in the bank. */
    static void supplyRefusal() throws Exception {
        W51Coin.Sink2 old = W51Coin.SINK2; int r0 = W51Coin.supplyRefused;
        try {
            Player s = who("w64seller", true, true); s.getBank().add(new Item(LOGS, 12));
            W51Coin.SINK2 = (p, id, n) -> false;
            check("w64 supply: refused -> false, counted", !W51Coin.supply(s, LOGS, 3) && W51Coin.supplyRefused == r0 + 1);
            check("w64 supply: nothing to supply is not a refusal", W51Coin.supply(s, LOGS, 0) && W51Coin.supplyRefused == r0 + 1);
            eq("w64 settleStock: refused -> nothing booked", W51Coin.restStock(s, LOGS, 12), 0);
            eq("w64 settleStock: refused goods are back in the bank", s.getBank().getAmount(LOGS), 12);
            check("w64 hour line counts supplyRefused", W51Coin.hourLine().contains(" supplyRefused=" + (r0 + 2) + " flags="));
            W51Coin.SINK2 = (p, id, n) -> true;
            eq("w64 settleStock: accepted -> booked as before", W51Coin.restStock(s, LOGS, 12), 12);
            check("w64 supply: accepted -> no new refusal", s.getBank().getAmount(LOGS) == 0 && W51Coin.supplyRefused == r0 + 2);
        } finally { W51Coin.SINK2 = old; }
    }

    public static void main(String[] args) throws Exception {
        src = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        String cache = System.getProperty("w51.cache", "<PROJECT-DIR>");
        try { core.cache.Cache.init(cache); } catch (Throwable t) { check("cache " + cache + " loads (" + t + ")", false); finish(); }
        W51Coin.SINK = (p, id, n) -> { STOCK.merge(id, (long) n, Long::sum); STOCK_BY.merge((p == null ? "world" : p.getUsername()) + ":" + id, (long) n, Long::sum); };
        value(LOGS, 20); value(VIAL, 10); value(SHRIMP, 50); value(NAT, 150); value(AIR, 4); value(MIND, 3);
        Thread th = new Thread(() -> { try { run(); } catch (Throwable e) { check("no exception (" + e + ")", false); e.printStackTrace(System.out); } }, "Major Update Worker"); // the thread Ledger.assertThread expects
        th.start(); th.join();
        finish();
    }
    static void finish() {
        System.out.println("[TestW51Coin] RESULT " + (fail == 0 ? "PASS" : "FAIL") + " pass=" + pass + " fail=" + fail + " flags=" + flags() + " clerk.fix2=" + Ledger.CLERK_FIX2);
        System.exit(fail == 0 ? 0 : 1);
    }
    static String flags() { return (W51Coin.SETTLE_OWED ? "O" : "-") + (W51Coin.GIVE_BACK ? "G" : "-") + (W51Coin.SETTLE_STOCK ? "S" : "-") + (W51Coin.PLAYER_LOSS ? "P" : "-") + (W51Coin.ADD_FAIL ? "A" : "-") + (W51Coin.BUY_INPUTS ? "B" : "-"); }

    static void run() throws Exception {
        shape();
        settleOwed();
        giveBack();
        staff();
        settleStock();
        settleReal();
        afkTake();
        bounty();
        addFail();
        supplyRefusal();
        questPack();
        millUse();
        playerSoldReal();
        buyInputs();
        staffReal(); // last: it opens a GE database
        if (!W51Coin.ANY) check("flags off: hour line not started (no w51-hour thread)", Thread.getAllStackTraces().keySet().stream().noneMatch(t -> "w51-hour".equals(t.getName())));
        else check("flags on: hour line names the flags", W51Coin.hourLine().startsWith("[W51] hour: ") && W51Coin.hourLine().contains("flags=" + flags()));
    }

    // ---- source shape: every hook names its flag and keeps the old statement in the else ----
    static void shape() throws Exception {
        String d = read("Deals.java"), a = read("Artisans.java"), s = read("SmartAdventurers.java"), m = read("AfkMagic.java"), b = read("Bounty.java"), t = read("PlayerTrades.java"), w = read("W6MagicCast.java"), bo = read("Bob.java");
        eq("Deals hooks", count(d, "if (W51Coin."), 6); // settleOwed x2, settleStock, addFail x3
        check("Deals: old offline credit kept in the else", d.contains("else Ledger.Wallet.credit(w.gatherer.getUsername(), (long) MarketBrain.value(product) * give);"));
        check("Deals: old settle rest kept in the else", d.contains("else { o.seller.getBank().remove(new Item(o.id, o.qty - qty)); Ledger.supply(o.seller, o.id, o.qty - qty); }"));
        check("Artisans: old giveBack mint kept in the else", a.contains("else Ledger.Wallet.give(who, (long) Math.max(1, MarketBrain.value(plan.r.inIds[k])) * got[k]); }"));
        check("Artisans: 4-arg giveBack delegates with sunk null", a.contains("{ giveBack(plan, who, got, null, why); }"));
        check("Artisans: old staple check kept in the else", a.contains("else if (Ledger.Wallet.coins(who) < cost + (long) Math.max(1, MarketBrain.value(plan.r.inIds[k])) * shop[k]) return false;"));
        eq("Artisans giveBack calls pass null with the flag off", count(a, "W51Coin.GIVE_BACK ? W51Coin.sunk(shop, "), 2);
        eq("SmartAdventurers hooks", count(s, "if (W51Coin."), 4); // staff + delivery; follow-up 11-27: sawmill place + millUse
        check("SmartAdventurers: sawmill add and plank use keep the old statements in the else", s.contains("if (W51Coin.ADD_FAIL) W51Coin.place(bot, millPlank, n, \"sawmill\"); else bot.getBank().add(new Item(millPlank, n));")
                && s.contains("if (W51Coin.ADD_FAIL) { if (build > 0) { W51Coin.millUse(bot, millPlank, build); PLANKS_BUILT += build; } }") && s.contains("else if (build > 0) { bot.getBank().remove(new Item(millPlank, Math.min(build, bot.getBank().getAmount(millPlank)))); bot.getInventory().remove(new Item(millPlank, bot.getInventory().getAmount(millPlank))); PLANKS_BUILT += build; }"));
        String qs = read("QuestSteps.java"), qr = read("QuestRunner.java"), qw = read("QuestWolfWhistle.java");
        check("Quest hooks: packOr with the old adds in the else (QuestSteps, QuestRunner, QuestWolfWhistle x2)",
                qs.contains("if (W51Coin.ADD_FAIL) W51Coin.packOr(p, itemId, need, \"quest shop\"); else for (int i = 0; i < need; i++) p.getInventory().add(new Item(itemId));")
                && qr.contains("if (W51Coin.ADD_FAIL) W51Coin.packOr(p, bread, want, \"quest food\"); else for (int i = 0; i < want; i++) p.getInventory().add(new Item(bread));")
                && qw.contains("if (W51Coin.ADD_FAIL) W51Coin.packOr(p, BONES, got, \"quest bones\"); else p.getInventory().add(new Item(BONES, got));")
                && qw.contains("if (W51Coin.ADD_FAIL) { W51Coin.packOr(p, SHARDS, shards, \"quest shards\"); W51Coin.packOr(p, EMPTY, empty, \"quest pouches\"); } else {"));
        check("AfkMagic take hook", m.contains("if (W51Coin.PLAYER_LOSS) return W51Coin.takeFit(p, id, n, stackable(id));"));
        check("Bounty hook keeps the old add in the else", b.contains("if (W51Coin.PLAYER_LOSS) W51Coin.bountyCoins(player, paid); else if (!player.getBank().add("));
        eq("PlayerTrades hooks", count(t, "if (W51Coin.ADD_FAIL) W51Coin.place("), 5);
        check("W6MagicCast + Bob hooks", w.contains("if (W51Coin.ADD_FAIL) W51Coin.place(p, runes[i][0], got") && bo.contains("if (W51Coin.ADD_FAIL) W51Coin.place(p, id, 1,"));
        String c = read("W51Coin.java");
        check("W51Coin static init reads only properties (timer only when ANY)", c.contains("if (ANY) {") && !c.substring(c.indexOf("static {"), c.indexOf("static String hourLine")).contains("Ledger"));
    }
    static String read(String f) throws Exception { return new String(Files.readAllBytes(Paths.get(src, f)), StandardCharsets.UTF_8); }
    static int count(String hay, String needle) { int n = 0; for (int i = hay.indexOf(needle); i >= 0; i = hay.indexOf(needle, i + 1)) n++; return n; }

    // ---- G1 Deals.settleOwed ----
    static void settleOwed() throws Exception {
        boolean on = W51Coin.SETTLE_OWED;
        // offline gatherer, rich artisan
        for (int pass = 0; pass < 4; pass++) {
            boolean richArtisan = pass % 2 == 0, offline = pass < 2;
            Player art = who("artisan", true, true), gat = who("gatherer", true, !offline);
            if (richArtisan) art.getBank().add(new Item(995, 100_000)); else art.getBank().add(new Item(995, 100));
            if (!offline) { fillBank(gat, 2); fillPack(gat); }
            Deals.OWED.add(new Deals.Owed(art, gat, SHRIMP, 30));
            long c0 = coins(), g0 = goods(SHRIMP), a0 = Ledger.Wallet.coins(art);
            int left = Deals.settleOwed(art, SHRIMP, 50); // 50 made: 30 owed, 20 for sale
            String tag = (offline ? "offline" : "full pack") + (richArtisan ? ", artisan pays" : ", artisan short");
            eq("settleOwed " + tag + ": 20 left for sale", left, 20);
            long v = 30L * 50;
            if (!on) {
                eq("OFF settleOwed " + tag + ": coins minted (old leak) = value x give", coins() - c0, v);
                eq("OFF settleOwed " + tag + ": gatherer owed the minted coins", owed(gat), v);
                eq("OFF settleOwed " + tag + ": artisan not debited", Ledger.Wallet.coins(art), a0);
                eq("OFF settleOwed " + tag + ": the 30 shrimps vanished (no goods)", goods(SHRIMP) - g0, 0);
            } else {
                eq("ON settleOwed " + tag + ": coins conserved (wallets + OFFLINE)", coins() - c0, 0);
                eq("ON settleOwed " + tag + ": the 30 made shrimps reach the Exchange", goods(SHRIMP) - g0, 30);
                if (richArtisan && W51Coin.OWED_PAY) {
                    eq("ON settleOwed " + tag + ": artisan debited value x give", a0 - Ledger.Wallet.coins(art), v);
                    eq("ON settleOwed " + tag + ": gatherer credited value x give (owed)", owed(gat), v);
                    eq("ON settleOwed " + tag + ": the goods are the artisan's lot", stockOf(art, SHRIMP), 30);
                } else {
                    eq("ON settleOwed " + tag + ": artisan untouched", Ledger.Wallet.coins(art), a0);
                    eq("ON settleOwed " + tag + ": gatherer owed nothing", owed(gat), 0);
                    eq("ON settleOwed " + tag + ": the goods are the gatherer's lot (paid when sold)", stockOf(gat, SHRIMP), 30);
                }
            }
        }
        // online gatherer with room: goods handed over, no coins either way
        Player art = who("artisan", true, true), gat = who("gatherer", true, true);
        art.getBank().add(new Item(995, 5_000));
        Deals.OWED.add(new Deals.Owed(art, gat, SHRIMP, 10));
        long c0 = coins();
        int left = Deals.settleOwed(art, SHRIMP, 10);
        check("settleOwed online with room: 10 shrimps in the gatherer's bank, 0 left, coins unchanged", left == 0 && gat.getBank().getAmount(SHRIMP) == 10 && coins() == c0);
    }

    // ---- G4 Artisans.giveBack (the buyInputs aftermath simulated with the real Wallet calls) ----
    static void giveBack() throws Exception {
        boolean on = W51Coin.GIVE_BACK;
        Artisans.Recipe r = new Artisans.Recipe(); r.name = "Unit potion"; r.trade = "herblore"; r.product = 91; r.amount = 1; r.inIds = new int[]{LOGS, VIAL}; r.inAmts = new int[]{1, 1};
        Artisans.Plan plan = new Artisans.Plan(); plan.r = r; plan.times = 40;
        Player art = who("artisan", true, true), seller = who("seller", true, true);
        art.getBank().add(new Item(995, 10_000)); art.getBank().add(new Item(LOGS, 15));
        STOCK.merge(LOGS, 25L, Long::sum); // 25 logs on the Exchange before the purchase
        long c0 = coins(), l0 = goods(LOGS);
        // as buyInputs: 15 logs from its bank, 25 logs bought out of stock from the seller (pay/give pair, stock -25), 40 vials bought at a shop (sunk)
        art.getBank().remove(new Item(LOGS, 15));
        STOCK.merge(LOGS, -25L, Long::sum);
        Ledger.Wallet.pay(art, 25L * 20); Ledger.Wallet.give(seller, 25L * 20);
        Ledger.Wallet.pay(art, 40L * 10); // shop: coins leave the game
        fillBank(art, 2);
        int[] got = {40, 40};
        Artisans.giveBack(plan, art, got, on ? W51Coin.sunk(new int[]{0, 40}, 1) : null, "unit test");
        long dc = coins() - c0;
        if (!on) {
            eq("OFF giveBack: coins minted (old leak) = 40 x 20 + 40 x 10 given - 400 shop sink", dc, 800);
            eq("OFF giveBack: the 40 logs are gone (15 own + 25 bought)", goods(LOGS) - l0, -40);
        } else {
            eq("ON giveBack: coins conserved (shop part refunded, nothing minted)", dc, 0);
            eq("ON giveBack: 40 logs back on the Exchange under the artisan (15 own + 25 bought)", stockOf(art, LOGS), 40);
            eq("ON giveBack: logs conserved (bank + Exchange)", goods(LOGS) - l0, 0);
            eq("ON giveBack: the shop vials are refunded, not stocked", stockOf(art, VIAL), 0);
        }
        // shutdown path (sunk unknown = null): every input goes back as goods, no coins
        Player a2 = who("artisan", true, true); a2.getBank().add(new Item(995, 1_000)); fillBank(a2, 2);
        long c1 = coins();
        Artisans.giveBack(plan, a2, new int[]{5, 5}, "unit shutdown");
        if (!on) eq("OFF giveBack shutdown: coins minted = 5 x 20 + 5 x 10", coins() - c1, 150);
        else { eq("ON giveBack shutdown: coins conserved", coins() - c1, 0); check("ON giveBack shutdown: 5 logs + 5 vials on the Exchange", stockOf(a2, LOGS) == 5 && stockOf(a2, VIAL) == 5); }
        int[] sk = W51Coin.sunk(new int[]{3, 4, 5}, 1);
        check("sunk(shop, 1) keeps 0..1 only; sunk(shop, -1) none", sk[0] == 3 && sk[1] == 4 && sk[2] == 0 && W51Coin.sunk(new int[]{3}, -1)[0] == 0);
    }

    // ---- G4 w6BasicStaff runes not placed ----
    static void staff() throws Exception {
        boolean on = W51Coin.GIVE_BACK;
        Player bot = who("mage", true, true); bot.getBank().add(new Item(995, 2_000));
        fillBank(bot, 2); fillPack(bot);
        long c0 = coins();
        // 30 mind runes: 20 out of stock (seller paid 20 x 3 by Ledger.consume), 10 at the shop (paid 10 x 3, sunk)
        Player seller = who("runeseller", true, true);
        Ledger.Wallet.pay(bot, 60); Ledger.Wallet.give(seller, 60);
        long paid = 30; Ledger.Wallet.pay(bot, paid);
        long back;
        if (on) back = W51Coin.staffUnplaced(bot, MIND, 20, paid);
        else { back = W6Magic.runeRefund(20, 3, paid); if (back > 0) Ledger.Wallet.give(bot, back); } // the old statement, as SmartAdventurers runs it
        long dc = coins() - c0;
        if (!on) eq("OFF staff runes: coins minted (old leak) = the 20 stock runes x 3 (sellers kept their pay)", dc, 60);
        else { eq("ON staff runes: coins conserved", dc, 0); eq("ON staff runes: 20 runes back on the Exchange, shop coins back", stockOf(bot, MIND) * 1000 + back, 20_000 + paid); }
    }

    // ---- review: the real Deals.settle (G8a rest + G8c buyer add), executed, not simulated ----
    static void settleReal() throws Exception {
        Class.forName("content.custom.AfkTasks"); // AfkTasks before AfkTasks.Task (SmartAdventurers' init order): Task first leaves ORE_SPOTS reading a null Task
        // a: buyer with full bank and pack takes 20 shrimps; offer was exactly 20, so no rest (old path never reaches Ledger.supply)
        Player s = who("dealer", true, true); s.getBank().add(new Item(SHRIMP, 20));
        Player b = who("eater", true, true); b.getBank().add(new Item(995, 5_000)); fillBank(b, 2); fillPack(b);
        SmartAdventurers.BRAINS.put(b.getUsername().toLowerCase(java.util.Locale.ROOT), (SmartAdventurers.Brain) unsafeNew(SmartAdventurers.Brain.class));
        long c0 = coins(), g0 = goods(SHRIMP);
        Deals.Offer o = new Deals.Offer(s, SHRIMP, 20, 7);
        Deals.settle(o, b);
        eq("real settle: buyer paid 140, seller got 140, coins conserved", coins() - c0, 0);
        eq("real settle: seller's bank gave up the 20", s.getBank().getAmount(SHRIMP), 0);
        if (W51Coin.ADD_FAIL) { eq("ON real settle: shrimps conserved (buyer full: on the Exchange under the buyer)", goods(SHRIMP) - g0, 0); eq("ON real settle: buyer's lot", stockOf(b, SHRIMP), 20); }
        else eq("OFF real settle: 20 paid-for shrimps lost to the full buyer (old leak)", goods(SHRIMP) - g0, -20);
        // b: offer of 50, only 25 left in the seller's bank; buyer takes 20, rest 30 but only 5 really there
        if (W51Coin.SETTLE_STOCK) {
            Player s2 = who("dealer", true, true); s2.getBank().add(new Item(SHRIMP, 25));
            Player b2 = who("eater", true, true); b2.getBank().add(new Item(995, 5_000));
            SmartAdventurers.BRAINS.put(b2.getUsername().toLowerCase(java.util.Locale.ROOT), (SmartAdventurers.Brain) unsafeNew(SmartAdventurers.Brain.class));
            long c1 = coins(), g1 = goods(SHRIMP);
            Deals.settle(new Deals.Offer(s2, SHRIMP, 50, 7), b2);
            eq("ON real settle rest: coins conserved", coins() - c1, 0);
            eq("ON real settle rest: buyer has 20", b2.getBank().getAmount(SHRIMP), 20);
            eq("ON real settle rest: only the 5 still banked are booked (no phantom 25)", stockOf(s2, SHRIMP), 5);
            eq("ON real settle rest: shrimps conserved", goods(SHRIMP) - g1, 0);
        }
    }

    // ---- G8a Deals.settle rest ----
    static void settleStock() throws Exception {
        Player s = who("seller", true, true); s.getBank().add(new Item(LOGS, 30));
        long g0 = goods(LOGS);
        if (W51Coin.SETTLE_STOCK) {
            int k = W51Coin.restStock(s, LOGS, 50); // offer was 80, 30 sold... only 30 still in the bank
            eq("ON settleStock: only what is in the bank is booked", k, 30);
            eq("ON settleStock: logs conserved (bank -> Exchange)", goods(LOGS) - g0, 0);
            eq("ON settleStock: nothing booked from an empty bank", W51Coin.restStock(s, LOGS, 10), 0);
            eq("ON settleStock: still conserved", goods(LOGS) - g0, 0);
        } else {
            // the old statement: remove (fails: 30 < 50) then supply 50 anyway
            boolean removed = s.getBank().remove(new Item(LOGS, 50)); W51Coin.supply(s, LOGS, 50);
            eq("OFF settleStock: phantom Exchange stock (old leak) = the 50 booked with nothing removed", goods(LOGS) - g0, removed ? 0 : 50);
        }
    }

    // ---- G8b AfkMagic.take (real player) ----
    static void afkTake() throws Exception {
        Player p = who("human", false, true);
        p.getBank().add(new Item(LOGS, 30));
        for (int i = 0; i < 20; i++) p.getInventory().add(new Item(4151, 1)); // 20 of 28 slots used: 8 free
        long g0 = goods(LOGS);
        boolean ok = AfkMagic.take(p, LOGS, 12); // logs do not stack: 12 slots needed
        if (!W51Coin.PLAYER_LOSS) {
            eq("OFF afk take: 12 logs left the bank, only 8 fit: 4 lost (old leak)", goods(LOGS) - g0, -4);
            check("OFF afk take: reported success", ok);
        } else {
            check("ON afk take: refused (no room), nothing moved", !ok && p.getBank().getAmount(LOGS) == 30 && goods(LOGS) == g0);
            check("ON afk take: 8 fit and are taken", AfkMagic.take(p, LOGS, 8) && p.getInventory().getAmount(LOGS) == 8 && p.getBank().getAmount(LOGS) == 22 && goods(LOGS) == g0);
        }
    }

    // ---- G8b Bounty coins (real player, full bank and pack) ----
    static void bounty() throws Exception {
        Player p = who("human", false, true); fillBank(p, 2); fillPack(p);
        Player payer = who("artisan", true, true); payer.getBank().add(new Item(995, 50_000));
        long c0 = coins(), paid = 5_000;
        Ledger.Wallet.pay(payer, paid);
        if (W51Coin.PLAYER_LOSS) W51Coin.bountyCoins(p, paid);
        else if (!p.getBank().add(new Item(995, (int) paid))) p.getInventory().add(new Item(995, (int) paid)); // the old statement
        if (!W51Coin.PLAYER_LOSS) eq("OFF bounty: the paid premium is lost (old leak)", coins() - c0, -paid);
        else { eq("ON bounty: coins conserved", coins() - c0, 0); eq("ON bounty: kept as owed for the player", owed(p), paid); }
    }

    // ---- G8c unchecked adds: Deals.trySplit's add (real code) and place() ----
    static void addFail() throws Exception {
        Player p = who("buyer", true, true); fillBank(p, 2); fillPack(p);
        long g0 = goods(LOGS), c0 = coins();
        if (W51Coin.ADD_FAIL) {
            W51Coin.place(p, LOGS, 40, "unit");
            eq("ON place: 40 logs to the Exchange under the buyer", stockOf(p, LOGS), 40);
            eq("ON place: logs conserved", goods(LOGS) - g0, 40);
            W51Coin.place(p, 995, 700, "unit coins");
            eq("ON place coins: kept as owed", coins() - c0, 700);
            Player q = who("buyer", true, true); fillBank(q, 2);
            W51Coin.place(q, SHRIMP, 1, "unit pack");
            check("ON place: bank full -> pack", q.getInventory().getAmount(SHRIMP) == 1);
        } else {
            boolean ok = p.getBank().add(new Item(LOGS, 40)); // the old statement
            check("OFF unchecked add: refused and nothing placed (old leak: 40 logs paid for and lost)", !ok && goods(LOGS) == g0);
        }
        // Deals.settleOwed's online-full branch and the real Deals split-cancel share place(); the real trySplit add is covered by the shape check.
    }

    // ---- follow-up 11-27, G8 item 7: a quest shop buy into a full pack (the real W51Coin.packOr; the old loop replayed) ----
    static void questPack() throws Exception {
        Player p = who("quester", true, true); p.getBank().add(new Item(995, 1_000)); fillPack(p);
        long c0 = coins(), g0 = goods(SHRIMP), price = 3L * 50;
        Ledger.Wallet.pay(p, price); // QuestSteps.Buy pays first
        if (W51Coin.ADD_FAIL) {
            int in = W51Coin.packOr(p, SHRIMP, 3, "unit quest");
            eq("ON quest buy: none fit the full pack", in, 0);
            eq("ON quest buy: value conserved (coins paid - goods kept x 50)", coins() - c0 + (goods(SHRIMP) - g0) * 50, 0);
            check("ON quest buy: the 3 went to the bank", p.getBank().getAmount(SHRIMP) == 3);
            Player q = who("quester", true, true); Container c = q.getInventory(); setField(c, "items", new Item[2]); setField(c, "capacity", 2); c.add(new Item(FILLER[5]));
            fillBank(q, 1);
            long g1 = goods(SHRIMP);
            eq("ON quest buy: 1 of 3 fits the pack", W51Coin.packOr(q, SHRIMP, 3, "unit quest"), 1);
            eq("ON quest buy: the other 2 on the Exchange under the quester (bank full too)", stockOf(q, SHRIMP), 2);
            eq("ON quest buy: shrimps conserved", goods(SHRIMP) - g1, 3);
        } else {
            for (int i = 0; i < 3; i++) p.getInventory().add(new Item(SHRIMP)); // the old statement (QuestSteps.Buy)
            eq("OFF quest buy: the 150 gp paid buys nothing (old leak)", coins() - c0 + (goods(SHRIMP) - g0) * 50, -150);
        }
    }

    // ---- follow-up 11-27, G8 item 6: millTick's build takes only the planks used ----
    static void millUse() throws Exception {
        int PLANK = 960;
        check("useSplit: build 12 of bank 10 + pack 5 -> 10 + 2", java.util.Arrays.equals(W51Coin.useSplit(12, 10, 5), new int[]{10, 2}));
        check("useSplit: build 4 -> bank only", java.util.Arrays.equals(W51Coin.useSplit(4, 10, 5), new int[]{4, 0}));
        check("useSplit: build 0 / negative -> nothing", java.util.Arrays.equals(W51Coin.useSplit(0, 10, 5), new int[]{0, 0}) && java.util.Arrays.equals(W51Coin.useSplit(-3, 10, 5), new int[]{0, 0}));
        Player bot = who("builder", true, true); bot.getBank().add(new Item(PLANK, 10)); bot.getInventory().add(new Item(PLANK, 5));
        long g0 = goods(PLANK); int build = 12;
        if (W51Coin.ADD_FAIL) {
            W51Coin.millUse(bot, PLANK, build);
            eq("ON mill build 12: exactly 12 planks leave", g0 - goods(PLANK), 12);
            eq("ON mill build 12: 3 kept in the pack", bot.getInventory().getAmount(PLANK), 3);
        } else {
            bot.getBank().remove(new Item(PLANK, Math.min(build, bot.getBank().getAmount(PLANK)))); bot.getInventory().remove(new Item(PLANK, bot.getInventory().getAmount(PLANK))); // the old statement
            eq("OFF mill build 12: 15 planks leave (old leak: 3 more than used)", g0 - goods(PLANK), 15);
        }
    }

    // ---- follow-up 11-27: the real Bounty.playerSold (full bank and pack human), not the helper alone ----
    static void playerSoldReal() throws Exception {
        // Headless, JOBS and Artisans.RECIPES are empty (filled at server start): the board's two lookups are given one entry for logs
        int id = LOGS;
        boolean addedUse = Bounty.INPUT_USERS.putIfAbsent(id, "unit") == null;
        java.util.List<SmartAdventurers.Job> jobsWas = SmartAdventurers.JOBS;
        if (!SmartAdventurers.gatherable(id)) {
            SmartAdventurers.Job j = (SmartAdventurers.Job) unsafeNew(SmartAdventurers.Job.class); setField(j, "prodOv", new int[]{id});
            java.util.List<SmartAdventurers.Job> js = new java.util.ArrayList<>(jobsWas); js.add(j); SmartAdventurers.JOBS = js;
        }
        value(id, 200);
        Map<Integer, Double> was = MarketBrain.bounties;
        Map<Integer, Double> m = new HashMap<>(); m.put(id, 99.0); MarketBrain.bounties = m;
        Bounty.failGeForTest = true; // no GE database headless: the exemption reads 0 (premium as before)
        core.game.bots.AIPlayer art = (core.game.bots.AIPlayer) whoAs(core.game.bots.AIPlayer.class, "payer", true, true);
        art.getBank().add(new Item(995, 100_000));
        java.util.List<core.game.bots.AIPlayer> keep = new java.util.ArrayList<>(Artisans.ARTISAN_BOTS);
        Artisans.ARTISAN_BOTS.clear(); Artisans.ARTISAN_BOTS.add(art);
        Player h = who("human", false, true); fillBank(h, 2); fillPack(h);
        check("playerSold: item " + id + " is on the board", Bounty.wanted(id));
        long c0 = coins(), a0 = Ledger.Wallet.coins(art);
        Throwable after = null;
        try { Bounty.playerSold(h, id, 10); } catch (Throwable e) { after = e; }
        finally { Bounty.failGeForTest = false; MarketBrain.bounties = was; Artisans.ARTISAN_BOTS.clear(); Artisans.ARTISAN_BOTS.addAll(keep); SmartAdventurers.JOBS = jobsWas; if (addedUse) Bounty.INPUT_USERS.remove(id); value(LOGS, 20); }
        long paid = a0 - Ledger.Wallet.coins(art);
        eq("playerSold real: the artisan paid 25% of 10 x 200", paid, 500);
        if (after != null) System.out.println("[TestW51Coin] note: playerSold threw after the coin step (headless chat): " + after);
        if (!W51Coin.PLAYER_LOSS) eq("OFF playerSold real: the premium is lost to the full bank and pack (old leak)", coins() - c0, -500);
        else { eq("ON playerSold real: coins conserved", coins() - c0, 0); eq("ON playerSold real: kept as owed for the human", owed(h), 500); }
    }

    // ---- F17 buyInputs staple check ----
    static void buyInputs() {
        // audit example: 600 gp, 50 vials (v=10) all from the shop: cost 500
        check("F17 old check refuses an affordable staple batch (600 gp, cost 500)", W51Coin.oldRefuses(600, 500, 10, 50));
        check("F17 new check accepts it", !W51Coin.newRefuses(600, 500, W51Coin.shopExtra(10, 50)));
        check("F17 new check refuses at 499", W51Coin.newRefuses(499, 500, W51Coin.shopExtra(10, 50)));
        eq("F17 value 0 staple: top-up 1 gp each", W51Coin.shopExtra(0, 50), 50);
        check("F17 exact coins accepted (value 0: cost 0 + 50)", !W51Coin.newRefuses(50, 0, W51Coin.shopExtra(0, 50)) && W51Coin.newRefuses(49, 0, W51Coin.shopExtra(0, 50)));
        eq("F17 two shop inputs add up (v=10 x5, v=0 x7)", W51Coin.shopExtra(10, 5) + W51Coin.shopExtra(0, 7), 7);
        if (W51Coin.BUY_INPUTS) {
            Player p; try { p = who("herbalist", true, true); p.getBank().add(new Item(995, 600)); } catch (Exception e) { check("fake " + e, false); return; }
            int before = W51Coin.buyInputsOk;
            check("ON staplesRefuse: 600 gp affords cost 500 and counts a saved batch", !W51Coin.staplesRefuse(p, 500, 0, 10, 50) && W51Coin.buyInputsOk == before + 1);
        }
    }

    // ---- follow-up: the real SmartAdventurers.Brain.w6BasicStaff, executed (real Ledger.consume out of a seeded stock) ----
    /** A pack that says it has room but refuses every add: the hasSpaceFor-then-add race the t62 fix 4b refund guards. */
    static final class RefusingPack extends Container {
        RefusingPack() { super(1); }
        @Override public boolean hasSpaceFor(Item item) { return item != null && item.getId() != 1379; }
        @Override public boolean add(Item item) { return false; }
        @Override public boolean add(Item item, boolean fire) { return false; }
        @Override public boolean add(Item item, boolean fire, int slot) { return false; }
        @Override public boolean add(Item... items) { return false; }
    }
    static long lots(int id) { synchronized (Ledger.class) { long n = 0; java.util.Deque<Ledger.Entry> q = Ledger.QUEUES.get(id); if (q != null) for (Ledger.Entry e : q) n += e.qty; return n; } }
    /** Exchange units of id: the real Ledger lots plus what W51Coin.supply booked through the test sink. */
    static long exch(int id) { return lots(id) + stock(id); }
    static void staffReal() throws Exception {
        boolean on = W51Coin.GIVE_BACK;
        java.io.File db = java.io.File.createTempFile("w51ge", ".db"); db.delete(); db.deleteOnExit();
        try { core.game.ge.GEDB.INSTANCE.init(db.getAbsolutePath()); Class.forName("content.custom.AfkTasks"); Class.forName("content.custom.SmartAdventurers"); }
        catch (Throwable t) { check("staffReal: GE database + SmartAdventurers load headless (" + t + ")", false); return; }
        value(1379, 200);
        core.game.ge.GEDB.run(conn -> { try { conn.createStatement().executeUpdate("INSERT INTO bot_offers(item_id,amount) values(" + MIND + ",200)"); } catch (Throwable e) { check("staffReal: sql (" + e + ")", false); } return kotlin.Unit.INSTANCE; });
        MarketBrain.stock.merge(MIND, 200, Integer::sum); // mind runes from stock (200 > 100 + 50), air at the shop (no stock)
        synchronized (Ledger.class) { Ledger.QUEUES.computeIfAbsent(MIND, k -> new java.util.ArrayDeque<>()).addLast(new Ledger.Entry("w51 staffseller", 200, System.currentTimeMillis())); }
        long pm = Ledger.price(MIND), va = Math.max(1, MarketBrain.value(AIR));

        // a: honest full bank + full pack: the room check refuses both runes before any coin moves (both flags)
        Player full = who("staffmage", true, true); mageBank(full); fillPack(full);
        long c0 = coins(), m0 = exch(MIND), a0 = exch(AIR);
        boolean r = brain(full).w6BasicStaff();
        eq("staffReal full: coins conserved", coins() - c0, 0);
        eq("staffReal full: Exchange stock conserved (mind, air)", (exch(MIND) - m0) * 1000 + exch(AIR) - a0, 0);
        check("staffReal full: no runes taken (" + r + ")", full.getBank().getAmount(MIND) + full.getBank().getAmount(AIR) == 0);

        // b: bank full, pack says room but refuses the add: 100 mind out of stock (seller paid), 100 air at the shop
        Player p = who("staffmage", true, true); mageBank(p); setField(p, "inventory", new RefusingPack());
        long c1 = coins(), w1 = Ledger.Wallet.coins(p), m1 = exch(MIND), a1 = exch(AIR), l1 = lots(MIND);
        brain(p).w6BasicStaff();
        long dc = coins() - c1, dm = exch(MIND) - m1, da = exch(AIR) - a1;
        eq("staffReal refused: 100 mind taken out of the real Ledger lots", l1 - lots(MIND), 100);
        eq("staffReal refused: air never stocked (shop)", da, 0);
        if (!on) {
            eq("OFF staffReal: coins minted (old leak) = 100 stock mind x consume price (seller kept the pay)", dc, 100 * pm);
            eq("OFF staffReal: the 100 mind runes are gone from the Exchange", dm, -100);
            eq("OFF staffReal: value conserved only because the mint offsets the vanished runes", dc + pm * dm, 0);
            eq("OFF staffReal: mage whole (stock part refunded at the consume price, shop part refunded)", Ledger.Wallet.coins(p) - w1, 0);
        } else {
            eq("ON staffReal: coins conserved (wallets + OFFLINE)", dc, 0);
            eq("ON staffReal: the 100 mind runes back on the Exchange under the mage", dm * 1000 + stockOf(p, MIND), 100);
            eq("ON staffReal: mage paid the seller for the stock runes, shop air refunded", w1 - Ledger.Wallet.coins(p), 100 * pm);
            eq("ON staffReal: wallets + Exchange stock value conserved", dc + pm * dm, 0);
        }
        check("staffReal refused: shop air price known (" + va + ")", va >= 1);
    }
    /** Bank of exactly 3 slots, all used: 2000 coins, a basic staff (owned, so no staff buy), one filler. No runes. */
    static void mageBank(Player p) throws Exception {
        setField(p, "equipment", new core.game.container.impl.EquipmentContainer(p));
        Container c = p.getBank();
        setField(c, "items", new Item[3]); setField(c, "capacity", 3);
        c.add(new Item(995, 2_000)); c.add(new Item(1379)); c.add(new Item(FILLER[0]));
    }
    static SmartAdventurers.Brain brain(Player p) throws Exception {
        SmartAdventurers.Brain b = (SmartAdventurers.Brain) unsafeNew(SmartAdventurers.Brain.class);
        setField(b, "bot", p);
        return b;
    }
}
