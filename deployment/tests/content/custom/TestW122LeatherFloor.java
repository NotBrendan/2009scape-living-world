package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w122 (-Dbots.craft.leather.stockFloor / .shelfCap, default 0 = off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW122LeatherFloor <addons-src>/content/custom
 * Run bare and with -Dbots.craft.leather.stockFloor=100 -Dbots.craft.leather.shelfCap=300.
 */
public final class TestW122LeatherFloor {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW122LeatherFloor] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static String body(String src, String from, String to) { int a = src.indexOf(from); int b = a < 0 ? -1 : src.indexOf(to, a); return a < 0 || b < 0 ? "" : src.substring(a, b); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String w = read(dir, "W37Craft.java");
        int floor = Integer.getInteger("bots.craft.leather.stockFloor", 0), cap = Integer.getInteger("bots.craft.leather.shelfCap", 0);
        System.out.println("[TestW122LeatherFloor] flags: stockFloor=" + floor + " shelfCap=" + cap);

        check("F1 knobs follow their properties (default 0)", W122LeatherFloor.STOCK_FLOOR == Math.max(0, floor) && W122LeatherFloor.SHELF_CAP == Math.max(0, cap));

        // pure: stock floor
        check("S1 floor 0 never skips (today)", !W122LeatherFloor.belowFloor(0, 0) && !W122LeatherFloor.belowFloor(-5, 0));
        check("S2 floor 100: 99 skips, 100 and 500 plan", W122LeatherFloor.belowFloor(99, 100) && !W122LeatherFloor.belowFloor(100, 100) && !W122LeatherFloor.belowFloor(500, 100));
        // pure: shelf cap
        check("C1 cap 0 is off", !W122LeatherFloor.shelfFull(10_000, 0));
        check("C2 cap 300: 300 full, 299 open", W122LeatherFloor.shelfFull(300, 300) && !W122LeatherFloor.shelfFull(299, 300));
        java.util.function.IntUnaryOperator glovesFull = id -> id == 1059 ? 400 : 0, bodyFull = id -> id == 1129 ? 300 : 10, allFull = id -> 999;
        check("C3 cap 0: same row as the 3-arg pick (today)", W93Leather.pick(14, 9, 3, allFull, 0) == W93Leather.pick(14, 9, 3) && W93Leather.pick(1, 5, 3, null, 300) == 0);
        check("C4 level 1, gloves shelf full -> skip", W93Leather.pick(1, 5, 3, glovesFull, 300) == -1);
        check("C5 level 14, body shelf full -> vambraces (1063)", W93Leather.ROWS[W93Leather.pick(14, 9, 3, bodyFull, 300)][0] == 1063);
        check("C6 every shelf full -> skip; under min still skips", W93Leather.pick(19, 9, 3, allFull, 300) == -1 && W93Leather.pick(19, 2, 3, id -> 0, 300) == -1);

        // wiring (source)
        String pl = body(w, "static Run planLeather(", "/** w93: these items from the pack back to the bank");
        int lcap = pl.indexOf("W93Leather.capOk("), fl = pl.indexOf("W122LeatherFloor.belowFloor(MarketBrain.stockOf(lea), W122LeatherFloor.STOCK_FLOOR)"), take = pl.indexOf("take(");
        check("W1 floor check after the leather cap, before any take, counts leatherSkipNone", lcap > 0 && fl > lcap && take > fl
                && pl.contains("W122LeatherFloor.STOCK_FLOOR)) { W93Leather.leatherSkipNone++; W122LeatherFloor.floorSkips++; return null; }"));
        boolean any = floor > 0 || cap > 0 || Boolean.getBoolean("bots.craft.leather.stockLog");
        String lt = read(dir, "W93Leather.java");
        check("T1 w122 tail: empty with both knobs 0 and no stockLog (W93 tail unchanged), else w122= first",
                lt.contains("\" leatherSpent=\" + leatherSpent + W122LeatherFloor.tail();") && (any ? W122LeatherFloor.tail().startsWith(" w122=floor:") : W122LeatherFloor.tail().isEmpty()));
        check("W2 planLeather picks with the shelf cap (one site)", pl.contains("W93Leather.pick(level, own + buy, MIN_N, MarketBrain::stockOf, W122LeatherFloor.SHELF_CAP)")
                && count(w, "W93Leather.pick(") == 1);

        System.out.println("[TestW122LeatherFloor] " + (fail == 0 ? "ALL PASS" : "FAILED") + " pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
