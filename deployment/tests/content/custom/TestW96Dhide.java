package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w96 (-Dbots.craft.dhideKeep, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW96Dhide <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.craft.dhideKeep=true. The pure rule (W96Dhide) and the W3Skills.keep entry Artisans
 * uses at L419 (plan) and L481 (buy) are called; the Artisans plan arithmetic (avail = stock - keep, times = avail / inAmt)
 * is re-done here for the blue d'hide body row (2499, 3 x 2505), since Artisans.plan needs a world.
 * fix1: H1-H5 raw hides keep 10 / leather n; M1-M4 the margin-gate helper W96Dhide.rowOk; fix1b M5-M9 its Artisans hook.
 * Also run with -Dbots.craft.dhideKeep=true -Dbots.craft.dhideKeep.minMargin=0 (gate on).
 */
public final class TestW96Dhide {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW96Dhide] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    /** Artisans L419 for one input: batches the shelf allows above the reserve (the min over inputs; one input here). */
    static int times(int stock, int inAmt) { int avail = stock - W3Skills.keep("crafting", 2505, Artisans.KEEP_INPUT); return Math.max(0, avail / inAmt); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String w3 = read(dir, "W3Skills.java"), ar = read(dir, "Artisans.java");
        boolean on = Boolean.getBoolean("bots.craft.dhideKeep");
        System.out.println("[TestW96Dhide] flag: dhideKeep=" + on + " n=" + W96Dhide.N + " crafter2=" + W5bSkills.CRAFTER2);

        // ---------------------------------------------------------------- flag and hourly line
        check("F1 ON follows its property (default off), n default 5", W96Dhide.ON == on && W96Dhide.N == Math.max(0, Math.min(50, Integer.getInteger("bots.craft.dhideKeep.n", 5))));
        String line = W3Skills.line();
        check("F2 [W3] hourly line: dhide counters only when ON (off = the t99 line, ends agiLaps=)", line.contains(" dhideKeep=") == on && line.contains(" dhideKeepCut=") == on
                && (on ? line.endsWith(W96Dhide.tail()) : line.endsWith(" agiLaps=" + W3Skills.agiLapsRun)));
        check("F3 tail empty when off", on || W96Dhide.tail().isEmpty());
        check("F4 anyOn unchanged by w96 (the [W3] line needs another W3 flag; TestW3Skills F pins anyOn to the 9 W3 flags)", W3Skills.anyOn() == (W3Skills.SMELT_FIX || W3Skills.HERB_FIX || W3Skills.ARROW_FIX
                || W3Skills.WW_SEED || W3Skills.SHARE_ON || W3Skills.CHEAP_FOOD || W3Skills.RESTOCK || W3Skills.PLANK_FIX || W3Skills.AGI_LAPS));

        // ---------------------------------------------------------------- pure rule
        check("K1 off: every d'hide input keeps keepIn", W96Dhide.keep(false, false, "crafting", 2505, 50, 5) == 50 && W96Dhide.keep(false, false, "crafting", 1751, 50, 5) == 50);
        check("K2 on: 4 hides + 4 leathers -> n", W96Dhide.keep(true, false, "crafting", 1745, 50, 5) == 5 && W96Dhide.keep(true, false, "crafting", 2505, 50, 5) == 5
                && W96Dhide.keep(true, false, "crafting", 2507, 50, 5) == 5 && W96Dhide.keep(true, false, "Crafting", 2509, 50, 5) == 5
                && W96Dhide.keep(true, false, "crafting", 1747, 50, 0) == 0 && W96Dhide.keep(true, false, "crafting", 1749, 50, 5) == 5
                && W96Dhide.keep(true, false, "crafting", 1751, 50, 5) == 5 && W96Dhide.keep(true, false, "crafting", 1753, 50, 5) == 5);
        check("K3 on: other crafting inputs (cowhide 1739, leather 1741, uncut sapphire 1623, gold bar 2357) unchanged",
                W96Dhide.keep(true, false, "crafting", 1739, 50, 5) == 50 && W96Dhide.keep(true, false, "crafting", 1741, 50, 5) == 50
                && W96Dhide.keep(true, false, "crafting", 1623, 50, 5) == 50 && W96Dhide.keep(true, false, "crafting", 2357, 50, 5) == 50);
        check("K4 on: other trades unchanged (fletching/smithing with a leather id)", W96Dhide.keep(true, false, "fletching", 2505, 50, 5) == 50 && W96Dhide.keep(true, false, "smithing", 1751, 50, 5) == 50);
        check("K5 on with crafter2: unchanged (W5bSkills owns the crafting keep there; no double cut with Artisans L420)", W96Dhide.keep(true, true, "crafting", 2505, 50, 5) == 50);
        check("K6 never raises a lower keep", W96Dhide.keep(true, false, "crafting", 2505, 3, 5) == 3);
        check("K7 n clamped 0..50", W96Dhide.N >= 0 && W96Dhide.N <= 50);

        // ---------------------------------------------------------------- fix1: raw hides keep 10, leather keeps n (review go/no-go 5a)
        check("H1 fix1 pure rule: 4 hides -> min(keepIn, 10), 4 leathers -> min(keepIn, n); never raises; off/crafter2/other inputs/trades keep keepIn",
                W96Dhide.HIDE_KEEP == 10
                && W96Dhide.keep(true, false, "crafting", 1747, 50, 5, 10) == 10 && W96Dhide.keep(true, false, "crafting", 1749, 50, 5, 10) == 10
                && W96Dhide.keep(true, false, "crafting", 1751, 50, 5, 10) == 10 && W96Dhide.keep(true, false, "Crafting", 1753, 50, 5, 10) == 10
                && W96Dhide.keep(true, false, "crafting", 1745, 50, 5, 10) == 5 && W96Dhide.keep(true, false, "crafting", 2505, 50, 5, 10) == 5
                && W96Dhide.keep(true, false, "crafting", 2507, 50, 0, 10) == 0 && W96Dhide.keep(true, false, "crafting", 2509, 50, 5, 10) == 5
                && W96Dhide.keep(true, false, "crafting", 1751, 3, 5, 10) == 3 && W96Dhide.keep(false, false, "crafting", 1751, 50, 5, 10) == 50
                && W96Dhide.keep(true, true, "crafting", 1751, 50, 5, 10) == 50 && W96Dhide.keep(true, false, "crafting", 1739, 50, 5, 10) == 50
                && W96Dhide.keep(true, false, "smithing", 1751, 50, 5, 10) == 50);
        check("H2 hide/leather split covers exactly the 8 ids", W96Dhide.hide(1751) && !W96Dhide.leather(1751) && W96Dhide.leather(2505) && !W96Dhide.hide(2505)
                && !W96Dhide.dhide(1739) && !W96Dhide.dhide(1741));

        // ---------------------------------------------------------------- the W3Skills.keep entry Artisans calls
        int cut0 = W96Dhide.keepCut;
        int k = W3Skills.keep("crafting", 2505, Artisans.KEEP_INPUT);
        boolean live = on && !W5bSkills.CRAFTER2;
        check("E1 W3Skills.keep(crafting, 2505, 50) = " + (live ? "n" : "50"), k == (live ? W96Dhide.N : Artisans.KEEP_INPUT));
        check("E2 keepCut moves only when ON", (W96Dhide.keepCut - cut0) == (live && W96Dhide.N < 50 ? 1 : 0));
        check("E3 herblore/fletching W3 keeps untouched by w96", W3Skills.keep(false, false, "herblore", 199, 50) == 50
                && W3Skills.keep("smithing", 2349, Artisans.KEEP_INPUT) == Artisans.KEEP_INPUT);
        // Artisans plan arithmetic for the blue d'hide body (3 x 2505)
        check("A1 40 leather on the shelf: body row " + (live ? "planned (>= 3 bodies)" : "not planned (40 < 53)"), live ? times(40, 3) >= 3 : times(40, 3) == 0);
        check("A2 leather at the keep + 2: body row not planned (on and off)", times((live ? W96Dhide.N : Artisans.KEEP_INPUT) + 2, 3) == 0);
        check("A3 53 leather: body row planned on and off (the old threshold still works)", times(53, 3) >= 1);
        int hk = W3Skills.keep("crafting", 1751, Artisans.KEEP_INPUT), cut1 = W96Dhide.keepCut;
        W3Skills.keep("crafting", 1751, Artisans.KEEP_INPUT);
        check("H3 W3Skills.keep(crafting, 1751 blue hide, 50) = " + (live ? "10" : "50") + ", keepCut " + (live ? "+1" : "+0"), hk == (live ? 10 : 50) && (W96Dhide.keepCut - cut1) == (live ? 1 : 0));
        check("H4 tanning row (1 hide -> 1 leather, Artisans L419 arithmetic): 10 hides none; 11 hides " + (live ? "1 batch" : "none (needs 51)"),
                Math.max(0, 10 - hk) == 0 && Math.max(0, 11 - hk) == (live ? 1 : 0) && Math.max(0, 51 - hk) >= 1);
        check("H5 leather keep stays n under fix1 (E1 again, after hide calls)", W3Skills.keep("crafting", 2505, Artisans.KEEP_INPUT) == (live ? W96Dhide.N : Artisans.KEEP_INPUT));

        // ---------------------------------------------------------------- fix1: margin gate helper (pure; NOT wired - Artisans hook pending)
        java.util.function.IntUnaryOperator guide = id -> id == 2505 ? 2888 : id == 2499 ? 5420 : id == 1745 ? 2237 : id == 1135 ? 4544 : id == 1739 ? 100 : id == 1741 ? 150 : 0;
        int[] body = {2505}, three = {3};
        check("M1 minMargin unset (null): every d'hide row ok (= b0062ee1 behaviour)", W96Dhide.rowOk(true, null, "crafting", 2499, body, three, guide)
                && W96Dhide.rowOk(true, null, "crafting", 1135, new int[]{1745}, three, guide));
        check("M2 blue body at guide (5420 - 3 x 2888 = -3244): minMargin 0 blocks, -3244 allows, -3243 blocks",
                !W96Dhide.rowOk(true, 0, "crafting", 2499, body, three, guide) && W96Dhide.rowOk(true, -3244, "crafting", 2499, body, three, guide)
                && !W96Dhide.rowOk(true, -3243, "crafting", 2499, body, three, guide));
        check("M3 green body at guide (4544 - 6711 = -2167): minMargin -2500 allows, 0 blocks", W96Dhide.rowOk(true, -2500, "crafting", 1135, new int[]{1745}, three, guide)
                && !W96Dhide.rowOk(true, 0, "crafting", 1135, new int[]{1745}, three, guide));
        check("M4 no gate off-flag, other trades, rows with no d'hide input (cowhide -> leather)", W96Dhide.rowOk(false, 0, "crafting", 2499, body, three, guide)
                && W96Dhide.rowOk(true, 0, "fletching", 2499, body, three, guide) && W96Dhide.rowOk(true, 1_000_000, "crafting", 1741, new int[]{1739}, new int[]{1}, guide));
        String w96 = read(dir, "W96Dhide.java");
        String hook = "if (W96Dhide.ON && W96Dhide.MIN_MARGIN != null && !W96Dhide.rowOk(!W5bSkills.CRAFTER2, W96Dhide.MIN_MARGIN, r.trade, r.product, r.inIds, r.inAmts, Artisans::value)) { W96Dhide.marginSkips++; continue; }";
        String bsk = "if (W5bSkills.branchSkips(branch, r.trade, r.inIds)) continue;";
        int bi = ar.indexOf(bsk), hi = ar.indexOf(hook);
        boolean only = true; // train-100: the w98 DECANT block and the w101 A4S guard (flag-guarded continue filters on other rows) may sit between
        if (bi >= 0 && hi > bi) for (String ln : ar.substring(bi, hi).split("\n")) { String t = ln.trim(); if (!(t.isEmpty() || t.startsWith(bsk) || t.startsWith("if (DECANT && W98Decant.isRow(r)) {") || t.startsWith("if (A4S && W86Sinew.skip(r, "))) only = false; }
        check("M5 fix1b wired once: the hook is the line right after the W5b branchSkips line, before the RNG draw; W96Dhide reads minMargin once",
                count(ar, hook) == 1 && bi >= 0 && hi > bi && only && hi < ar.indexOf("RNG.nextDouble() * 0.2")
                && count(w96, "Integer.getInteger(\"bots.craft.dhideKeep.minMargin\")") == 1);
        Integer mm = Integer.getInteger("bots.craft.dhideKeep.minMargin");
        check("M6 MIN_MARGIN follows its property (unset = null = no gate)", java.util.Objects.equals(W96Dhide.MIN_MARGIN, mm));
        boolean gate = on && W96Dhide.MIN_MARGIN != null;
        // the hook's skip condition, re-done with guide values (Artisans::value needs a world)
        java.util.function.BiPredicate<Integer, int[][]> skips = (prod, io) -> W96Dhide.ON && W96Dhide.MIN_MARGIN != null && !W96Dhide.rowOk(!W5bSkills.CRAFTER2, W96Dhide.MIN_MARGIN, "crafting", prod, io[0], io[1], guide);
        check("M7 hook skip: blue body " + (gate && !W5bSkills.CRAFTER2 && W96Dhide.MIN_MARGIN > -3244 ? "skipped" : "kept") + " (margin -3244 at guide); cowhide->leather never; unset/off: nothing skipped",
                skips.test(2499, new int[][]{body, three}) == (gate && !W5bSkills.CRAFTER2 && W96Dhide.MIN_MARGIN > -3244)
                && !skips.test(1741, new int[][]{{1739}, {1}}) && (gate || !skips.test(1135, new int[][]{{1745}, three})));
        java.util.function.IntUnaryOperator tan = id -> id == 1753 ? 1000 : id == 1745 ? 2237 : 0;
        check("M8 tanning (green hide 1000 -> leather 2237, +1237) passes minMargin 0 and 1237, fails 1238; null inIds = ok",
                W96Dhide.rowOk(true, 0, "crafting", 1745, new int[]{1753}, new int[]{1}, tan) && W96Dhide.rowOk(true, 1237, "crafting", 1745, new int[]{1753}, new int[]{1}, tan)
                && !W96Dhide.rowOk(true, 1238, "crafting", 1745, new int[]{1753}, new int[]{1}, tan) && W96Dhide.rowOk(true, 0, "crafting", 2499, null, null, guide));
        check("M9 hourly tail: margin fields only when ON and minMargin set (unset = the fix1 tail)", W96Dhide.tail().contains(" dhideMinMargin=") == gate
                && W96Dhide.tail().contains(" dhideMarginSkip=") == gate && (!on || W96Dhide.tail().startsWith(" dhideKeep=" + W96Dhide.N + " dhideKeepCut=")));

        // ---------------------------------------------------------------- fix2: d'hide armour cap (pure; uses its own capHour/walletPct)
        int[] tanIn = {1753}, one = {1};
        check("C1 off / other rows / tanning: times unchanged", W96Dhide.capTimes(false, "crafting", body, three, 1, 7, 74_442, 0, guide, 3, 20) == 7
                && W96Dhide.capTimes(true, "crafting", new int[]{1739}, one, 1, 7, 0, 0, guide, 3, 20) == 7 && W96Dhide.capTimes(true, "crafting", tanIn, one, 1, 7, 0, 0, guide, 3, 20) == 7
                && W96Dhide.capTimes(true, "smithing", body, three, 1, 7, 0, 0, guide, 3, 20) == 7);
        long t0 = 10_000_000_000L; W96Dhide.hourStart = 0; W96Dhide.madeHour = 0;
        check("C2 wallet share: 74,442 gp purse, 20% = 14,888, body 8,664 -> 1 batch; purse 10,000 -> 0; no guard (-1) -> hour cap 3",
                W96Dhide.capTimes(true, "crafting", body, three, 1, 7, 74_442, t0, guide, 3, 20) == 1 && W96Dhide.capTimes(true, "crafting", body, three, 1, 7, 10_000, t0, guide, 3, 20) == 0
                && W96Dhide.capTimes(true, "crafting", body, three, 1, 7, -1, t0, guide, 3, 20) == 3);
        W96Dhide.made(true, "crafting", body, 2, t0 + 1000);
        check("C3 hour cap counts made(): 2 made -> 1 left; 3 made -> 0; tanning not counted", W96Dhide.capTimes(true, "crafting", body, three, 1, 7, -1, t0 + 2000, guide, 3, 20) == 1
                && W96Dhide.madeHour == 2);
        W96Dhide.made(true, "crafting", tanIn, 5, t0 + 2500); W96Dhide.made(true, "crafting", body, 1, t0 + 3000);
        check("C4 at the cap: 0 batches (tanning made() ignored)", W96Dhide.madeHour == 3 && W96Dhide.capTimes(true, "crafting", body, three, 1, 7, -1, t0 + 4000, guide, 3, 20) == 0);
        check("C5 next hour: window rolls, 3 again", W96Dhide.capTimes(true, "crafting", body, three, 1, 7, -1, t0 + 3_600_000L, guide, 3, 20) == 3 && W96Dhide.madeHour == 0);
        check("C6 capHour 0 = no d'hide armour; walletPct 100 lets 8 bodies on 74,442", W96Dhide.capTimes(true, "crafting", body, three, 1, 7, -1, t0 + 3_600_001L, guide, 0, 20) == 0
                && W96Dhide.capTimes(true, "crafting", body, three, 1, 9, 74_442, t0 + 3_600_001L, guide, 100, 100) == 8);
        check("C7 knobs follow their properties (default 3 and 20)", W96Dhide.CAP_HOUR == Math.max(0, Math.min(100, Integer.getInteger("bots.craft.dhideKeep.capHour", 3)))
                && W96Dhide.WALLET_PCT == Math.max(0, Math.min(100, Integer.getInteger("bots.craft.dhideKeep.walletPct", 20))));
        check("C8 tail: cap fields only when ON", W96Dhide.tail().contains(" dhideCapHour=") == on && W96Dhide.tail().contains(" dhideCapCut=") == on);
        W96Dhide.hourStart = 0; W96Dhide.madeHour = 0;

        // ---------------------------------------------------------------- wiring (source)
        check("W1 W3Skills.keep(String,int,int) applies W96Dhide behind its flag, once", count(w3, "if (W96Dhide.ON) k = W96Dhide.keep(W5bSkills.CRAFTER2, trade, inputId, k);") == 1);
        check("W2 line() appends W96Dhide.tail() once; anyOn has no w96 term", count(w3, "W96Dhide.tail()") == 1 && !w3.contains("|| W96Dhide.ON"));
        check("W3 Artisans plan (L419) and buy (L481) both read W3Skills.keep with KEEP_INPUT",
                count(ar, "W3Skills.keep(r.trade, r.inIds[k], KEEP_INPUT)") == 1 && count(ar, "W3Skills.keep(plan.r.trade, plan.r.inIds[k], KEEP_INPUT)") == 1);
        check("W4 Artisans: the only w96 code is the fix1b hook + the fix2 cap (purse, plan, buy): 4 W96Dhide.ON, 10 W96Dhide refs, KEEP_INPUT 50", count(ar, "W96Dhide.ON") == 4 && count(ar, "W96Dhide.") == 10 && Artisans.KEEP_INPUT == 50);
        String capHook = "if (W96Dhide.ON && owedQ <= 0 && (times = W96Dhide.capTimes(!W5bSkills.CRAFTER2, r.trade, r.inIds, r.inAmts, r.amount, times, purse, System.currentTimeMillis(), Artisans::value)) <= 0) continue;";
        check("W5 fix2 cap hook once, after 'if (times <= 0) continue;' and before the RNG draw; made() once before buyInputs' 'return true'; purse -1 when off",
                count(ar, capHook) == 1 && ar.indexOf(capHook) > ar.indexOf("if (times <= 0) continue;") && ar.indexOf(capHook) < ar.indexOf("RNG.nextDouble() * 0.2")
                && count(ar, "if (W96Dhide.ON) W96Dhide.made(!W5bSkills.CRAFTER2, plan.r.trade, plan.r.inIds, plan.times * plan.r.amount, System.currentTimeMillis());") == 1
                && count(ar, "final long purse96 = W96Dhide.ON ? Ledger.Wallet.coins(bot) : -1L;") == 1 && count(ar, "return choose(trade, skillLevel, branch, -1L);") == 1);

        System.out.println("[TestW96Dhide] DONE " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
