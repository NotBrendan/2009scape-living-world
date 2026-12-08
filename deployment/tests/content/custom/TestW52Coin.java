package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/**
 * w52-coin-a2 (the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW52Coin <addons-src>/content/custom
 * Ledger.consume / supply / Wallet need a running GE database and Players, so each fixed path is executed against a fake
 * economy (bot wallets + OFFLINE owed + bot stock x price), through the same W52Coin methods the hooks call (buyAll, virtualFare,
 * floorWant/trim, bankOrBack, coinsHome). The flags-off leak of each path is replayed step for step as the source does it today
 * and pinned exactly; the flags-on path must conserve. Hook lines are checked in the source in addition.
 */
public final class TestW52Coin {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW52Coin] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }

    /** The fake economy: wallets by name, owed (OFFLINE), stock units by id with a supplier queue, prices, a day cap. */
    static final class Eco {
        final Map<String, Long> wallet = new HashMap<>(), owed = new HashMap<>();
        final Map<Integer, Integer> stock = new HashMap<>(), price = new HashMap<>();
        final Map<Integer, String> supplier = new HashMap<>();
        long capUsed, cap = 150_000, minted, sunk;
        long coins() { long s = 0; for (long v : wallet.values()) s += v; for (long v : owed.values()) s += v; return s; }
        long stockValue() { long s = 0; for (Map.Entry<Integer, Integer> e : stock.entrySet()) s += (long) e.getValue() * price.get(e.getKey()); return s; }
        long total() { return coins() + stockValue(); }
        void add(String w, long c) { wallet.merge(w, c, Long::sum); }
        /** Ledger.consume: buyer pays the supplier at price for what stock has (at most what it can afford). */
        int consume(String buyer, int id, int n) {
            int unit = price.get(id);
            n = (int) Math.min(n, wallet.getOrDefault(buyer, 0L) / unit);
            int t = Math.min(n, stock.getOrDefault(id, 0));
            if (t <= 0) return 0;
            stock.merge(id, -t, Integer::sum);
            add(buyer, -(long) unit * t); add(supplier.get(id), (long) unit * t);
            return t;
        }
        /** Ledger.supply: units back into stock (the buyer becomes a supplier; paid when they sell). */
        void supply(String who, int id, int n) { stock.merge(id, n, Integer::sum); }
        boolean pay(String who, long c) { if (wallet.getOrDefault(who, 0L) < c) return false; add(who, -c); sunk += c; return true; }
        void give(String who, long c) { add(who, c); minted += c; }
        W52Coin.Cap capOf() { return new W52Coin.Cap() { public boolean book(long c) { if (capUsed + c > cap) return false; capUsed += c; return true; } public void unbook(long c) { capUsed -= c; } }; }
    }

    static Eco alchEco(int natStock) {
        Eco e = new Eco();
        e.price.put(859, 400); e.price.put(561, 180); e.price.put(554, 4); // magic longbow, nature, fire
        e.stock.put(859, 50); e.stock.put(561, natStock); e.stock.put(554, 500);
        e.supplier.put(859, "fletcher"); e.supplier.put(561, "rc"); e.supplier.put(554, "rc2");
        e.add("alcher", 20_000); e.add("fletcher", 0); e.add("rc", 0); e.add("rc2", 0);
        return e;
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        boolean any = Boolean.getBoolean("bots.coin.alchCap") || Boolean.getBoolean("bots.coin.replayVirtual") || Boolean.getBoolean("bots.coin.explorerFloat")
                || Boolean.getBoolean("bots.craft.reserveFix") || Boolean.getBoolean("bots.afk.sellFix");
        check("flags read once: ANY == any of the five properties (" + any + ")", W52Coin.ANY == any);
        check("flags: each static final matches its property", W52Coin.ALCH_CAP == Boolean.getBoolean("bots.coin.alchCap") && W52Coin.REPLAY_VIRTUAL == Boolean.getBoolean("bots.coin.replayVirtual")
                && W52Coin.EXPLORER_FLOAT == Boolean.getBoolean("bots.coin.explorerFloat") && W52Coin.RESERVE_FIX == Boolean.getBoolean("bots.craft.reserveFix") && W52Coin.AFK_SELL_FIX == Boolean.getBoolean("bots.afk.sellFix"));
        if (!any) check("flags off: hour line flags=-----", W52Coin.hourLine().endsWith("flags=-----"));
        else check("flags on: hour line names them", !W52Coin.hourLine().endsWith("flags=-----"));
        { // w64 (c) + N4
            int r0 = W52Coin.supplyRefused;
            check("w64 back: accepted supply is not counted", W52Coin.counted(true, "alcher", 561, 5) && W52Coin.supplyRefused == r0);
            check("w64 back: refused supply is counted", !W52Coin.counted(false, "alcher", 561, 5) && W52Coin.supplyRefused == r0 + 1 && W52Coin.hourLine().contains(" supplyRefused=" + (r0 + 1) + " flags="));
            String w52 = read(dir, "W52Coin.java");
            check("w64 hooks: both world Backs count a refusal, a refused placeStock is not printed as supplied", w52.split(java.util.regex.Pattern.quote("backOrCount("), -1).length == 4 && w52.contains("else if (refused[0]) System.out.println(\"[W52] reserveFix \""));
            check("w64 N4: a sunk replayer fare counts as a paid action", w52.contains("if (ok) { virtualFares++; virtualGp += cost; try { CoinWatch.paid(p, why); } catch (Throwable ignored) { } }"));
        }

        final int n = 10, alch = 768, cost = 400 + 180; // fire staff: no fire runes
        // ---------------- G2: flags off (as SmartAdventurers.highAlch does today): book (alch-cost)*n, consume bows then nats; nats short -> return false
        {
            Eco e = alchEco(5); long t0 = e.total(), c0 = e.coins();
            boolean booked = e.capOf().book((long) (alch - cost) * n);
            int bows = e.consume("alcher", 859, n); int nats = bows < n ? 0 : e.consume("alcher", 561, n);
            boolean minted = bows >= n && nats >= n; // false: return false, the taken units are gone
            check("G2 off: booked only alch-cost = " + (alch - cost) * n + " of a " + alch * n + " gp mint", booked && e.capUsed == (long) (alch - cost) * n);
            check("G2 off: nats short (" + nats + "/10) -> nothing minted, but " + bows + " bows + " + nats + " nats paid and destroyed", !minted && bows == 10 && nats == 5);
            check("G2 off leak pinned: total falls by exactly 10*400+5*180 = 4900 (coins unchanged " + (e.coins() - c0) + ")", t0 - e.total() == 4900 && e.coins() == c0);
            check("G2 off leak: the cap keeps the failed booking", e.capUsed == 1880);
        }
        // ---------------- G2: flags on: buyAll books alch*n, rolls back
        {
            Eco e = alchEco(5); long t0 = e.total(), c0 = e.coins();
            boolean ok = W52Coin.buyAll(new int[]{859, 561, 554}, new int[]{n, n, 0}, (long) alch * n, e.capOf(), (id, k) -> e.consume("alcher", id, k), (id, k) -> e.supply("alcher", id, k), "alcher");
            check("G2 on: short nats -> false, nothing to mint", !ok);
            check("G2 on: total conserved (wallets + stock value) " + t0 + " == " + e.total(), t0 == e.total() && e.coins() == c0);
            check("G2 on: stock units back (bows 50, nats 5)", e.stock.get(859) == 50 && e.stock.get(561) == 5);
            check("G2 on: cap unbooked", e.capUsed == 0);
        }
        {
            Eco e = alchEco(100); long t0 = e.total();
            boolean ok = W52Coin.buyAll(new int[]{859, 561, 554}, new int[]{n, n, 5 * n}, (long) alch * n, e.capOf(), (id, k) -> e.consume("alcher", id, k), (id, k) -> e.supply("alcher", id, k), "alcher");
            if (ok) e.give("alcher", (long) alch * n); // the hook then mints (give or w50's paced casts)
            check("G2 on success: booked the whole mint alch*n = " + alch * n, ok && e.capUsed == (long) alch * n);
            check("G2 on success: total changes by exactly the booked mint less the inputs consumed (alch*n - inputs value)", e.total() - t0 == (long) alch * n - (10L * 400 + 10L * 180 + 50L * 4));
            check("G2 on success: wallet change = mint - inputs paid out; suppliers +inputs", e.wallet.get("fletcher") == 4000 && e.wallet.get("rc") == 1800 && e.wallet.get("rc2") == 200);
        }
        {
            Eco e = alchEco(100); e.capUsed = e.cap - 1000; long t0 = e.total();
            boolean ok = W52Coin.buyAll(new int[]{859, 561, 554}, new int[]{n, n, 0}, (long) alch * n, e.capOf(), (id, k) -> e.consume("alcher", id, k), (id, k) -> e.supply("alcher", id, k), "alcher");
            check("G2 on: cap refusal (1000 left, alch*n 7680) takes nothing", !ok && e.total() == t0 && e.capUsed == e.cap - 1000);
        }
        {   // the first input short: nothing to give back
            Eco e = alchEco(100); e.stock.put(859, 3); long t0 = e.total();
            boolean ok = W52Coin.buyAll(new int[]{859, 561, 554}, new int[]{n, n, 0}, (long) alch * n, e.capOf(), (id, k) -> e.consume("alcher", id, k), (id, k) -> e.supply("alcher", id, k), "alcher");
            check("G2 on: bows short -> the 3 taken go back, conserved", !ok && e.total() == t0 && e.stock.get(859) == 3 && e.capUsed == 0);
        }

        // ---------------- G3a replayer: loan = 2*fare+50, one sea teleport, repay(loan-spent)
        final int lawP = 250, airP = 5; final long fare = Math.max(100, lawP + 3L * airP), loan = fare * 2 + 50;
        {
            Eco e = new Eco(); e.price.put(563, lawP); e.price.put(556, airP); e.stock.put(563, 20); e.stock.put(556, 60); e.supplier.put(563, "rc"); e.supplier.put(556, "rc");
            e.add("rc", 0); e.add("replayer", 0); long c0 = e.coins();
            e.give("replayer", loan); long w0 = e.wallet.get("replayer");
            e.consume("replayer", 563, 1); e.consume("replayer", 556, 3); // payTeleport0 today: runes from the Exchange
            long spent = w0 - e.wallet.get("replayer");
            long back = Math.min(Math.max(0, loan - spent), e.wallet.get("replayer")); e.pay("replayer", back);
            check("G3a off leak pinned: coins rise by exactly the fare " + (lawP + 3 * airP) + " (into the rune supplier)", e.coins() - c0 == lawP + 3L * airP && e.wallet.get("rc") == lawP + 3L * airP);
            check("G3a off leak pinned: 1 law + 3 air leave real stock", e.stock.get(563) == 19 && e.stock.get(556) == 57);
        }
        {
            Eco e = new Eco(); e.price.put(563, lawP); e.price.put(556, airP); e.stock.put(563, 20); e.stock.put(556, 60); e.supplier.put(563, "rc"); e.supplier.put(556, "rc");
            e.add("rc", 0); e.add("replayer", 0); long c0 = e.coins(); long sv0 = e.stockValue();
            e.give("replayer", loan); long w0 = e.wallet.get("replayer");
            boolean paid = W52Coin.virtualFare(fare, c -> e.pay("replayer", c));
            paid &= W52Coin.virtualFare(10, c -> e.pay("replayer", c)); // a toll is already a pure sink (payGate -> payFee -> pay)
            long spent = w0 - e.wallet.get("replayer");
            long back = Math.min(Math.max(0, loan - spent), e.wallet.get("replayer")); e.pay("replayer", back);
            check("G3a on: fares paid", paid && spent == fare + 10);
            check("G3a on: coins conserved (minted loan == sunk fare + toll + repaid) " + e.minted + " == " + e.sunk, e.coins() == c0 && e.minted == e.sunk);
            check("G3a on: stock untouched", e.stockValue() == sv0 && e.stock.get(563) == 20 && e.wallet.get("rc") == 0);
        }

        // ---------------- G3b explorer float: coins gained vs counted mints
        {
            long rawDelta = 500, rawGiven = 0; // bank.add(995, 500): GIVEN untouched
            check("G3b off leak pinned: 500 gp appear with 0 counted (uncounted mint 500)", rawDelta - rawGiven == 500);
            check("G3b on: FLOAT == 500, handed over through Wallet.give (counted), see source check", W52Coin.FLOAT == 500);
        }
        {   // follow-up 11-27: the float's leftover at retirement / logout (real W52Coin.floatBack, fake wallet + counted mint/sink)
            Eco e = new Eco(); e.add("seeker", 0);
            e.give("seeker", W52Coin.FLOAT);              // explorerFloat: counted mint
            e.pay("seeker", 120); e.pay("seeker", 80);    // two tolls (Wallet.pay sinks)
            long left = e.wallet.get("seeker");
            check("G3b off leak pinned: 300 gp left in a retiring bot die uncounted (minted 500, sunk 200)", left == 300 && e.minted - e.sunk == 300);
            Map<String, Long> fl = new HashMap<>(); fl.put("seeker", W52Coin.FLOAT);
            long k = W52Coin.floatBack(fl, "seeker", left, a -> e.pay("seeker", a));
            check("G3b on: leftover 300 sunk, minted == sunk (" + e.minted + " == " + e.sunk + "), wallet 0", k == 300 && e.minted == e.sunk && e.wallet.get("seeker") == 0);
            check("G3b on: a second call (retire, then the pulse sees it inactive) does nothing", W52Coin.floatBack(fl, "seeker", 999, a -> { throw new AssertionError(); }) == -1);
            check("G3b on: a bot that never got a float: nothing", W52Coin.floatBack(new HashMap<>(), "doors1", 700, a -> { throw new AssertionError(); }) == -1);
            Eco g = new Eco(); g.add("rich", 1000); g.give("rich", W52Coin.FLOAT); g.pay("rich", 50);
            Map<String, Long> fl2 = new HashMap<>(); fl2.put("rich", W52Coin.FLOAT);
            check("G3b on: own coins on top: at most the float (500) is sunk", W52Coin.floatBack(fl2, "rich", g.wallet.get("rich"), a -> g.pay("rich", a)) == 500 && g.wallet.get("rich") == 950);
            Map<String, Long> fl3 = new HashMap<>(); fl3.put("broke", W52Coin.FLOAT);
            check("G3b on: all spent on tolls -> 0 sunk, key cleared", W52Coin.floatBack(fl3, "broke", 0, a -> { throw new AssertionError(); }) == 0 && fl3.isEmpty());
        }

        // ---------------- F10 W37Craft reserved buys
        {
            long purse = 1500, unit = 100;
            int oldWant = (int) Math.min(Integer.MAX_VALUE, purse / unit); // reserved: coins / unit
            check("F10 off leak pinned: reserved buy below MIN_PURSE may spend the whole purse (15 units, 1500 gp)", oldWant == 15);
            check("F10 on: below MIN_PURSE -> 0", W52Coin.floorWant(purse, unit, W37Craft.MIN_PURSE) == 0 && W52Coin.trim(13, purse, unit, W37Craft.MIN_PURSE) == 0);
            check("F10 on: 2600 gp, unit 100 -> at most 6 (purse stays >= 2000)", W52Coin.trim(13, 2600, 100, W37Craft.MIN_PURSE) == 6 && 2600 - 6 * 100 >= W37Craft.MIN_PURSE);
            check("F10 on: a small want is kept", W52Coin.trim(4, 50_000, 100, W37Craft.MIN_PURSE) == 4);
        }
        {   // follow-up 11-27: the run budget (audit-1 F10 budgetLeft). Plan purse 9000; herbs 13 x 100, then vials whose price rose 3x (300)
            long minP = W37Craft.MIN_PURSE, purse0 = 9000;
            long oldSpend = 13 * 100 + 13 * 300; // reserved, coins/unit; the MIN_PURSE-only trim allows the same (7700-2000)/300 = 19 >= 13
            check("F10 off / floor-only leak pinned: the run spends 5200 of 9000 (58%, the quarter rule skipped)", oldSpend == 5200 && W52Coin.trim(13, 7700, 300, minP) == 13);
            long budget = W52Coin.runBudget(purse0, minP), coins = purse0;
            check("F10 budget: min(purse/4, purse-MIN_PURSE) = 2250", budget == 2250);
            int h = W52Coin.budgetWant(13, coins, 100, minP, budget); coins -= h * 100L; budget -= h * 100L;
            int v = W52Coin.budgetWant(13, coins, 300, minP, budget); coins -= v * 300L; budget -= v * 300L;
            long spend = purse0 - coins;
            check("F10 on: 13 herbs then 3 vials (spend " + spend + " <= 2250 = purse/4, purse " + coins + " >= MIN_PURSE)", h == 13 && v == 3 && spend <= purse0 / 4 && coins >= minP && budget >= 0);
            check("F10 on: purse below MIN_PURSE at plan time -> budget 0, no buys", W52Coin.runBudget(1500, minP) == 0 && W52Coin.budgetWant(13, 1500, 1, minP, W52Coin.runBudget(1500, minP)) == 0);
            check("F10 on: 2400 gp -> budget 400 (the floor binds before the quarter)", W52Coin.runBudget(2400, minP) == 400 && W52Coin.budgetWant(13, 2400, 100, minP, 400) == 4);
            check("F10 on: budget spent -> 0", W52Coin.budgetWant(5, 50_000, 10, minP, 0) == 0 && W52Coin.budgetWant(5, 50_000, 10, minP, -30) == 0);
        }
        {   // paid stock, pack and bank full
            Eco e = new Eco(); e.price.put(227, 10); e.stock.put(227, 100); e.supplier.put(227, "potter"); e.add("potter", 0); e.add("crafter", 5000);
            long t0 = e.total();
            int b = e.consume("crafter", 227, 13); // the bank add result ignored today: the vials vanish
            check("F10 off leak pinned: 13 vials paid (130 gp to the seller) and dropped: total falls by 130", b == 13 && t0 - e.total() == 130);
            Eco f = new Eco(); f.price.put(227, 10); f.stock.put(227, 100); f.supplier.put(227, "potter"); f.add("potter", 0); f.add("crafter", 5000);
            long t1 = f.total();
            int b2 = f.consume("crafter", 227, 13);
            int r = W52Coin.bankOrBack(k -> false, (id, k) -> f.supply("crafter", id, k), 227, b2);
            check("F10 on: pack and bank full -> supplied back, total conserved", r == 2 && f.total() == t1 && f.stock.get(227) == 100);
            int[] banked = {0};
            check("F10 on: room in the bank -> banked, nothing supplied", W52Coin.bankOrBack(k -> { banked[0] += k; return true; }, (id, k) -> { throw new AssertionError(); }, 227, 7) == 1 && banked[0] == 7);
        }

        // ---------------- G19 ::afk sell coins
        {
            long lost = 0; int amt = 4321; boolean bankOk = false, packOk = false;
            if (!bankOk && !packOk) lost = amt; // today: if (!bank.add) pack.add -- the result ignored
            check("G19 off leak pinned: full bank and pack lose all " + amt + " gp", lost == amt);
            Eco e = new Eco();
            int r = W52Coin.coinsHome(k -> false, k -> false, k -> e.owed.merge("owner", (long) k, Long::sum), amt);
            check("G19 on: owed, coins conserved", r == 3 && e.coins() == amt && e.owed.get("owner") == amt);
            long[] bank = {0}, pack = {0};
            check("G19 on: bank first", W52Coin.coinsHome(k -> { bank[0] += k; return true; }, k -> { pack[0] += k; return true; }, k -> { throw new AssertionError(); }, amt) == 1 && bank[0] == amt && pack[0] == 0);
            check("G19 on: then the pack", W52Coin.coinsHome(k -> false, k -> { pack[0] += k; return true; }, k -> { throw new AssertionError(); }, amt) == 2 && pack[0] == amt);
        }

        // ---------------- hook lines (source shape)
        String sa = read(dir, "SmartAdventurers.java"), lg = read(dir, "Ledger.java"), sc = read(dir, "Scenarios.java"), ex = read(dir, "Explorers.java"), w37 = read(dir, "W37Craft.java"), afk = read(dir, "AfkTasks.java");
        check("hook G2: alchBuy before the give, old booking/consumes only flag off",
                sa.contains("if (W52Coin.ALCH_CAP && !W52Coin.alchBuy(bot, bow, n, fireStaff, (long) alch * n)) return false;")
                && sa.contains("if (!W52Coin.ALCH_CAP && Ledger.consume(bot, bow, n, \"alch\") < n) return false;")
                && sa.contains("if (!W52Coin.ALCH_CAP && w60 == null && !Ledger.alchRoom((long) (alch - cost) * n)) return false;")
                && sa.contains("if (!W52Coin.ALCH_CAP) if (w60 == null) if (!Ledger.CLERK_FIX2 && !Ledger.alchRoom((long) (alch - cost) * n)) return false;")
                && sa.indexOf("W52Coin.alchBuy(bot") < sa.indexOf("Ledger.Wallet.give(bot, (long) alch * n);"));
        check("hook G3a: payTeleport0 first line + Scenarios on/off", lg.contains("static boolean payTeleport0(Player p, String why) {\n            if (W52Coin.REPLAY_VIRTUAL && W52Coin.isVirtual(p)) return W52Coin.virtualTeleport(")
                && sc.contains("if (W52Coin.REPLAY_VIRTUAL && PAY) W52Coin.virtualOn(bot);") && sc.contains("if (W52Coin.REPLAY_VIRTUAL) W52Coin.virtualOff(bot);"));
        check("hook G3b: explorerFloat else the old bank add", ex.contains("if (W52Coin.EXPLORER_FLOAT) W52Coin.explorerFloat(bot);") && ex.contains("else try { bot.getBank().add(new core.game.node.item.Item(995, 500)); }"));
        check("hook F10: two trims + placeStock, old placement in else", w37.split("W52Coin.RESERVE_FIX && r != null && r.reserved\\) want = W52Coin.trim", -1).length == 3 && w37.contains("else W52Coin.placeStock(p, id, b); }")
                && w37.contains("else if (!p.getInventory().add(new Item(id, b))) { p.getBank().add(new Item(id, b));"));
        check("hook G3b follow-up: floatHome before the retire clear and on the inactive pulse", ex.contains("if (W52Coin.EXPLORER_FLOAT) W52Coin.floatHome(bot);")
                && ex.contains("if (W52Coin.EXPLORER_FLOAT && !bot.isActive()) { W52Coin.floatHome(bot); return true; }")
                && ex.indexOf("W52Coin.floatHome(bot); // w52 follow-up (-Dbots.coin.explorerFloat)") < ex.indexOf("((AIPlayer) bot).clear(); } catch (Throwable t) { System.out.println(\"[Explore] could not retire \" + bot.getUsername() + \": \" + t); }\n                nextThink"));
        check("hook F10 follow-up: run budget set at plan, spent after each reserved buy", w37.contains("if (W52Coin.RESERVE_FIX) r.w52Budget = W52Coin.runBudget(purse, MIN_PURSE);")
                && w37.contains("if (W52Coin.RESERVE_FIX) { W52Coin.spent(p, r);") && w37.contains("if (W52Coin.RESERVE_FIX) W52Coin.spent(p, r);"));
        check("hook G19: sellCoins else the old line", afk.contains("if (W52Coin.AFK_SELL_FIX) W52Coin.sellCoins(p, bankC, amt);") && afk.contains("else if (!bankC.add(new Item(COINS, amt))) p.getInventory().add(new Item(COINS, amt));"));

        Thread th = new Thread(() -> { try { reservedReal(); } catch (Throwable e) { check("F10 real: no exception (" + e + ")", false); e.printStackTrace(System.out); } }, "Major Update Worker"); // the thread Ledger.assertThread expects
        th.start(); th.join();

        System.out.println("[TestW52Coin] " + pass + " pass, " + fail + " fail");
        if (fail > 0) { System.out.println("[TestW52Coin] FAIL"); System.exit(1); }
    }

    // ---------------- follow-up: the real W37Craft.take (reserved run buy out of bot stock), executed headless with the real Ledger
    static final java.util.List<core.game.node.entity.player.Player> ALL = new java.util.ArrayList<>();
    static Object unsafeNew(Class<?> c) throws Exception {
        java.lang.reflect.Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe"); f.setAccessible(true);
        Object u = f.get(null);
        return u.getClass().getMethod("allocateInstance", Class.class).invoke(u, c);
    }
    static void setField(Object o, String name, Object v) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try { java.lang.reflect.Field f = c.getDeclaredField(name); f.setAccessible(true); f.set(o, v); return; } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
    static core.game.node.entity.player.Player who(String base) throws Exception {
        core.game.node.entity.player.Player b = (core.game.node.entity.player.Player) unsafeNew(core.game.node.entity.player.Player.class);
        setField(b, "name", "w52 " + base);
        b.timers = new core.game.system.timer.TimerManager(b);
        b.varpManager = new core.game.node.entity.player.VarpManager(b); b.varpMap = new HashMap<>(); b.saveVarp = new HashMap<>();
        setField(b, "packetDispatch", new core.game.node.entity.player.link.PacketDispatch(b));
        setField(b, "details", unsafeNew(core.game.node.entity.player.info.PlayerDetails.class));
        setField(b, "bank", new core.game.container.impl.BankContainer(b));
        setField(b, "inventory", new core.game.container.Container(28));
        setField(b, "artificial", true);
        setField(b, "active", true);
        ALL.add(b);
        return b;
    }
    /** Shrinks c to n slots, all used: the first item, then fillers the test never buys. */
    static void full(core.game.container.Container c, int n, core.game.node.item.Item first) throws Exception {
        setField(c, "items", new core.game.node.item.Item[n]); setField(c, "capacity", n);
        int i = 0;
        if (first != null) { c.add(first); i++; }
        int[] filler = {4151, 1038, 1040, 1042};
        for (; i < n; i++) c.add(new core.game.node.item.Item(filler[i]));
    }
    static final int GEM = 1607;
    static long lots(int id) { synchronized (Ledger.class) { long n = 0; java.util.Deque<Ledger.Entry> q = Ledger.QUEUES.get(id); if (q != null) for (Ledger.Entry e : q) n += e.qty; return n; } }
    /** Wallets + OFFLINE + guide value of the gems held and on the Exchange (Ledger lots). */
    static long total() {
        long t = 0;
        for (long v : Ledger.Wallet.OFFLINE.values()) t += v;
        for (core.game.node.entity.player.Player p : ALL) t += Ledger.Wallet.coins(p) + (long) Ledger.price(GEM) * (p.getBank().getAmount(GEM) + p.getInventory().getAmount(GEM));
        return t + (long) Ledger.price(GEM) * lots(GEM);
    }
    static void reservedReal() throws Exception {
        String cache = System.getProperty("w52.cache", "<PROJECT-DIR>");
        try { core.cache.Cache.init(cache); } catch (Throwable t) { check("F10 real: cache " + cache + " loads (" + t + ")", false); return; }
        java.io.File db = java.io.File.createTempFile("w52ge", ".db"); db.delete(); db.deleteOnExit();
        try { core.game.ge.GEDB.INSTANCE.init(db.getAbsolutePath()); Class.forName("content.custom.AfkTasks"); Class.forName("content.custom.SmartAdventurers"); }
        catch (Throwable t) { check("F10 real: GE database + classes load headless (" + t + ")", false); return; }
        MarketBrain.VALUE_CACHE.put(GEM, new long[]{500, System.currentTimeMillis() + 3_600_000L});
        core.game.ge.GEDB.run(conn -> { try { conn.createStatement().executeUpdate("INSERT INTO bot_offers(item_id,amount) values(" + GEM + ",40)"); } catch (Throwable e) { check("F10 real: sql (" + e + ")", false); } return kotlin.Unit.INSTANCE; });
        MarketBrain.stock.merge(GEM, 40, Integer::sum);
        synchronized (Ledger.class) { Ledger.QUEUES.computeIfAbsent(GEM, k -> new java.util.ArrayDeque<>()).addLast(new Ledger.Entry("w52 gemseller", 40, System.currentTimeMillis())); }
        core.game.ge.PriceIndex.INSTANCE.allowItem(GEM); // so a supply back is booked, not refused
        boolean on = W52Coin.RESERVE_FIX;
        long unit = Ledger.price(GEM);

        // a reserved run's gem buy for a crafter whose bank (20000 gp + fillers) and pack are both full
        core.game.node.entity.player.Player c = who("crafter");
        full(c.getBank(), 3, new core.game.node.item.Item(995, 20_000)); full(c.getInventory(), 1, null);
        W37Craft.Run r = new W37Craft.Run(); r.reserved = true;
        if (on) r.w52Budget = W52Coin.runBudget(Ledger.Wallet.coins(c), W37Craft.MIN_PURSE); // as W37Craft's plan sets it with the flag
        long t0 = total(), l0 = lots(GEM), w0 = Ledger.Wallet.coins(c);
        int got = W37Craft.take(c, GEM, 6, true, false, r);
        long dt = total() - t0, dl = lots(GEM) - l0;
        check("F10 real: nothing carried (pack full) (" + got + ")", got == 0);
        check("F10 real: crafter paid 6 x " + unit + " to the seller (" + (w0 - Ledger.Wallet.coins(c)) + ")", w0 - Ledger.Wallet.coins(c) == 6 * unit);
        if (!on) {
            check("F10 off leak pinned: 6 paid-for gems destroyed (bank add ignored), value -" + 6 * unit + " (" + dt + ")", dt == -6 * unit);
            check("F10 off: lots down 6 (" + dl + ")", dl == -6);
        } else {
            check("F10 on: wallets + OFFLINE + Exchange stock value conserved (" + dt + ")", dt == 0);
            check("F10 on: the 6 gems supplied back (lots net 0) (" + dl + ")", dl == 0);
            check("F10 on: run budget charged the buy (" + r.w52Budget + ")", r.w52Budget == W52Coin.runBudget(w0, W37Craft.MIN_PURSE) - 6 * unit);
        }
    }
}
