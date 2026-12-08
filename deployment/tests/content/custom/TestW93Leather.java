package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w93 (-Dbots.craft.leather, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW93Leather <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.craft.leather=true. The pure rules (W93Leather) are called; the W37Craft wiring is read
 * from the source (the run path needs a world): the hook sits behind the flag inside planGems' level gate only (a gem row
 * always wins), the leather path has its own hourly cap and no new pay site (only take(): bank, bot stock, quarter purse, shop kit).
 */
public final class TestW93Leather {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW93Leather] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static String body(String src, String from, String to) { int a = src.indexOf(from); int b = a < 0 ? -1 : src.indexOf(to, a); return a < 0 || b < 0 ? "" : src.substring(a, b); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String wraw = read(dir, "W37Craft.java"), craw = read(dir, "W93Leather.java");
        String w = wraw.replace("\r\n", "\n"), c = craw.replace("\r\n", "\n");
        boolean on = Boolean.getBoolean("bots.craft.leather");
        System.out.println("[TestW93Leather] flag: leather=" + on);

        // ---------------------------------------------------------------- flag and hourly line
        check("F1 ON follows its property (default off)", W93Leather.ON == on);
        String line = W37Craft.line();
        String tailOff = " spent=" + W37Craft.spent + (W90Clean.ON ? W90Clean.tail() : "");
        check("F2 hourly line: leather counters only when ON; off = the t99 line (no leather word, same end)", line.contains(" leatherRuns=") == on && line.contains(" leatherSkip=none:") == on
                && line.contains("leather") == on && line.endsWith(tailOff)
                && line.contains(" gemGaveUp=" + W37Craft.gemGaveUp + (on ? W93Leather.tail() : "") + " potRuns="));
        check("F3 the line appends the tail behind the flag only", count(w, "(W93Leather.ON ? W93Leather.tail() : \"\")") == 1 && count(w, "W93Leather.tail()") == 1);
        check("F4 W37Craft.ANY is not widened (leather rides on bots.craft.gems)", !w.contains("W93Leather.ON ||") && !w.contains("|| W93Leather.ON"));

        // ---------------------------------------------------------------- wiring (source)
        String pg = body(w, "static Run planGems(", "static Run planLeather(");
        String hookS = "if (level < GEM_ROWS[0][2]) { gemSkipLevel++; return W93Leather.ON ? planLeather(p, level, now) : null; }";
        int gate = pg.indexOf(hookS), gcap = pg.indexOf("if (!capOk(0, now, RUNS_HOUR))"), gems = pg.indexOf("if (!GEMS) return null;");
        check("W1 hook only inside planGems' level gate (below the gem floor), after the GEMS check, before the gem cap", gems > 0 && gate > gems && gcap > gate && count(w, "planLeather(") == 2 && count(w, "W93Leather.ON ? planLeather(") == 1);
        String pl = body(w, "static Run planLeather(", "/** w93: these items from the pack back to the bank");
        int lcap = pl.indexOf("W93Leather.capOk(now, W93Leather.RUNS_HOUR)"), firstTake = pl.indexOf("take(");
        check("W2 planLeather: its OWN hourly cap before any take; the gem cap untouched", pl.length() > 200 && lcap > 0 && lcap < firstTake && !pl.contains("capOk(0") && !pl.contains("capUse(0") && pl.contains("W93Leather.capUse(); W93Leather.leatherRuns++;"));
        check("W3 no new pay site: purchases only through take() (bank, bot stock by the quarter-purse rule, shop kit like the chisel)",
                !pl.contains("Wallet.pay") && !pl.contains("Ledger.consume") && pl.contains("afford(purse, Math.max(1, MarketBrain.chargePrice(lea)), MIN_PURSE)") && pl.contains("buyable(MarketBrain.stockOf(lea), STOCK_PCT)")
                && pl.contains("take(p, lea, need, true, false, r)") && pl.contains("take(p, W93Leather.NEEDLE, 1, true, true, null)") && pl.contains("take(p, W93Leather.THREAD, tNeed, true, true, null)") && pl.contains("r.reserved = false;"));
        check("W4 the kit (needle, thread) before any leather is paid for; a failed kit is banked back", pl.indexOf("W93Leather.NEEDLE, 1") < pl.indexOf("take(p, lea,") && pl.contains("W93Leather.leatherSkipKit++; bankBack(p, W93Leather.NEEDLE, W93Leather.THREAD); return null;"));
        String tk = body(w, "static void tick(", "/** One grimy herb a think");
        check("W5 tick: kind 3 after the time and combat gates, before the clean/gem/potion steps", tk.indexOf("end(b, true, \"time\")") < tk.indexOf("if (r.kind == W93Leather.KIND) { leatherStep(b, r, p); return; }")
                && tk.indexOf("end(b, true, \"attacked\")") < tk.indexOf("leatherStep(") && tk.indexOf("leatherStep(") < tk.indexOf("if (r.step == S_CLEAN)"));
        String en = body(w, "static void end(", "int product");
        check("W6 end: leather branch after the run is cleared and the pulse stopped, before the gem/potion product", en.indexOf("b.w37 = null;") > 0 && en.indexOf("r.pulse.stop()") < en.indexOf("if (r.kind == W93Leather.KIND) { endLeather(r, p, gaveUp, why);") && count(w, "b.w37 = null;") == 1);
        String el = body(w, "static void endLeather(", "/** A chisel in the pack");
        check("W7 endLeather: sale like cut gems (supply unless surplus), leather/needle/thread banked, no pay call", el.contains("if (!MarketBrain.isSurplus(item)) { try { Ledger.supply(p, item, made); sold = made; }")
                && el.contains("bankBack(p, W93Leather.LEATHER, W93Leather.NEEDLE, W93Leather.THREAD);") && !el.contains("pay(") && !el.contains("consume"));
        String ls = body(w, "static void leatherStep(", "/** w93: a leather run ends");
        check("W8 leatherStep uses the engine's SoftCraftPulse (needle-on-leather pulse) with the row's SoftLeather", ls.contains("new SoftCraftPulse(p, new Item(W93Leather.LEATHER), LeatherCrafting.SoftLeather.valueOf(W93Leather.NAMES[r.row]), left)")
                && ls.contains("if (++r.stall > 15) { end(b, true, \"stalled\"); return; }"));
        check("W9 W93Leather is pure: no engine class, no coin, no RNG", !c.contains("import ") && !c.contains("Ledger.") && !c.contains("Wallet") && !c.contains("Random") && !c.contains("nextInt"));
        check("W10 CRLF kept on both files", wraw.contains("\r\n") && !wraw.replace("\r\n", "").contains("\n") && craw.contains("\r\n") && !craw.replace("\r\n", "").contains("\n"));
        check("W11 bot chat activity for kind 3; the w62 line kept", w.contains("kind == W62Amulets.KIND ? \"making amulets\" : kind == W93Leather.KIND ? \"sewing leather\" : \"mixing potions\""));

        // ---------------------------------------------------------------- pure rules
        int floor = W37Craft.GEM_ROWS[0][2];
        check("P1 level 1, leather 5 -> gloves (1059)", W93Leather.pick(1, 5, 3) == 0 && W93Leather.ROWS[0][0] == 1059);
        check("P2 level 14 -> body (1129); 13 -> vambraces (1063)", W93Leather.ROWS[W93Leather.pick(14, 9, 3)][0] == 1129 && W93Leather.ROWS[W93Leather.pick(13, 9, 3)][0] == 1063);
        check("P3 no leather -> skip (0 and under MIN_N)", W93Leather.pick(10, 0, 3) == -1 && W93Leather.pick(10, 2, 3) == -1);
        check("P4 level 7 boots, 9 cowl, 18/19 chaps; level 0 none", W93Leather.ROWS[W93Leather.pick(7, 3, 3)][0] == 1061 && W93Leather.ROWS[W93Leather.pick(9, 3, 3)][0] == 1167
                && W93Leather.ROWS[W93Leather.pick(19, 3, 3)][0] == 1095 && W93Leather.pick(0, 9, 3) == -1);
        check("P5 gem row wins: the ladder applies only below the gem floor 20, and at 20 pickGem has a row", W93Leather.below(19, floor) && !W93Leather.below(20, floor) && floor == 20
                && W37Craft.pickGem(20, new int[]{3, 0, 0, 0}, new int[]{0, 0, 0, 0}, 3) == 0);
        check("P6 thread reels: one per 5 items plus a spare", W93Leather.threadFor(13) == 4 && W93Leather.threadFor(1) == 2 && W93Leather.threadFor(5) == 2 && W93Leather.threadFor(0) == 0);
        boolean asc = true; for (int i = 1; i < W93Leather.ROWS.length; i++) asc &= W93Leather.ROWS[i][1] > W93Leather.ROWS[i - 1][1];
        check("P7 table: 6 rows, levels rising, all below the gem floor; names line up", W93Leather.ROWS.length == 6 && W93Leather.NAMES.length == 6 && asc && W93Leather.ROWS[5][1] < floor
                && W93Leather.LEATHER == 1741 && W93Leather.NEEDLE == 1733 && W93Leather.THREAD == 1734 && W93Leather.KIND != 0 && W93Leather.KIND != 1 && W93Leather.KIND != W62Amulets.KIND);
        check("P8 needle and thread are Artisans staples", Artisans.STAPLES.contains(1733) && Artisans.STAPLES.contains(1734));

        // ---------------------------------------------------------------- own hourly cap
        check("C1 knob bots.craft.leather.runsPerHour, default 12", W93Leather.RUNS_HOUR == Math.max(1, Integer.getInteger("bots.craft.leather.runsPerHour", 12)));
        W93Leather.hourStart = 0; W93Leather.hourRuns = 0;
        int gem0 = W37Craft.HOUR_RUNS[0];
        long t0 = 10 * 3_600_000L;
        boolean c1 = W93Leather.capOk(t0, 2); W93Leather.capUse(); boolean c2 = W93Leather.capOk(t0 + 1, 2); W93Leather.capUse(); boolean c3 = W93Leather.capOk(t0 + 2, 2);
        boolean c4 = W93Leather.capOk(t0 + 3_600_000L, 2);
        check("C2 own window: 2 runs then shut, open again an hour later", c1 && c2 && !c3 && c4);
        check("C3 leather runs leave the gem window alone", W37Craft.HOUR_RUNS[0] == gem0);
        check("C4 hourly tail reports leatherSkip none, kit and cap", W93Leather.tail().contains(" leatherSkip=none:") && W93Leather.tail().contains(",kit:") && W93Leather.tail().contains(",cap:"));

        // ---------------------------------------------------------------- the engine's SoftLeather enum (server.jar), when it loads
        try {
            Class<?> sl = Class.forName("content.global.skill.crafting.armour.LeatherCrafting$SoftLeather");
            int ok = 0;
            for (int i = 0; i < W93Leather.ROWS.length; i++) {
                Object e = sl.getMethod("valueOf", String.class).invoke(null, W93Leather.NAMES[i]);
                Object prod = sl.getMethod("getProduct").invoke(e);
                int pid = (Integer) prod.getClass().getMethod("getId").invoke(prod), lv = (Integer) sl.getMethod("getLevel").invoke(e);
                if (pid == W93Leather.ROWS[i][0] && lv == W93Leather.ROWS[i][1]) ok++;
            }
            check("E1 every row matches the engine's SoftLeather enum (product, level): " + ok + "/" + W93Leather.ROWS.length, ok == W93Leather.ROWS.length);
        } catch (Throwable t) {
            System.out.println("[TestW93Leather] SKIP E1 engine SoftLeather enum did not load outside a world: " + t);
        }

        System.out.println("[TestW93Leather] DONE " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
