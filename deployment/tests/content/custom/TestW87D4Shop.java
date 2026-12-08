package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * w87 D4 shop-bought chain inputs (sand + soda ash only), go/no-go p42-docs the design notes
 * section 6, unit tests 1-4 plus wiring; w87b: 6-7 (review F1, batch-pending caps) and 8 (F2, choose under D4). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW87D4Shop <addons-src>/content/custom
 * Run bare (flag off) and with -Dartisans.shopInputs.d4=true. Artisans wiring is mostly
 * read from the source; W87Shop's rules are pure (bot names, coin numbers, a clock) and are run here.
 */
public final class TestW87D4Shop {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW87D4Shop] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    static String body(String src, String start, String end) { int i = src.indexOf(start); int j = i < 0 ? -1 : src.indexOf(end, i); return i < 0 || j < 0 ? "" : src.substring(i, j); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String ar = read(dir, "Artisans.java"), ws = read(dir, "W87Shop.java"), led = read(dir, "Ledger.java"), rec = read(dir, "artisan-recipes.json");
        final boolean on = Boolean.getBoolean("artisans.shopInputs.d4");
        String buy = body(ar, "static synchronized boolean buyInputs(", "/** Audit E-16: inputs already taken");

        // F: flag and knobs
        check("F flag follows -Dartisans.shopInputs.d4 (" + on + "); " + W87Shop.flagsLine(),
                W87Shop.ON == on && W87Shop.CAP_HOUR == Long.getLong("artisans.shopInputs.d4.capHour", 5000L) && W87Shop.BOT_CAP == 500
                        && W87Shop.FLOOR == SmartAdventurers.Brain.BROKE_LINE && W87Shop.BUYS_HOUR < 60 && W87Shop.BOT_BUYS < 25
                        && W87Shop.flagsLine().startsWith("[W87] flags: d4=" + on + " capHour=")
                        && ar.contains("static final boolean D4 = Boolean.getBoolean(\"artisans.shopInputs.d4\");"));

        // A: the static allow-list is sand + soda ash, both consumed by the stocked molten glass row, neither a staple
        boolean glass = rec.contains("\"product\":1775,\"productName\":\"Molten glass\"") && rec.contains("{\"id\":1781,\"name\":\"Soda ash\",\"amount\":1}")
                && rec.contains("{\"id\":1783,\"name\":\"Bucket of sand\",\"amount\":1}");
        check("A allow-list " + W87Shop.ALLOW + " = {1781 soda ash, 1783 bucket of sand}, molten glass row in the JSON " + glass + ", not staples, other ids refused",
                W87Shop.ALLOW.size() == 2 && W87Shop.ALLOW.contains(1781) && W87Shop.ALLOW.contains(1783) && glass
                        && W87Shop.d4(1783, false) && W87Shop.d4(1781, false) && !W87Shop.d4(1783, true) && !W87Shop.d4(227, false) && !W87Shop.d4(1775, false)
                        && !W87Shop.d4(6571, false) && ar.contains("STAPLES = new java.util.HashSet<>(java.util.Arrays.asList(227, 229, 1925, 1931, 1935, 1733, 1734, 1755, 2347));"));

        // 1. flag off: no new Wallet.pay site reachable. W87Shop moves no coins itself; Artisans' coin calls = train-96 (pay 1,
        //    give 2, payTeleport 2); every W87Shop use in Artisans is behind D4; the train-96 staple and L481 pay lines are unchanged text.
        String stapleLine = "                if (!W3Skills.staple(plan.r.trade, plan.r.inIds[k], STAPLES.contains(plan.r.inIds[k]))) return false; // W3 fix 2: eye of newt is a shop staple for the herbalist";
        String payLine = "            if (shop[k] > 0) { long w85Gp = (long) Math.max(1, MarketBrain.value(plan.r.inIds[k])) * shop[k]; if (!Ledger.Wallet.pay(who, w85Gp)) { giveBack(plan, who, got, W51Coin.GIVE_BACK ? W51Coin.sunk(shop, k - 1) : null, \"couldn't get every input for\"); return false; } W85Drops.shopPaid(w85Gp); got[k] += shop[k]; need[k] -= shop[k]; } // w85 counter (log only): shop-input gp"; // train-98: the L481 pay line as merged with w85's count-only counter (same amount, same pay call)
        boolean gated = true; int uses = 0;
        for (String l : ar.split("\n")) if (l.contains("W87Shop.")) { uses++; if (!l.trim().startsWith("if (D4")) gated = false; }
        boolean noCoins = !ws.contains("Wallet.") && !ws.contains("Ledger.") && !ws.contains(".give(") && !ws.contains(".pay(") && !ws.contains("credit(");
        check("1 flag off: W87Shop moves no coins " + noCoins + "; Artisans Wallet.pay/give/payTeleport = " + count(ar, "Wallet.pay(") + "/" + count(ar, "Wallet.give(") + "/" + count(ar, "Wallet.payTeleport(")
                        + " (train-96 1/2/2); " + uses + " W87Shop uses, all behind D4 " + gated + "; staple + L481 pay lines unchanged; D4 off -> the staple line is the else branch",
                noCoins && count(ar, "Wallet.pay(") == 1 && count(ar, "Wallet.give(") == 2 && count(ar, "Wallet.payTeleport(") == 2 && count(ar, "Wallet.payFee(") == 0
                        && gated && uses == 5 && buy.contains(stapleLine) && buy.contains(payLine)
                        && buy.contains("return false; } else // w87 D4") && buy.indexOf("return false; } else // w87 D4") < buy.indexOf(stapleLine));

        // 2. flag on: spend an hour never passes the cap. cap+1 refused, recipe skipped (admit runs in the check loop, before
        //    anything is taken or paid; a refusal is `return false`), and repeating the refused request books nothing.
        W87Shop.resetForTest();
        long t0 = 10 * W87Shop.HOUR_MS + 5;
        long per = W87Shop.BOT_CAP; int bots = (int) (W87Shop.CAP_HOUR / per); long rest = W87Shop.CAP_HOUR - bots * per;
        for (int b = 0; b < bots; b++) { if (W87Shop.admit("bot" + b, 100_000, 0, per, t0) == W87Shop.OK) W87Shop.book("bot" + b, per, t0); }
        if (rest > 0 && W87Shop.admit("botR", 100_000, 0, rest, t0) == W87Shop.OK) W87Shop.book("botR", rest, t0);
        boolean atCap = W87Shop.fleetGp == W87Shop.CAP_HOUR || W87Shop.fleetBuys >= W87Shop.BUYS_HOUR;
        long gpBefore = W87Shop.totalGp, buysBefore = W87Shop.totalBuys, ref0 = W87Shop.refusedByCap;
        int r1 = W87Shop.admit("fresh", 100_000, 0, 1, t0);
        for (int i = 0; i < 100; i++) W87Shop.admit("fresh", 100_000, 0, 1, t0);
        boolean noBook = W87Shop.totalGp == gpBefore && W87Shop.totalBuys == buysBefore && W87Shop.fleetGp <= W87Shop.CAP_HOUR;
        // per bot: 500 ok, +1 refused; another bot fine; next hour fresh
        long t1 = t0 + W87Shop.HOUR_MS;
        boolean b1 = W87Shop.admit("a", 100_000, 0, 500, t1) == W87Shop.OK; W87Shop.book("a", 500, t1);
        boolean b2 = W87Shop.admit("a", 100_000, 0, 1, t1) == W87Shop.CAP && W87Shop.admit("b", 100_000, 0, 500, t1) == W87Shop.OK && W87Shop.admit("b", 100_000, 0, 501, t1) == W87Shop.CAP;
        // buy counts: BOT_BUYS per bot, BUYS_HOUR fleet
        long t2 = t1 + W87Shop.HOUR_MS; for (int i = 0; i < W87Shop.BOT_BUYS; i++) W87Shop.book("c", 1, t2);
        boolean b3 = W87Shop.admit("c", 100_000, 0, 1, t2) == W87Shop.CAP;
        long t3 = t2 + W87Shop.HOUR_MS; for (int i = 0; i < W87Shop.BUYS_HOUR; i++) W87Shop.book("d" + i, 1, t3);
        boolean b4 = W87Shop.admit("new", 100_000, 0, 1, t3) == W87Shop.CAP;
        int admitAt = buy.indexOf("if (!W87Shop.admit("), takeAt = buy.indexOf("int[] got = new int["), payAt = buy.indexOf("Ledger.Wallet.pay(");
        boolean wired = admitAt > 0 && admitAt < takeAt && takeAt < payAt && buy.contains("if (!W87Shop.admit(who, Ledger.Wallet.coins(who), cost + d4Gp, d4Gp, d4N, g87)) return false; d4Gp += g87; d4N++;");
        check("2 cap: fleet at " + W87Shop.CAP_HOUR + " (" + atCap + "), cap+1 -> " + r1 + " (CAP=1), 101 refusals booked nothing " + noBook + " (refused +" + (W87Shop.refusedByCap - ref0)
                        + "); bot 500 ok " + b1 + ", 501st gp refused / other bot ok " + b2 + "; bot buys " + W87Shop.BOT_BUYS + " " + b3 + "; fleet buys " + W87Shop.BUYS_HOUR + " " + b4
                        + "; admit before take/pay, refusal = return false " + wired,
                atCap && r1 == W87Shop.CAP && noBook && W87Shop.refusedByCap - ref0 >= 101 && b1 && b2 && b3 && b4 && wired);

        // 2b. broke floor: a bot under (or pushed under) its floor never shop-buys
        W87Shop.resetForTest(); long bs = W87Shop.brokeSkips; int F = W87Shop.FLOOR;
        boolean fl = W87Shop.admit("p", F - 1, 0, 1, t0) == W87Shop.BROKE && W87Shop.admit("p", 1000, 500, 1000 - 500 - F + 1, t0) == W87Shop.BROKE
                && W87Shop.admit("p", 1000, 500, 1000 - 500 - F, t0) == W87Shop.OK && W87Shop.admit("p", 0, 0, 1, t0) == W87Shop.BROKE;
        check("2b broke floor " + F + ": under -> BROKE, exactly at floor after the buy -> OK; brokeSkips +" + (W87Shop.brokeSkips - bs), fl && W87Shop.brokeSkips - bs == 3);

        // 3. a failed pay gives the inputs back and takes 0 coins: Wallet.pay checks the purse before touching anything; the
        //    L481 failure branch is giveBack + return false; the D4 booking line comes right after it (reached only on success).
        int pl = buy.indexOf(payLine), bk = buy.indexOf("if (D4 && shop[k] > 0 && W87Shop.d4(");
        String between = pl < 0 || bk < 0 ? "x" : buy.substring(pl + payLine.length(), bk).trim();
        String pay = body(led, "public static boolean pay(Player p, long amount) {", "addPaid(amount);");
        boolean give = ar.contains("if (!who.getBank().add(new Item(plan.r.inIds[k], got[k])))");
        // model: purse 300, a shop buy of 450 fails -> coins 300, booked 0, inputs taken so far (got) back in the bank
        W87Shop.resetForTest(); long purse = 300; int[] bank = {0}; int got = 7;
        boolean paidOk = purse >= 450; if (paidOk) { purse -= 450; W87Shop.book("m", 450, t0); } else { bank[0] += got; got = 0; }
        check("3 failed pay: Wallet.pay returns false before any remove " + pay.contains("if (coins(p) < amount) return false;") + "; booking line right after L481 " + between.isEmpty()
                        + "; giveBack to bank " + give + "; model purse " + purse + " booked " + W87Shop.totalGp + " bank " + bank[0],
                pay.contains("if (coins(p) < amount) return false;") && between.isEmpty() && bk > pl && give && purse == 300 && W87Shop.totalGp == 0 && bank[0] == 7);

        // 4. fleet total after N buys == start - sum(paid); sum(paid) under one CoinWatch kind
        W87Shop.resetForTest(); long[] fleet = new long[12]; java.util.Random rng = new java.util.Random(87);
        for (int i = 0; i < fleet.length; i++) fleet[i] = 300 + rng.nextInt(5000);
        long start = 0; for (long c : fleet) start += c; long sum = 0; int n = 0; long now = t0;
        for (int i = 0; i < 400; i++) {
            int b = rng.nextInt(fleet.length); long g = 1 + rng.nextInt(120); long committed = rng.nextInt(200); now += 30_000;
            if (W87Shop.admit("f" + b, fleet[b], committed, g, now) != W87Shop.OK) continue;
            if (fleet[b] < g) continue; // Wallet.pay false: nothing taken, nothing booked
            fleet[b] -= g; W87Shop.book("f" + b, g, now); sum += g; n++;
        }
        long end = 0; for (long c : fleet) end += c;
        boolean oneKind = count(ws, "CoinWatch.paid(") == 1 && ws.contains("CoinWatch.paid(who, KIND);") && ws.contains("static final String KIND = \"shop-input\";")
                && ws.contains("System.out.println(\"[Paid] \" + who.getUsername() + \" \" + KIND + \" \" + paid + \" gp (");
        boolean neverBroke = true; for (long c : fleet) if (c < 0) neverBroke = false;
        check("4 coin sum: " + n + " buys, fleet " + start + " -> " + end + " = start - sum(paid " + sum + "); totalGp " + W87Shop.totalGp + "; one kind '" + W87Shop.KIND + "' " + oneKind,
                n > 0 && end == start - sum && W87Shop.totalGp == sum && W87Shop.totalBuys == n && oneKind && neverBroke);

        // 5. hour line and its reset
        String line = W87Shop.hourLine(), line2 = W87Shop.hourLine();
        check("5 hour line: " + line,
                line.matches("\\[W87\\] hour: buys=\\d+ gp=\\d+ refusedByCap=\\d+ brokeSkips=\\d+ totalBuys=\\d+ totalGp=\\d+ capHour=\\d+")
                        && line.contains("buys=" + n + " gp=" + sum) && line2.startsWith("[W87] hour: buys=0 gp=0 refusedByCap=0 brokeSkips=0")
                        && ws.contains("new java.util.Timer(\"w87-hour\", true)") && ws.contains("if (ON) {"));

        // 6. w87b F1: a batch's D4 inputs are admitted against booked + pending gp/buys, so the whole batch must fit.
        //    Per-bot edge: 300 + 300 at bot 0 -> second input refused, nothing booked; 250 + 250 = 500 ok, 250 + 251 refused.
        //    Buys: a bot with 9 booked buys can't add a 2-input batch (pending 1 -> 11th refused).
        W87Shop.resetForTest(); long t6 = 20 * W87Shop.HOUR_MS + 5;
        boolean p1 = W87Shop.admit("z", 100_000, 0, 0, 0, 300, t6) == W87Shop.OK && W87Shop.admit("z", 100_000, 300, 300, 1, 300, t6) == W87Shop.CAP;
        boolean p0 = W87Shop.totalGp == 0 && W87Shop.totalBuys == 0;
        boolean p2 = W87Shop.admit("y", 100_000, 250, 250, 1, 250, t6) == W87Shop.OK && W87Shop.admit("y", 100_000, 250, 250, 1, 251, t6) == W87Shop.CAP;
        for (int i = 0; i < W87Shop.BOT_BUYS - 1; i++) W87Shop.book("x", 1, t6);
        boolean p3 = W87Shop.admit("x", 100_000, 0, 0, 0, 1, t6) == W87Shop.OK && W87Shop.admit("x", 100_000, 1, 1, 1, 1, t6) == W87Shop.CAP;
        boolean wired6 = buy.contains("long d4Gp = 0; int d4N = 0;") && buy.contains("cost + d4Gp, d4Gp, d4N, g87)) return false; d4Gp += g87; d4N++;");
        check("6 F1 per-bot edge: 300+300 second refused " + p1 + ", nothing booked " + p0 + "; 250+250 ok / 250+251 refused " + p2 + "; 9 buys + 2-input batch refused " + p3 + "; Artisans passes pending gp+buys " + wired6,
                p1 && p0 && p2 && p3 && wired6);

        // 7. w87b F1: fleet edge. Fleet booked to capHour - 400 (in 1000 gp books, so the buy count stays low): batch 200 + 200 ok, 200 + 201 refused; fleet
        //    buys at buysHour - 1: a 2-input batch's second buy refused. Nothing booked by refusals.
        W87Shop.resetForTest(); long t7 = 30 * W87Shop.HOUR_MS + 5; long left = W87Shop.CAP_HOUR - 400; int bk7 = 0;
        for (int b = 0; left > 0 && b < 1000; b++) { long g = Math.min(left, 1000); W87Shop.book("g" + b, g, t7); left -= g; bk7++; }
        long fleet7 = W87Shop.totalGp;
        boolean q1 = W87Shop.admit("n1", 100_000, 0, 0, 0, 200, t7) == W87Shop.OK && W87Shop.admit("n1", 100_000, 200, 200, 1, 200, t7) == W87Shop.OK
                && W87Shop.admit("n2", 100_000, 200, 200, 1, 201, t7) == W87Shop.CAP && W87Shop.totalGp == fleet7;
        W87Shop.resetForTest(); for (int b = 0; b < W87Shop.BUYS_HOUR - 1; b++) W87Shop.book("h" + b, 1, t7);
        boolean q2 = W87Shop.admit("n3", 100_000, 0, 0, 0, 1, t7) == W87Shop.OK && W87Shop.admit("n3", 100_000, 1, 1, 1, 1, t7) == W87Shop.CAP;
        check("7 F1 fleet edge: booked " + fleet7 + " (cap " + W87Shop.CAP_HOUR + " - 400), 200+200 ok / 200+201 refused " + q1 + "; fleet buys " + (W87Shop.BUYS_HOUR - 1) + " + 2-input batch refused " + q2,
                fleet7 == W87Shop.CAP_HOUR - 400 && q1 && q2);

        // 8. w87b F2: choose() with 0 Exchange stock of sand + soda ash. Flag on: plans molten glass, times clamped so the
        //    batch's shop gp fits 500/bot (20 + 20 gp a batch -> at most 12); flag off: unchanged (no plan, times bounded by stock).
        //    clamp() core: fleet room 100 at 40 gp a batch -> 2; booked-full fleet -> 0; covered by stock -> times unchanged.
        java.util.List<Artisans.Recipe> savedR = new java.util.ArrayList<>(Artisans.RECIPES);
        java.util.Map<Integer, Integer> savedS = MarketBrain.stock;
        Artisans.Plan plan8 = null; String err8 = "";
        try {
            Artisans.Recipe g = new Artisans.Recipe(); g.trade = "CRAFTING"; g.name = "Molten glass"; g.product = 1775; g.amount = 1; g.level = 1;
            g.inIds = new int[]{1781, 1783}; g.inAmts = new int[]{1, 1};
            Artisans.RECIPES.clear(); Artisans.RECIPES.add(g);
            long now8 = System.currentTimeMillis();
            MarketBrain.TRADE_CACHE.put(1775, true); MarketBrain.TRADE_CACHE.put(1781, true); MarketBrain.TRADE_CACHE.put(1783, true);
            MarketBrain.VALUE_CACHE.put(1775, new long[]{30, now8}); MarketBrain.VALUE_CACHE.put(1781, new long[]{20, now8}); MarketBrain.VALUE_CACHE.put(1783, new long[]{20, now8});
            java.util.Map<Integer, Integer> st = new java.util.HashMap<>(); st.put(1775, 0); st.put(1781, 0); st.put(1783, 0); st.put(995, 1); MarketBrain.stock = st;
            W87Shop.resetForTest();
            plan8 = Artisans.choose(Artisans.Trade.CRAFTING, 99);
        } catch (Throwable t) { err8 = String.valueOf(t); }
        finally { Artisans.RECIPES.clear(); Artisans.RECIPES.addAll(savedR); MarketBrain.stock = savedS; }
        boolean c8 = on ? plan8 != null && plan8.r.product == 1775 && plan8.times >= 1 && plan8.times * 40 <= W87Shop.BOT_CAP : plan8 == null;
        W87Shop.resetForTest(); long t8 = 40 * W87Shop.HOUR_MS + 5;
        int k1 = W87Shop.clamp(null, new long[]{20, 20}, new int[]{1, 1}, new int[]{0, 0}, 28, t8);
        int k2 = W87Shop.clamp(null, new long[]{20, 20}, new int[]{1, 1}, new int[]{30, 30}, 28, t8);
        int k3 = W87Shop.clamp(null, new long[]{20, 0}, new int[]{1, 1}, new int[]{5, 0}, 28, t8); // only input 0 is D4: 5 from stock, 23 x 20 = 460
        left = W87Shop.CAP_HOUR - 100; for (int b = 0; left > 0; b++) { long gg = Math.min(left, 1000); W87Shop.book("k" + b, gg, t8); left -= gg; }
        int k4 = W87Shop.clamp(null, new long[]{20, 20}, new int[]{1, 1}, new int[]{0, 0}, 28, t8);
        W87Shop.book("kk", 100, t8);
        int k5 = W87Shop.clamp(null, new long[]{20, 20}, new int[]{1, 1}, new int[]{0, 0}, 28, t8);
        boolean wired8 = ar.contains("if (D4 && W87Shop.d4(r.inIds[k], STAPLES.contains(r.inIds[k]))) { d4k[k] = true; d4Avail[k] = avail;")
                && ar.contains("if (D4 && times > 0) times = W87Shop.clamp(r.inIds, r.inAmts, d4Avail, d4k, times);")
                && ar.contains("boolean[] d4k = D4 ? new boolean[r.inIds.length] : null; int[] d4Avail = D4 ? new int[r.inIds.length] : null;");
        check("8 F2 choose, flag " + on + ", 0 Exchange sand/soda ash: plan " + (plan8 == null ? "none" : plan8.r.product + " x" + plan8.times) + " " + c8 + (err8.isEmpty() ? "" : " err " + err8)
                        + "; clamp 500/bot -> " + k1 + " (12), stock-covered -> " + k2 + " (28), one D4 input -> " + k3 + " (28: 23x20=460), fleet room 100 -> " + k4 + " (2), fleet full -> " + k5 + " (0); choose wiring " + wired8,
                c8 && err8.isEmpty() && k1 == 12 && k2 == 28 && k3 == 28 && k4 == 2 && k5 == 0 && wired8);

        System.out.println("[TestW87D4Shop] SUMMARY " + pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }
}
