package content.custom;

import core.game.container.Container;
import core.game.container.impl.BankContainer;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;

import java.lang.reflect.Field;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * w62 review: the amulet lane's money paths through the REAL Ledger (consume, settle, Wallet.pay/credit, supply), headless.
 * A temp SQLite GE database (GEDB.init) holds bot_offers; fake bots (Unsafe, real Bank/Container) hold coins and goods.
 * Total = wallets + Wallet.OFFLINE + Ledger lots x guide + goods (bank + pack) x guide: equal before and after every path.
 * Paths: W37Craft.take (bank first, bot stock, shop for wool/mould) as W62Amulets.plan calls it; W62Amulets.sell (Ledger.supply,
 * banked in surplus); the full pack + full bank take (pre-existing W37Craft drop, pinned: w52's placeStock fixes it).
 * args[0] unused; -Dw62.cache (default the rs-harness cache copy run-units.sh uses).
 */
public final class TestW62Ledger {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW62Ledger] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static void eq(String what, long got, long want) { check(what + " = " + want + (got == want ? "" : " (got " + got + ")"), got == want); }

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
    static Player who(String base) throws Exception {
        Player b = (Player) unsafeNew(Player.class);
        setField(b, "name", "w62 " + base + " " + (++seq));
        b.timers = new core.game.system.timer.TimerManager(b);
        b.varpManager = new core.game.node.entity.player.VarpManager(b); b.varpMap = new HashMap<>(); b.saveVarp = new HashMap<>();
        setField(b, "packetDispatch", new core.game.node.entity.player.link.PacketDispatch(b));
        setField(b, "details", unsafeNew(core.game.node.entity.player.info.PlayerDetails.class));
        setField(b, "bank", new BankContainer(b));
        setField(b, "inventory", new Container(28));
        setField(b, "artificial", true);
        setField(b, "active", true);
        ALL.add(b);
        return b;
    }
    static void shrink(Container c, int n, int filler0) throws Exception {
        int coins = c.getAmount(995);
        setField(c, "items", new Item[n]); setField(c, "capacity", n);
        if (coins > 0) c.add(new Item(995, coins));
        for (int i = coins > 0 ? 1 : 0; i < n; i++) c.add(new Item(FILLER[filler0 + i]));
    }
    static final int[] FILLER = {4151, 1038, 1040, 1042, 1044, 1046, 1048, 1050};
    static void value(int id, int v) { MarketBrain.VALUE_CACHE.put(id, new long[]{v, System.currentTimeMillis() + 3_600_000L}); }

    static final int GEM = 1607, BAR = 2357, WOOL = 1759, MOULD = 1595, UNSTRUNG = 1675, STRUNG = 1694;
    static final int[] IDS = {GEM, BAR, WOOL, MOULD, UNSTRUNG, STRUNG};
    static void sql(String q) { core.game.ge.GEDB.run(conn -> { try { conn.createStatement().executeUpdate(q); } catch (Throwable e) { check("sql " + q + " (" + e + ")", false); } return kotlin.Unit.INSTANCE; }); }
    /** Seeds one item: n units in bot_offers and one Ledger lot under the seller's name. */
    static void seed(int id, int n, String seller) {
        sql("INSERT INTO bot_offers(item_id,amount) values(" + id + "," + n + ")");
        MarketBrain.stock.merge(id, n, Integer::sum);
        synchronized (Ledger.class) { Ledger.QUEUES.computeIfAbsent(id, k -> new java.util.ArrayDeque<>()).addLast(new Ledger.Entry(seller, n, System.currentTimeMillis())); }
    }
    static long lots(int id) { synchronized (Ledger.class) { long n = 0; Deque<Ledger.Entry> q = Ledger.QUEUES.get(id); if (q != null) for (Ledger.Entry e : q) n += e.qty; return n; } }
    static long offline() { long s = 0; for (long v : Ledger.Wallet.OFFLINE.values()) s += v; return s; }
    /** Coins + guide value of every good, wherever it is (bot wallets and goods, OFFLINE credits, Ledger lots). */
    static long total() {
        long t = offline();
        for (Player p : ALL) {
            t += Ledger.Wallet.coins(p);
            for (int id : IDS) t += (long) Ledger.price(id) * (p.getBank().getAmount(id) + p.getInventory().getAmount(id));
        }
        for (int id : IDS) t += (long) Ledger.price(id) * lots(id);
        return t;
    }

    public static void main(String[] args) throws Exception {
        String cache = System.getProperty("w62.cache", "<PROJECT-DIR>");
        try { core.cache.Cache.init(cache); } catch (Throwable t) { check("cache " + cache + " loads (" + t + ")", false); finish(); }
        java.io.File db = java.io.File.createTempFile("w62ge", ".db"); db.delete(); db.deleteOnExit();
        try { core.game.ge.GEDB.INSTANCE.init(db.getAbsolutePath()); } catch (Throwable t) { check("GE database " + db + " opens (" + t + ")", false); finish(); }
        try { Class.forName("content.custom.AfkTasks"); Class.forName("content.custom.SmartAdventurers"); } catch (Throwable t) { check("Ledger.settle's classes load headless (" + t + ")", false); finish(); } // AfkTasks first, as the server does (Task <-> AfkTasks init order)
        value(GEM, 500); value(BAR, 150); value(WOOL, 2); value(MOULD, 5); value(UNSTRUNG, 700); value(STRUNG, 900);
        Thread th = new Thread(() -> { try { run(); } catch (Throwable e) { check("no exception (" + e + ")", false); e.printStackTrace(System.out); } }, "Major Update Worker");
        th.start(); th.join();
        finish();
    }

    static void run() throws Exception {
        seed(GEM, 40, "w62 gemseller"); seed(BAR, 40, "w62 barseller"); seed(WOOL, 40, "w62 woolseller");
        eq("bot_offers row read back (gem)", core.game.ge.GrandExchange.Companion.getBotstockForId(GEM), 40);

        // a: the plan's buys (W37Craft.take with r.reserved, as W62Amulets.plan calls it): 2 gems banked, rest from stock
        Player c = who("crafter"); c.getBank().add(new Item(995, 20_000)); c.getBank().add(new Item(GEM, 2));
        long t0 = total(), off0 = offline(), coins0 = Ledger.Wallet.coins(c);
        W37Craft.Run r = new W37Craft.Run(); r.kind = W62Amulets.KIND; r.reserved = true; if (W52Coin.RESERVE_FIX) r.w52Budget = W52Coin.runBudget(Ledger.Wallet.coins(c), W37Craft.MIN_PURSE); // t87rc: as W62Amulets.plan sets it
        int g = W37Craft.take(c, GEM, 6, true, false, r), b = W37Craft.take(c, BAR, 6, true, false, r), w = W37Craft.take(c, WOOL, 6, true, true, r);
        int m = W37Craft.take(c, MOULD, 1, true, true, r); // no mould in stock: the shop (a coin sink at the guide)
        eq("a gems in pack (2 bank + 4 stock)", c.getInventory().getAmount(GEM), 6);
        eq("a bars, wool, mould in pack", (long) b * 100 + w * 10 + m, 6 * 100 + 6 * 10 + 1);
        eq("a sellers credited (OFFLINE) for 4 gems + 6 bars + 6 wool", offline() - off0, 4 * 500 + 6 * 150 + 6 * 2);
        eq("a crafter paid the same + the mould at the shop", coins0 - Ledger.Wallet.coins(c), 4 * 500 + 6 * 150 + 6 * 2 + 5);
        eq("a conserved except the shop mould (coin sink 5, mould value 5 in the pack)", total() - t0, 0);
        eq("a lots down by what was taken", lots(GEM) * 1000 + lots(BAR) * 10 + lots(WOOL), 36 * 1000 + 34 * 10 + 34);
        eq("a stock reserved for the GE worker (gem)", MarketBrain.RESERVED_TAKES.getOrDefault(GEM, 0), 4);

        // b: the end's sale: 6 strung amulets made (inputs used up = the value-add, outside this check) go on as a lot under the crafter
        for (int id : new int[]{GEM, BAR, WOOL}) c.getInventory().remove(new Item(id, c.getInventory().getAmount(id)));
        c.getInventory().add(new Item(STRUNG, 6));
        // b0: the Exchange refuses the item (PriceIndex.canTrade false: nothing allowed yet in this database): kept, not destroyed
        long t1r = total();
        int sold0 = W62Amulets.sell(c, STRUNG, 6, false);
        eq("b0 refused: nothing supplied", sold0, 0);
        eq("b0 refused: conserved (review fix: banked, Ledger.supply would book no lot)", total() - t1r, 0);
        c.getBank().remove(new Item(STRUNG, c.getBank().getAmount(STRUNG))); c.getInventory().remove(new Item(STRUNG, c.getInventory().getAmount(STRUNG)));
        c.getInventory().add(new Item(STRUNG, 6));
        core.game.ge.PriceIndex.INSTANCE.allowItem(STRUNG);
        check("b PriceIndex allows the strung amulet now", core.game.ge.PriceIndex.canTrade(STRUNG));
        long t1 = total();
        boolean glut = MarketBrain.isSurplus(STRUNG);
        int sold = W62Amulets.sell(c, STRUNG, 6, false);
        eq("b sell: none left in the pack", c.getInventory().getAmount(STRUNG), 0);
        if (!glut) eq("b sell: a 6-unit lot under the crafter (real Ledger.supply)", lots(STRUNG), 6); else eq("b surplus: banked", c.getBank().getAmount(STRUNG), 6);
        eq("b sell conserved", total() - t1, 0);
        check("b sell returned " + sold + " (surplus " + glut + ")", sold == (glut ? 0 : 6));

        // c: pre-existing W37Craft.take drop (full pack AND full bank): the units are paid for, then the bank add fails.
        // W62 can't reach it (its batch is sized to the free slots, W37Craft.plan needs 5 free), w52's placeStock fixes it.
        Player f = who("full"); f.getBank().add(new Item(995, 20_000)); shrink(f.getBank(), 3, 0); shrink(f.getInventory(), 1, 4);
        long t2 = total();
        W37Craft.Run r2 = new W37Craft.Run(); r2.reserved = true;
        int got = W37Craft.take(f, BAR, 3, true, false, r2);
        long lost = t2 - total();
        System.out.println("[TestW62Ledger] c full pack + bank: took " + got + ", value lost " + lost + " gp (pre-existing; w52 bots.coin.* placeStock)");
        check("c pinned: 0 placed, the paid bars gone (3 x 150) unless w52 is merged", got == 0 && (lost == 3 * 150 || lost == 0));
    }

    static void finish() {
        System.out.println("[TestW62Ledger] " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
