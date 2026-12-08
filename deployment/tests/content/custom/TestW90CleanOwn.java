package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w90 (-Dbots.herb.cleanOwn, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW90CleanOwn <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.herb.cleanOwn=true. The pure rules (W90Clean) are called; the W37Craft wiring is read
 * from the source (W37Craft's run path needs a world): the hook sits behind the flag, after every potion gate, only where no
 * potion row was found, and the clean-only path makes no coin call (no bot stock, no shop, no sale).
 */
public final class TestW90CleanOwn {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW90CleanOwn] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static String body(String src, String from, String to) { int a = src.indexOf(from); int b = a < 0 ? -1 : src.indexOf(to, a); return a < 0 || b < 0 ? "" : src.substring(a, b); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String wraw = read(dir, "W37Craft.java"), craw = read(dir, "W90Clean.java");
        String w = wraw.replace("\r\n", "\n"), c = craw.replace("\r\n", "\n");
        boolean on = Boolean.getBoolean("bots.herb.cleanOwn");
        System.out.println("[TestW90CleanOwn] flag: cleanOwn=" + on);

        // ---------------------------------------------------------------- flag and hourly line
        check("F1 ON follows its property (default off)", W90Clean.ON == on);
        String line = W37Craft.line();
        check("F2 hourly line: clean counters only when ON (off = the t98 line)", line.contains(" cleanRuns=") == on && line.contains(" cleanSkip=none:") == on && line.endsWith(on ? W90Clean.tail() : " spent=" + W37Craft.spent));
        check("F3 the line appends the tail behind the flag only", count(w, "(W90Clean.ON ? W90Clean.tail() : \"\")") == 1 && count(w, "W90Clean.tail()") == 1);

        // ---------------------------------------------------------------- wiring (source)
        String pp = body(w, "static Run planPotions(", "/** w90 (-Dbots.herb.cleanOwn): own bank grimy herbs only");
        int quest = pp.indexOf("if (!questDone(p))"), lvl = pp.indexOf("potSkipLevel++"), cap = pp.indexOf("if (!capOk(1, now, RUNS_HOUR))"),
                pick = pp.indexOf("pickPotion(level, herbs, secs, MIN_N)"), none = pp.indexOf("if (row < 0) {"), hook = pp.indexOf("if (W90Clean.ON) { Run c = planClean(p, level, purse, now); if (c != null) return c; }"),
                skip = pp.indexOf("potSkipNone++; if (purse < MIN_PURSE) skipPoor++; return null;");
        check("W1 hook after the quest, level and cap gates and the potion pick, inside row < 0, before potSkipNone",
                quest > 0 && quest < lvl && lvl < cap && cap < pick && pick < none && none < hook && hook < skip && hook - none < 40);
        int poor = pp.indexOf("if (n <= 0) { if (W90Clean.ON) { Run c = planClean(p, level, purse, now); if (c != null) return c; } skipPoor++; return null; }"), fit = pp.indexOf("n = potFit(");
        check("W2 two hooks, both behind the flag (row < 0, and fix1: after potFit when the purse cannot fund the row, before skipPoor and any take); planClean defined once",
                count(w, "planClean(") == 3 && count(w, "if (W90Clean.ON) { Run c = planClean(") == 2 && fit > skip && poor > fit && poor < pp.indexOf("int got = take("));
        String pc = body(w, "static Run planClean(", "/** w90: a clean-only run ends");
        String ec = body(w, "static void endClean(", "/** Brain.tick while");
        check("W3 planClean: own bank only (take with stock and shop off), no coin path, no purse rule", pc.length() > 100 && pc.contains("take(p, grimy, n, false, false, r); // bank only")
                && count(pc, "take(") == 1 && !pc.contains("Ledger.") && !pc.contains("Wallet") && !pc.contains("afford(") && !pc.contains("MIN_PURSE") && !pc.contains("MarketBrain"));
        check("W4 planClean: its OWN hourly cap (review B2, not the potion cap), checked before any take, batch within MIN_N..POT_MAX and free slots", pc.contains("W90Clean.capUse(); W90Clean.cleanRuns++;") && !pc.contains("capUse(1)") && !pc.contains("capOk(1")
                && pc.indexOf("W90Clean.capOk(now, W90Clean.RUNS_HOUR)") > 0 && pc.indexOf("W90Clean.capOk(now, W90Clean.RUNS_HOUR)") < pc.indexOf("take(p, grimy") && pc.contains("W90Clean.batch(Math.min(g[row], p.getInventory().freeSlots()), POT_MAX)")
                && pc.contains("if (n < MIN_N)") && pc.contains("r.cleanOnly = true;") && pc.contains("r.reserved = false;") && pc.contains("r.step = S_CLEAN;"));
        check("W5 endClean: grimy and clean back to the bank; never sold, supplied, paid or consumed", ec.length() > 100 && ec.contains("new int[]{r.cGrimy, r.cClean}") && !ec.contains("supply") && !ec.contains("consume")
                && !ec.contains("pay(") && !ec.contains("give") && ec.contains("Ledger.Wallet.coins(p)"));
        String end = body(w, "static void end(", "int product");
        check("W6 end: clean-only branch after the run is cleared, before any product or sale", end.indexOf("b.w37 = null;") > 0 && end.indexOf("b.w37 = null;") < end.indexOf("if (r.cleanOnly) { endClean(r, p, gaveUp, why);"));
        check("W7 clean step uses the run's herb; next ends a clean-only run before vials", w.contains("int grimy = r.cleanOnly ? r.cGrimy : POT_ROWS[r.row][0];")
                && w.contains("if (r.cleanOnly) { end(b, false, \"cleaned\"); return; }") && w.indexOf("if (r.cleanOnly) { end(b, false, \"cleaned\")") < w.indexOf("take(p, VIAL, clean - inPack(p, VIAL), true, true, r)"));
        check("W8 clean counted apart from potions (herbsCleaned untouched by clean-only runs)", w.contains("if (r.cleanOnly) W90Clean.cleanHerbs++; else herbsCleaned++;"));
        check("W9 W90Clean is pure: no engine class, no coin, no RNG", !c.contains("import core.") && !c.contains("import content.global") && !c.contains("Ledger") && !c.contains("Wallet")
                && !c.contains("Random") && !c.contains("nextInt"));
        check("W10 CRLF kept on both files", wraw.contains("\r\n") && !wraw.replace("\r\n", "").contains("\n") && craw.contains("\r\n") && !craw.replace("\r\n", "").contains("\n"));

        // ---------------------------------------------------------------- pure rules
        int[] z = new int[W90Clean.ROWS.length];
        int[] guam5 = z.clone(); guam5[0] = 5;
        int[] guam2 = z.clone(); guam2[0] = 2;
        int[] mix = z.clone(); mix[0] = 9; mix[4] = 4;
        int[] mixLow = z.clone(); mixLow[0] = 9; mixLow[4] = 2;
        check("P1 level 3, guam 5 -> guam", W90Clean.pick(3, guam5, 3) == 0);
        check("P2 level 2 -> none", W90Clean.pick(2, guam5, 3) == -1);
        check("P3 guam 2 (under MIN_N) -> none", W90Clean.pick(3, guam2, 3) == -1);
        check("P4 level 25, guam 9 + ranarr 4 -> ranarr (highest level met)", W90Clean.pick(25, mix, 3) == 4 && W90Clean.ROWS[4][0] == 207);
        check("P5 level 24 -> guam (ranarr needs 25); ranarr 2 -> guam", W90Clean.pick(24, mix, 3) == 0 && W90Clean.pick(99, mixLow, 3) == 0);
        check("P6 empty bank -> none", W90Clean.pick(99, z, 3) == -1 && W90Clean.pick(99, new int[0], 3) == -1);
        check("P7 batch: cap 13, what is there below, never negative", W90Clean.batch(40, 13) == 13 && W90Clean.batch(5, 13) == 5 && W90Clean.batch(-1, 13) == 0);
        check("P8 purse plays no part: pick and batch take no coins", !c.contains("purse") && !c.contains("coins"));
        check("P9 a potion row wins: pickPotion finds the guam potion, so the row < 0 branch (the only hook) is not reached",
                W37Craft.pickPotion(3, new int[]{5, 0, 0, 0, 0}, new int[]{5, 0, 0, 0, 0}, 3) == 0);
        boolean asc = true; for (int i = 1; i < W90Clean.ROWS.length; i++) asc &= W90Clean.ROWS[i][2] > W90Clean.ROWS[i - 1][2];
        check("P10 table: 9 rows, levels rising, potion herbs agree with W37Craft.POT_ROWS", W90Clean.ROWS.length == 9 && asc
                && W90Clean.ROWS[0][0] == W37Craft.POT_ROWS[0][0] && W90Clean.ROWS[0][1] == W37Craft.POT_ROWS[0][1] && W90Clean.ROWS[2][1] == W37Craft.POT_ROWS[1][1]
                && W90Clean.ROWS[4][1] == W37Craft.POT_ROWS[2][1] && W90Clean.ROWS[6][1] == W37Craft.POT_ROWS[3][1] && W90Clean.ROWS[8][1] == W37Craft.POT_ROWS[4][1]);

        // ---------------------------------------------------------------- own hourly cap (review B2)
        check("C1 knob bots.herb.cleanOwn.runsPerHour, default 12", W90Clean.RUNS_HOUR == Math.max(1, Integer.getInteger("bots.herb.cleanOwn.runsPerHour", 12)));
        W90Clean.hourStart = 0; W90Clean.hourRuns = 0;
        int pot0 = W37Craft.HOUR_RUNS[1];
        long t0 = 10 * 3_600_000L;
        boolean c1 = W90Clean.capOk(t0, 2); W90Clean.capUse(); boolean c2 = W90Clean.capOk(t0 + 1, 2); W90Clean.capUse(); boolean c3 = W90Clean.capOk(t0 + 2, 2);
        boolean c4 = W90Clean.capOk(t0 + 3_600_000L, 2);
        check("C2 own window: 2 runs then shut, open again an hour later", c1 && c2 && !c3 && c4);
        check("C3 clean runs leave the potion window alone (W37Craft.HOUR_RUNS[1] unchanged)", W37Craft.HOUR_RUNS[1] == pot0 && W37Craft.capOk(1, t0, W37Craft.RUNS_HOUR));
        check("C4 hourly tail reports cleanSkip none and cap", W90Clean.tail().contains(" cleanSkip=none:") && W90Clean.tail().contains(",cap:"));

        // ---------------------------------------------------------------- the engine's Herbs enum (server.jar), when it loads
        try {
            Class<?> herbs = Class.forName("content.global.skill.herblore.Herbs");
            Object[] vals = herbs.getEnumConstants();
            int ok = 0;
            for (int[] row : W90Clean.ROWS) for (Object h : vals) {
                Object herb = herbs.getMethod("getHerb").invoke(h), prod = herbs.getMethod("getProduct").invoke(h);
                int gid = (Integer) herb.getClass().getMethod("getId").invoke(herb), pid = (Integer) prod.getClass().getMethod("getId").invoke(prod);
                int lv = (Integer) herbs.getMethod("getLevel").invoke(h);
                if (gid == row[0] && pid == row[1] && lv == row[2]) { ok++; break; }
            }
            check("E1 every row matches the engine's Herbs enum (grimy, clean, level): " + ok + "/" + W90Clean.ROWS.length, ok == W90Clean.ROWS.length);
        } catch (Throwable t) {
            System.out.println("[TestW90CleanOwn] SKIP E1 engine Herbs enum did not load outside a world: " + t);
        }

        System.out.println("[TestW90CleanOwn] DONE " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
