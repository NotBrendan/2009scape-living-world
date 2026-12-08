package content.custom;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w112 (-Dbots.craft.w62low.buy, default off, needs -Dbots.craft.w62low + -Dbots.craft.amulets; the test notes). Plain java:
 *   java -cp "<build>;server.jar" content.custom.TestW112CraftBuy <addons-src>/content/custom
 * Run bare (off) and with amulets + w62low + w62low.buy (on). Off pins the w95 low suffix byte for byte; the pure rules (shelf
 * room, floor, fleet bar cap) are called; the W95CraftLow wiring is read from the source (every hook behind W112CraftBuy.ON or buy > 0).
 */
public final class TestW112CraftBuy {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW112CraftBuy] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean amulets = Boolean.getBoolean("bots.craft.amulets"), low = Boolean.getBoolean("bots.craft.w62low"), asked = Boolean.getBoolean("bots.craft.w62low.buy");
        boolean on = amulets && low && asked;
        PrintStream out0 = System.out; ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true, "UTF-8"));
        boolean wOn;
        try { wOn = W112CraftBuy.ON; } finally { System.setOut(out0); }
        String init = buf.toString("UTF-8");
        System.out.println("[TestW112CraftBuy] flags: amulets=" + amulets + " w62low=" + low + " w62low.buy=" + asked);

        // ---------------------------------------------------------------- flag, init, hourly line
        check("F1 ON = amulets && w62low && w62low.buy (default off)", wOn == on);
        check("F2 class init: silent unless buy is asked without the w95 lever (one why line)", asked && !(amulets && low) ? count(init, "[W112] w62low.buy asked") == 1 : !init.contains("[W112]"));
        String pinned = " low=runs:" + W95CraftLow.runs + ",made:" + W95CraftLow.made + ",supplied:" + W95CraftLow.supplied + ",spent:" + W95CraftLow.spent
                + ",valueIn:" + W95CraftLow.valueIn + ",valueOut:" + W95CraftLow.valueOut + ",gaveUp:" + W95CraftLow.gaveUps
                + ",skip:far:" + W95CraftLow.skipFar + ",none:" + W95CraftLow.skipNone + ",poor:" + W95CraftLow.skipPoor + ",cap:" + W95CraftLow.skipCap + ",kit:" + W95CraftLow.skipKit;
        String tl = W95CraftLow.tail();
        check("F3 off: the w95 low suffix is byte-identical; on: lowBought/lowBuySkip appended last", on ? tl.equals(pinned + W112CraftBuy.tail() + (W194CraftFar.ON ? W194CraftFar.tail() : "")) && (W194CraftFar.ON || tl.endsWith(" lowBought=0 lowBuySkip=floor:0,cap:0,poor:0")) : tl.equals(pinned + (W194CraftFar.ON ? W194CraftFar.tail() : ""))); // 12-06 train-102: w194 (-Dbots.craft.w62low.far) appends far=/by= after the w112 tail
        String hl = W62Amulets.hourLine();
        check("F4 W62 hour line: lowBought only when ON, flags= stays last", hl.contains(" lowBought=") == on && hl.endsWith(amulets ? "flags=A" : "flags=-"));
        check("F5 off: no buy counters", on || W112CraftBuy.bought == 0 && W112CraftBuy.skipFloor == 0 && W112CraftBuy.skipCap == 0 && W112CraftBuy.skipPoor == 0);
        check("F6 defaults: floor 100, 30 bars an hour (knobs bots.craft.w62low.buyFloor / buyPerHour)",
                (Integer.getInteger("bots.craft.w62low.buyFloor") != null || W112CraftBuy.FLOOR == 100) && (Integer.getInteger("bots.craft.w62low.buyPerHour") != null || W112CraftBuy.PER_HOUR == 30));

        // ---------------------------------------------------------------- pure rules
        check("P1 room: 50% of the shelf, never under the floor, never past the hour cap",
                W112CraftBuy.room(205, 100, 50, 30) == 30 && W112CraftBuy.room(205, 100, 50, 200) == 102 && W112CraftBuy.room(150, 100, 50, 200) == 50
                && W112CraftBuy.room(120, 100, 50, 30) == 20 && W112CraftBuy.room(9, 0, 50, 30) == 4);
        check("P2 room: nothing at or under the floor, empty shelf, or spent hour", W112CraftBuy.room(100, 100, 50, 30) == 0 && W112CraftBuy.room(60, 100, 50, 30) == 0
                && W112CraftBuy.room(0, 0, 50, 30) == 0 && W112CraftBuy.room(500, 100, 50, 0) == 0 && W112CraftBuy.room(-5, 0, 50, 30) == 0);
        boolean s1 = true;
        for (int st = 0; st <= 400; st += 7) for (int left = 0; left <= 40; left += 5) { int k = W112CraftBuy.room(st, 100, 50, left); s1 &= k >= 0 && k <= left && st - k >= Math.min(st, 100) && k <= st / 2; }
        check("P3 room sweep: 0 <= room <= hour left, <= half the shelf, shelf after the buy >= floor", s1);

        // ---------------------------------------------------------------- fleet hour cap + skip counters (state reset after)
        int c1 = W112CraftBuy.hourLeft(10_000_000L, 30); W112CraftBuy.use(25); int c2 = W112CraftBuy.hourLeft(10_000_001L, 30); W112CraftBuy.use(5);
        int c3 = W112CraftBuy.hourLeft(10_000_002L, 30), c4 = W112CraftBuy.hourLeft(13_600_000L, 30); int b = W112CraftBuy.bought;
        W112CraftBuy.use(0); W112CraftBuy.use(-3); boolean c5 = W112CraftBuy.bought == b;
        W112CraftBuy.hourStart = 0; W112CraftBuy.hourBought = 0; W112CraftBuy.bought = 0;
        check("C1 hour cap: 30, 25 used -> 5, 30 used -> 0, next hour 30 again; use(<=0) is a no-op", c1 == 30 && c2 == 5 && c3 == 0 && c4 == 30 && b == 30 && c5);
        int r1 = W112CraftBuy.room(W112CraftBuy.FLOOR, 20_000_000L, 0); int f1 = W112CraftBuy.skipFloor;
        int r2 = W112CraftBuy.room(W112CraftBuy.FLOOR, 20_000_001L, W62Amulets.MIN_N); int f2 = W112CraftBuy.skipFloor;
        W112CraftBuy.use(W112CraftBuy.PER_HOUR); int r3 = W112CraftBuy.room(W112CraftBuy.FLOOR + 400, 20_000_002L, 0); int k3 = W112CraftBuy.skipCap;
        W112CraftBuy.hourStart = 0; W112CraftBuy.hourBought = 0; W112CraftBuy.bought = 0; W112CraftBuy.skipFloor = 0; W112CraftBuy.skipCap = 0;
        check("C2 skips: floor counted only when own bars cannot make a run; spent hour counts cap", r1 == 0 && f1 == 1 && r2 == 0 && f2 == 1 && r3 == 0 && (W112CraftBuy.PER_HOUR == 0 || k3 == 1));
        W112CraftBuy.hourLeft(30_000_000L, W112CraftBuy.PER_HOUR); W112CraftBuy.use(20); int r4 = W112CraftBuy.room(W112CraftBuy.FLOOR + 25, 30_000_001L, 0);
        W112CraftBuy.hourStart = 0; W112CraftBuy.hourBought = 0; W112CraftBuy.bought = 0; W112CraftBuy.skipFloor = 0; W112CraftBuy.skipCap = 0;
        check("C3 snapshot lag: this hour's 20 bought bars come off the stock read first (floor+25 -> room 5, not 10): " + r4, W112CraftBuy.PER_HOUR < 30 || r4 == 5);

        // ---------------------------------------------------------------- wiring + money (source)
        String c = read(dir, "W95CraftLow.java"), w = read(dir, "W112CraftBuy.java"), wc = w.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\r\\n]*", ""); // wc = code only (the javadoc names the Ledger path)
        check("W1 W95CraftLow: 6 W112CraftBuy refs, buy is 0 unless W112CraftBuy.ON", count(c, "W112CraftBuy.") == 6 && count(c, "W112CraftBuy.ON") == 2
                && c.contains("buy = W112CraftBuy.ON ? W112CraftBuy.room(MarketBrain.stockOf(GOLD_BAR), now, ownBar) : 0, bars = ownBar + buy;")
                && c.contains("if (buy > 0) W112CraftBuy.skipPoor++;") && c.contains("if (buy > 0) W112CraftBuy.use(r.bought - bought0);")
                && c.contains("(W112CraftBuy.ON ? W112CraftBuy.tail() : \"\")"));
        check("W2 the bar take: bot stock only when buy > 0, never a shop; fit maths unchanged",
                c.contains("W37Craft.take(p, GOLD_BAR, n - W62Amulets.inPack(p, GOLD_BAR), buy > 0, false, r)")
                && c.contains("n = fit(n, W62Amulets.MIN_N, purse, ownBar, W62Amulets.buyP(GOLD_BAR), mould, W62Amulets.shopP(mouldId));"));
        check("M1 money: no pay, consume, supply or take in W112CraftBuy; W95CraftLow still has none of its own", count(wc, "Ledger.") == 0 && count(wc, "Wallet") == 0
                && count(wc, "take(") == 0 && wc.contains("static int room(int stock, int floor") && count(c, "Ledger.consume(") == 0 && count(c, "Ledger.Wallet.pay(") == 0 && count(c, "Ledger.supply(") == 0 && count(c, "W37Craft.take(") == 2);
        check("M2 no engine import, no RNG, CRLF", !w.contains("import core.") && !w.contains("Random") && !w.contains("nextInt(")
                && w.contains("\r\n") && !w.replace("\r\n", "").contains("\n") && !c.replace("\r\n", "").contains("\n"));

        System.out.println("[TestW112CraftBuy] RESULT " + (fail == 0 ? "PASS" : "FAIL") + " pass=" + pass + " fail=" + fail + " flags=" + (on ? "on" : "off"));
        if (fail > 0) System.exit(1);
    }
}
