package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w91 (-Dbots.magic.superheat.budget, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW91HeatBudget <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.magic.superheat.budget=true (default caps 3000 fleet / 1500 bot gp an hour).
 * The pure rules (W91HeatBudget, W10Skills.heatRow/heatRowShort) are called; the W10Hooks wiring is read from the source:
 * the budget only runs where heatRow found nothing and heatRowShort said ceil, the old no-pick line is untouched, the
 * superheat path keeps its old coin calls (no new pay site), and W91HeatBudget moves no coins.
 */
public final class TestW91HeatBudget {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW91HeatBudget] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static String body(String src, String from, String to) { int a = src.indexOf(from); int b = a < 0 ? -1 : src.indexOf(to, a); return a < 0 || b < 0 ? "" : src.substring(a, b); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String h = read(dir, "W10Hooks.java"), k = read(dir, "W10Skills.java"), w = read(dir, "W91HeatBudget.java");
        boolean on = Boolean.getBoolean("bots.magic.superheat.budget");
        System.out.println("[TestW91HeatBudget] flag: budget=" + on);

        // ---------------------------------------------------------------- flag and hourly line
        check("F1 ON follows its property (default off)", W91HeatBudget.ON == on);
        String line = W10Skills.line(1_000L);
        check("F2 hourly line: heatBudget(...) only when ON and superheat on (off = the old line)", line.contains(" heatBudget(") == (on && W10Skills.SUPERHEAT) && (on || !line.contains("heatBudget")));
        check("F3 the tail is appended behind the flag only", count(k, "(W91HeatBudget.ON ? W91HeatBudget.tail(now) : \"\")") == 1 && count(k, "W91HeatBudget.") == 2);
        String t = W91HeatBudget.tail(0L);
        check("F4 tail names the counters", t.contains("heatBudgetCasts=") && t.contains("heatBudgetLossGp=") && t.contains("heatBudgetCapHit=") && t.contains("hourGp="));

        // ---------------------------------------------------------------- pure rules
        int[][] R = W10Skills.HEAT_ROWS;
        int[] ore = {100, 100, 100, 100, 100, 100, 100}; boolean[] glut = new boolean[7];
        long[] cost = {1000, 1000, 1000, 1000, 1000, 1000, 1000}; int[] price = {100, 100, 100, 100, 100, 100, 100};
        check("P1 Smithing 30 iron/steel: heatRow none, heatRowShort ceil (10)", W10Skills.heatRow(50, 30, ore, 100, glut, cost, price) < 0 && W10Skills.heatRowShort(50, 30, ore, 100, glut, cost, price) == 10);
        check("P2 ceil-only block -> budget row = steel (2) when ON, -1 off", W91HeatBudget.row(10, 30, R) == (on ? 2 : -1));
        check("P3 Smithing 29 -> silver (1), 19 -> iron (0) when ON", W91HeatBudget.row(10, 29, R) == (on ? 1 : -1) && W91HeatBudget.row(10, 19, R) == (on ? 0 : -1));
        boolean[] g2 = glut.clone(); g2[2] = true;
        int whyGlut = W10Skills.heatRowShort(50, 30, ore, 100, g2, cost, price);
        int[] o2 = ore.clone(); o2[2] = 10;
        int whyOre = W10Skills.heatRowShort(50, 30, o2, 100, glut, cost, price);
        int whyCoal = W10Skills.heatRowShort(50, 30, ore, 5, glut, cost, price);
        int whyLvl = W10Skills.heatRowShort(40, 30, ore, 100, glut, cost, price);
        check("P4 any other block still blocks: glut, ore, coal, Magic under 43, Smithing under 15", whyGlut == 9 && W91HeatBudget.row(whyGlut, 30, R) < 0
                && whyOre == 0 && W91HeatBudget.row(whyOre, 30, R) < 0 && whyCoal == 1 && W91HeatBudget.row(whyCoal, 30, R) < 0
                && whyLvl == -1 && W91HeatBudget.row(whyLvl, 30, R) < 0 && W91HeatBudget.row(10, 14, R) < 0
                && W91HeatBudget.row(5, 30, R) < 0 && W91HeatBudget.row(8, 30, R) < 0);
        check("P5 lossPer = cost - price, at least 1", W91HeatBudget.lossPer(250, 100) == 150 && W91HeatBudget.lossPer(90, 100) == 1 && W91HeatBudget.lossPer(100, 0) == 99);
        long T = 10_000_000L;
        if (!on) {
            W91HeatBudget.cast("a", T, 15, 100);
            check("C0 off: casts 0, cast() books nothing", W91HeatBudget.casts("a", T, 100) == 0 && W91HeatBudget.heatBudgetCasts == 0 && W91HeatBudget.heatBudgetLossGp == 0 && W91HeatBudget.fleetUsed(T) == 0);
        } else {
            int fc = W91HeatBudget.FLEET_GP_HOUR, bc = W91HeatBudget.BOT_GP_HOUR;
            check("C1 caps default 3000 fleet / 1500 bot", fc == 3000 && bc == 1500);
            check("C2 fresh bot: min(fleet, bot) / loss = 15 casts", W91HeatBudget.casts("a", T, 100) == 15);
            W91HeatBudget.cast("a", T, 15, 100);
            check("C3 bot cap spent -> 0 casts for that bot (blocked, under HEAT_MIN)", W91HeatBudget.casts("a", T + 1, 100) == 0 && W91HeatBudget.casts("a", T + 1, 100) < W10Skills.HEAT_MIN);
            check("C4 another bot still has the fleet rest", W91HeatBudget.casts("b", T + 1, 100) == 15);
            W91HeatBudget.cast("b", T + 2, 15, 100);
            check("C5 fleet cap reached -> 0 for a third bot", W91HeatBudget.casts("c", T + 3, 100) == 0 && W91HeatBudget.fleetUsed(T + 3) == 3000);
            check("C6 booked loss never over the fleet cap in the hour", W91HeatBudget.fleetUsed(T + 3) <= fc);
            check("C7 an hour later the caps open again", W91HeatBudget.casts("a", T + 3_600_000L, 100) == 15 && W91HeatBudget.casts("c", T + 3_600_000L, 100) == 15);
            check("C8 counters: runs 2, casts 30, loss 3000", W91HeatBudget.heatBudgetRuns == 2 && W91HeatBudget.heatBudgetCasts == 30 && W91HeatBudget.heatBudgetLossGp == 3000);
            check("C9 tail shows them", W91HeatBudget.tail(T + 3).contains("heatBudgetCasts=30 heatBudgetLossGp=3000") && W91HeatBudget.tail(T + 3).contains("hourGp=3000/3000"));
        }

        // ---------------------------------------------------------------- wiring (source)
        String sh = body(h, "static void superheat(", "// ------------------------------------------------------------------ bots.attack.spec");
        int pick = sh.indexOf("int row = W10Skills.heatRow("), hook = sh.indexOf("if (row < 0 && W91HeatBudget.ON) {"),
                old = sh.indexOf("if (row < 0) { W10Skills.heatNoPick++; W10Skills.heatWhy(W10Skills.heatRowShort(m, s, oreStock, coal, glut, cost, barPrice)); return; }");
        check("W1 hook after heatRow, behind the flag, before the unchanged no-pick line", pick > 0 && hook > pick && old > hook && count(sh, "W91HeatBudget.ON") == 1);
        check("W2 the budget only caps the casts (heatMax) and needs HEAT_MIN casts left", (sh.contains("if (bc >= W10Skills.HEAT_MIN) { row = br; budgetLoss = lp; heatMax = Math.min(heatMax, bc); } else W91HeatBudget.heatBudgetCapHit++;")
                || sh.contains("if (bc >= W190PoorCast.budgetMin()) { row = br; budgetLoss = lp; heatMax = Math.min(heatMax, bc); } else W91HeatBudget.heatBudgetCapHit++;")) // 12-06 w190 (-Dbots.magic.poorCast): budgetMin() == HEAT_MIN with the flag off
                && sh.contains("int heatMax = W10Skills.HEAT_MAX; long budgetLoss = 0;") && count(sh, ", heatMax)") == 2 && count(sh, "W10Skills.HEAT_MAX)") == 0);
        int use = sh.indexOf("W10Skills.HEAT_HOUR.use(now, k);"), book = sh.indexOf("if (budgetLoss > 0) W91HeatBudget.cast(p.getUsername(), now, k, budgetLoss);");
        check("W3 the loss is booked once, after the casts are made", use > 0 && book > use && count(sh, "W91HeatBudget.cast(") == 1);
        check("W4 cast log line: budget text only when budgetLoss > 0", sh.contains("(budgetLoss > 0 ? \", budget loss \" + k * budgetLoss + \" gp\" : \"\")"));
        check("M1 no new pay site: superheat keeps 2 Wallet.coins reads, 1 Ledger.supply, 4 buy() calls, no other Ledger call",
                count(sh, "Ledger.") == 3 && count(sh, "Ledger.Wallet.coins(p)") == 2 && count(sh, "Ledger.supply(") == 1 && count(sh, "buy(b, ") == 4);
        check("M2 W91HeatBudget moves no coins and draws no RNG", !w.contains("Ledger") && !w.contains("Wallet") && !w.contains("addCoins") && !w.contains("Random") && !w.contains("import core.") && !w.contains("getBank"));
        System.out.println("[TestW91HeatBudget] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
