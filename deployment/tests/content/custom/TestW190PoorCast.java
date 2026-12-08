package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * w190 (-Dbots.magic.poorCast), plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW190PoorCast <addons-src>/content/custom
 * Run it twice: bare and with -Dbots.magic.poorCast=true. The pure rules are checked in both states by passing the flag
 * explicitly; F checks the static follows the property and the runtime wrappers follow the static; W reads the hooks.
 */
public final class TestW190PoorCast {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW190PoorCast] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }

    static int heat(boolean on, boolean budget, int ore, int hourLeft, long coins, long unit, int max) {
        return W190PoorCast.heatQty(on, budget, ore, 0, 0, ore, ore * W10Skills.FIRES, false, hourLeft, coins, unit, max);
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean on = Boolean.getBoolean("bots.magic.poorCast");

        // F: the static and the runtime wrappers
        check("F ON follows -Dbots.magic.poorCast (" + on + ")", W190PoorCast.ON == on);
        int e0 = W190PoorCast.enchOne.get();
        int r = W8Polish.enchQty(40, 0, 1500, 883);
        check("F W8Polish.enchQty(40,0,1500,883) = " + r + " (" + (on ? 1 : 0) + " expected)", r == (on ? 1 : 0));
        check("F enchOne moved only with the flag", W190PoorCast.enchOne.get() - e0 == (on ? 1 : 0));
        int h0 = W190PoorCast.heatSmall.get();
        int hr = W10Skills.heatQty(180, 0, 0, 180, 720, false, 400, 1500, 200, 27);
        check("F W10Skills.heatQty(.., 1500 gp, 200/cast) = " + hr + " (" + (on ? 6 : 0) + " expected)", hr == (on ? 6 : 0));
        int hh = W190PoorCast.heat(true, 180, 0, 0, 180, 720, false, 400, 900, 200, 27);
        check("F heat(budget, 900 gp) = " + hh + " (" + (on ? 3 : 0) + " expected), heatSmall +" + (W190PoorCast.heatSmall.get() - h0), hh == (on ? 3 : 0) && W190PoorCast.heatSmall.get() - h0 == (on ? 1 : 0));
        check("F budgetMin() = " + W190PoorCast.budgetMin(), W190PoorCast.budgetMin() == (on ? 2 : W10Skills.HEAT_MIN));
        check("F line: " + W190PoorCast.line(), W190PoorCast.line().startsWith("[PoorCast] hour: enchOne=") && W190PoorCast.line().contains(" heatSmall="));

        // E: enchant, both flag states
        check("E off 1500 gp at 883 = 0", W190PoorCast.enchQty(false, 40, 0, 1500, 883) == 0);
        check("E on 1500 gp at 883 = 1", W190PoorCast.enchQty(true, 40, 0, 1500, 883) == 1);
        check("E on 1100 gp at 883 = 0 (800 over the floor)", W190PoorCast.enchQty(true, 40, 0, 1100, 883) == 0);
        check("E on 1183 gp at 883 = 1 (exactly one)", W190PoorCast.enchQty(true, 40, 0, 1183, 883) == 1);
        check("E on 10000 gp = old (2)", W190PoorCast.enchQty(true, 40, 0, 10_000, 883) == 2 && W8Polish.enchQtyOld(40, 0, 10_000, 883) == 2);
        check("E on stock at the floor = 0", W190PoorCast.enchQty(true, W8Polish.ENCH_STOCK_LEFT, 0, 1500, 883) == 0);
        check("E on hour full = 0", W190PoorCast.enchQty(true, 40, W8Polish.ENCH_HOUR, 1500, 883) == 0);
        boolean eSweep = true; int eN = 0;
        for (int stock = 0; stock <= 20; stock += 3) for (int used = 0; used <= W8Polish.ENCH_HOUR + 2; used += Math.max(1, W8Polish.ENCH_HOUR / 4)) for (long c = 0; c <= 12_000; c += 137) for (long u : new long[]{0, 1, 50, 300, 883, 2_000}) {
            int off = W190PoorCast.enchQty(false, stock, used, c, u), old = W8Polish.enchQtyOld(stock, used, c, u), o = W190PoorCast.enchQty(true, stock, used, c, u);
            eN++;
            if (off != old) eSweep = false;                                    // off is the old rule
            if (old > 0 && o != old) eSweep = false;                           // on changes only a 0
            if (old == 0 && o > 1) eSweep = false;                             // and only to 1
            if (o > 0 && (long) o * Math.max(1, u) > c - 300) eSweep = false;  // never under the 300 gp floor
            if (o > Math.max(0, Math.min(stock - W8Polish.ENCH_STOCK_LEFT, W8Polish.ENCH_HOUR - used))) eSweep = false; // stock and hour caps
        }
        check("E sweep " + eN + " cases: off = enchQtyOld; on only turns a 0 into 1; caps and the 300 gp floor hold", eSweep);

        // H: superheat, both flag states
        check("H off 1500 gp at 200 = 0", heat(false, false, 180, 400, 1500, 200, 27) == 0 && heat(false, true, 180, 400, 1500, 200, 27) == 0);
        check("H on 1500 gp at 200 = 6 (1,200 / 200)", heat(true, false, 180, 400, 1500, 200, 27) == 6);
        check("H on 900 gp: normal 0 (3 < 5), budget 3", heat(true, false, 180, 400, 900, 200, 27) == 0 && heat(true, true, 180, 400, 900, 200, 27) == 3);
        check("H on 600 gp: budget 0 (1 < 2)", heat(true, true, 180, 400, 600, 200, 27) == 0);
        check("H on budget max 3 = 3, normal 0", heat(true, true, 180, 400, 100_000, 200, 3) == 3 && heat(true, false, 180, 400, 100_000, 200, 3) == 0);
        check("H on budget hour left 2 = 2, 1 = 0", heat(true, true, 180, 2, 100_000, 200, 27) == 2 && heat(true, true, 180, 1, 100_000, 200, 27) == 0);
        check("H off rich = old (27)", heat(false, false, 180, 400, 100_000, 200, 27) == 27);
        boolean hSweep = true; int hN = 0;
        for (int ore = 0; ore <= 40; ore += 3) for (int hour = 0; hour <= 30; hour += 4) for (long c = 0; c <= 8_000; c += 173) for (long u : new long[]{0, 1, 90, 200, 450, 1_500}) for (int max : new int[]{2, 3, 5, 27}) {
            hN++;
            int old = W10Skills.heatQtyOld(ore, 0, 0, ore, ore * W10Skills.FIRES, false, hour, c, u, max);
            int offN = heat(false, false, ore, hour, c, u, max), offB = heat(false, true, ore, hour, c, u, max);
            int onN = heat(true, false, ore, hour, c, u, max), onB = heat(true, true, ore, hour, c, u, max);
            if (offN != old || offB != old) hSweep = false;                    // off is the old rule, budget or not
            if (onN < old || onB < onN) hSweep = false;                        // on never casts less; budget never less than normal
            if (onN > 0 && onN < W10Skills.HEAT_MIN || onB > 0 && onB < 2) hSweep = false;
            for (int n : new int[]{onN, onB}) if (n > Math.min(Math.min(ore, hour), max) || u > 0 && (long) n * u > Math.max(0, c - 300)) hSweep = false;
        }
        check("H sweep " + hN + " cases: off = heatQtyOld (both kinds); on >= off; mins 5 / 2; ore, hour, max and the 300 gp floor hold", hSweep);
        check("H budgetMin(false) = HEAT_MIN, budgetMin(true) = 2", W190PoorCast.budgetMin(false) == W10Skills.HEAT_MIN && W190PoorCast.budgetMin(true) == 2);

        // W: the hooks, read from the source
        String hk = read(dir, "W10Hooks.java"), mb = read(dir, "MarketBrain.java"), w8 = read(dir, "W8Polish.java"), w10 = read(dir, "W10Skills.java");
        check("W W10Hooks budget gate uses budgetMin()", hk.contains("if (bc >= W190PoorCast.budgetMin()) {") && !hk.contains("if (bc >= W10Skills.HEAT_MIN) {"));
        check("W W10Hooks cast count via W190PoorCast.heat(budgetLoss > 0, ...)", hk.contains("int n = W190PoorCast.heat(budgetLoss > 0, oreStock[row]"));
        check("W MarketBrain hour line behind W190PoorCast.ON", mb.contains("if (W190PoorCast.ON) TIMER.schedule(") && mb.contains("W190PoorCast.line()"));
        check("W W8Polish.enchQty -> W190PoorCast.ench; enchQtyOld kept", w8.contains("return W190PoorCast.ench(stock, hourUsed, coins, unitCost);") && w8.contains("static int enchQtyOld("));
        check("W W10Skills.heatQty -> W190PoorCast.heatQty(ON, false, ..); heatQtyOld kept", w10.contains("return W190PoorCast.heatQty(W190PoorCast.ON, false,") && w10.contains("static int heatQtyOld("));

        System.out.println("[TestW190PoorCast] " + (fail == 0 ? "ALL PASS" : "FAILURES") + " " + pass + "/" + (pass + fail) + " (poorCast=" + on + ")");
        if (fail > 0) System.exit(1);
    }
}
