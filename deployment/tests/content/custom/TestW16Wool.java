package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w72 (a): bots.craft.spinJob.fix1, the wool -> spin chain that trains Crafting to 10 (the test notes (a)).
 * Plain java, no world: W16's pure rules are executed (woolTurn, inShare, offset, turnDue, lift, woolDecision, woolLine,
 * spinDecision); the Brain hooks need a world, so their wiring is read from the source.
 *   java -cp "out;server.jar" content.custom.TestW16Wool <addons-src/content/custom>
 *   java -Dbots.craft.spinJob=true -Dbots.craft.spinJob.fix1=true -cp "out;server.jar" content.custom.TestW16Wool <dir>
 * Prints one PASS/FAIL line per check and "[TestW16Wool] DONE n pass, m fail"; exit code 1 on any fail.
 */
public final class TestW16Wool {
    static int pass, fail;
    static void check(String what, boolean ok) { if (ok) pass++; else fail++; System.out.println("[TestW16Wool] " + (ok ? "PASS " : "FAIL ") + what); }

    /** The fire regex of the test notes (a), as the farm read uses it. */
    static final Pattern FIRE = Pattern.compile("^\\[Spin\\] .+ chains wool to balls of wool at the wheel .+ \\(Crafting \\d+,");

    static String src0(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static String sa0(String dir) throws Exception { return src0(dir, "SmartAdventurers.java"); }

    public static void main(String[] a) throws Exception {
        String dir = a.length > 0 ? a[a.length - 1] : "deployment/addons-src/content/custom";
        boolean job = Boolean.getBoolean("bots.craft.spinJob"), fix = Boolean.getBoolean("bots.craft.spinJob.fix1");
        check("D SPIN_FIX1 = spinJob && spinJob.fix1 (" + W16.SPIN_FIX1 + "); knobs every " + W16.WOOL_EVERY + " share " + W16.WOOL_SHARE,
                W16.SPIN_FIX1 == (job && fix) && W16.WOOL_EVERY == Math.max(1, Integer.getInteger("bots.craft.spinJob.fix1.every", 3))
                        && W16.WOOL_SHARE == Integer.getInteger("bots.craft.spinJob.fix1.share", 20) && W16.BALL_OF_WOOL == 1759);

        // T woolTurn(on, crafting, count, every, inShare, woolStock, woolTarget)
        check("T1 Crafting 9, in share, turn due, wool under target -> turn", W16.woolTurn(true, 9, 3, 3, true, 5, 150));
        check("T2 Crafting 10 -> no turn (flax / spinJob takes over)", !W16.woolTurn(true, 10, 3, 3, true, 5, 150));
        check("T3 Crafting 1 -> turn", W16.woolTurn(true, 1, 6, 3, true, 0, 10));
        check("T4 out of the share -> no turn", !W16.woolTurn(true, 5, 3, 3, false, 5, 150));
        check("T5 stock at target -> no turn", !W16.woolTurn(true, 5, 3, 3, true, 150, 150));
        check("T6 stock over target -> no turn", !W16.woolTurn(true, 5, 3, 3, true, 151, 150));
        check("T7 turn not due (count 4 of every 3) -> no turn", !W16.woolTurn(true, 5, 4, 3, true, 5, 150) && !W16.woolTurn(true, 5, 5, 3, true, 5, 150));
        check("T8 flag off -> never", !W16.woolTurn(false, 5, 3, 3, true, 5, 150));
        check("T9 every 1 -> every choice", W16.woolTurn(true, 5, 1, 1, true, 5, 150) && W16.woolTurn(true, 5, 2, 1, true, 5, 150));
        check("T10 count 0 is never a turn", !W16.turnDue(0, 1) && !W16.turnDue(0, 3) && W16.turnDue(3, 3) && !W16.turnDue(2, 3));
        int turns = 0; for (int n = 1; n <= 300; n++) if (W16.woolTurn(true, 5, n, 3, true, 0, 150)) turns++;
        check("T11 one choice in three over 300 choices: " + turns, turns == 100);

        // X the shelf gate (train-91): woolTurn gets target * stockX as its woolTarget
        check("X1 stockX knob default 4 (" + W16.WOOL_STOCK_X + ")", W16.WOOL_STOCK_X == Math.max(1, Integer.getInteger("bots.craft.spinJob.fix1.stockX", 4))
                && (System.getProperty("bots.craft.spinJob.fix1.stockX") != null || W16.WOOL_STOCK_X == 4));
        check("X2 farm seed stock 375 / target 150: turn at x=4 (cap 600)", W16.woolCap(150, 4) == 600 && W16.woolTurn(true, 5, 3, 3, true, 375, W16.woolCap(150, 4)));
        check("X3 stock 375 / target 150: no turn at x=2 (cap 300) or x=1 (the old gate)", !W16.woolTurn(true, 5, 3, 3, true, 375, W16.woolCap(150, 2))
                && !W16.woolTurn(true, 5, 3, 3, true, 375, W16.woolCap(150, 1)) && !W16.woolTurn(true, 5, 3, 3, true, 600, W16.woolCap(150, 4)));
        check("X4 flag off -> never, whatever the cap", !W16.woolTurn(false, 5, 3, 3, true, 0, W16.woolCap(150, 4)) && !W16.woolTurn(false, 5, 3, 3, true, 375, W16.woolCap(150, 1000)));
        check("X5 cap: x below 1 acts as 1, no overflow", W16.woolCap(150, 0) == 150 && W16.woolCap(150, -3) == 150 && W16.woolCap(Integer.MAX_VALUE, 4) == Integer.MAX_VALUE);
        String hour = W16.woolHourLine(7, 5, 2, 375, 150, 4);
        check("X6 hour line format: " + hour, hour.equals("[Spin] wool hour: turns=7 starts=5 skips=2 stock=375 target=150 x=4"));
        check("X7 hour line does not match the fire regex", !FIRE.matcher(hour).find());
        check("X8 caller passes the cap only behind SPIN_FIX1 (off path: woolTurn never called)",
                sa0(dir).contains("if (W16.SPIN_FIX1 && W16.woolTurn(true, lvl, n + W16.offset(nm, W16.WOOL_EVERY), W16.WOOL_EVERY, W16.inShare(nm, W16.WOOL_SHARE), MarketBrain.stockOf(W16.BALL_OF_WOOL), W16.woolCap(MarketBrain.target(W16.BALL_OF_WOOL), W16.WOOL_STOCK_X)))"));
        check("X9 hour timer only under SPIN_FIX1", src0(dir, "W16.java").contains("if (SPIN_FIX1) { // the wool hour line only with spinJob.fix1 on"));

        // S share and offset: name hash only (no RNG): same answer every call, about pct percent of names
        int in20 = 0, in100 = 0, in0 = 0; boolean stable = true, offOk = true;
        for (int i = 0; i < 2000; i++) {
            String nm = "Bot" + i + (i % 3 == 0 ? "Ilton" : "son");
            boolean s = W16.inShare(nm, 20);
            if (s) in20++;
            if (s != W16.inShare(nm, 20) || s != W16.inShare(nm.toUpperCase(java.util.Locale.ROOT), 20)) stable = false;
            if (W16.inShare(nm, 100)) in100++;
            if (W16.inShare(nm, 0)) in0++;
            int o = W16.offset(nm, 3); if (o < 0 || o >= 3 || W16.offset(nm, 1) != 0) offOk = false;
        }
        check("S1 share 20 of 2000 names: " + in20 + " (300..500), stable, case-blind", in20 >= 300 && in20 <= 500 && stable);
        check("S2 share 100 = all, 0 = none, null = none", in100 == 2000 && in0 == 0 && !W16.inShare(null, 100));
        check("S3 offset in [0, every), 0 for every 1 or no name", offOk && W16.offset(null, 3) == 0);

        // L the weight lift
        check("L lift: 0 -> 50 when turned, 80 stays 80, not turned / off unchanged",
                W16.lift(true, 0, true) == 50.0 && W16.lift(true, 80, true) == 80.0 && W16.lift(true, 0, false) == 0.0 && W16.lift(false, 0, true) == 0.0);

        // W woolDecision + the line
        check("W1 woolDecision: go at any level with a wheel and an ok chain; off; no wheel; chain refused",
                W16.woolDecision(true, true, true) == W16.SPIN_GO && W16.woolDecision(false, true, true) == W16.SPIN_OFF
                        && W16.woolDecision(true, false, true) == W16.SPIN_NO_WHEEL && W16.woolDecision(true, true, false) == W16.SPIN_PROBLEM);
        String line = W16.woolLine("Cheeseilton221", "[3084, 3428, 0]", 5, 199);
        check("W2 woolLine matches the fire regex: " + line, FIRE.matcher(line).find()
                && line.equals("[Spin] Cheeseilton221 chains wool to balls of wool at the wheel [3084, 3428, 0] (Crafting 5, 199 tiles from the pen)"));
        String flaxLine = "[Spin] Cheeseilton221 chains flax to bow strings at the wheel [2732, 3276, 0] (Crafting 12, 40 tiles from the field)";
        check("W3 the base flax line and the wool skip line do not match the fire regex", !FIRE.matcher(flaxLine).find()
                && !FIRE.matcher("[Spin] Cheeseilton221 wool skip: no ground-floor wheel within reach (Crafting 5)").find());

        // U spinDecision (bots.craft.spinJob, live) unchanged by the sub-flag
        check("U spinDecision table as train-89: off, low (9), no wheel, refused, go (10)",
                W16.spinDecision(false, true, 50, true, true) == W16.SPIN_OFF && W16.spinDecision(true, false, 50, true, true) == W16.SPIN_OFF
                        && W16.spinDecision(true, true, 9, true, true) == W16.SPIN_LOW && W16.spinDecision(true, true, 10, false, true) == W16.SPIN_NO_WHEEL
                        && W16.spinDecision(true, true, 10, true, false) == W16.SPIN_PROBLEM && W16.spinDecision(true, true, 10, true, true) == W16.SPIN_GO
                        && W16.SPIN_LEVEL == 10);

        check("D5 hourMs clamp: 0 / negative -> 1000 ms, 1000+ kept", W16.hourMs(0) == 1000L && W16.hourMs(-5) == 1000L && W16.hourMs(Long.MIN_VALUE) == 1000L
                        && W16.hourMs(120_000L) == 120_000L && W16.hourMs(3_600_000L) == 3_600_000L);

        // H wiring (Brain needs a world): each hook behind its flag, the live spinJob line untouched, no RNG in W16
        String sa = new String(Files.readAllBytes(Paths.get(dir, "SmartAdventurers.java")), StandardCharsets.UTF_8);
        String w16 = new String(Files.readAllBytes(Paths.get(dir, "W16.java")), StandardCharsets.UTF_8);
        check("H1 Brain.start: the wool hook behind SPIN_FIX1 next to the live flax hook (unchanged)",
                sa.contains("if (W16.SPIN_FIX1 && job.hunt == null && job.chain == 0 && errandFor == null && job.task == AfkTasks.Task.WOOL) W16.woolJob(p, r, spotAt);")
                        && sa.contains("if (W16.SPIN_JOB && job.hunt == null && job.chain == 0 && errandFor == null && job.task == AfkTasks.Task.FLAX) W16.spinJob(p, r, spotAt);"));
        check("H2 chooser: the turn only under the flags, the lift only on the turned job",
                sa.contains("AfkTasks.Task w16T = null; if (W16.SPIN_FIX1 || W62Amulets.FIX1) { w16Want = null; w16T = w16Turn(); w16Want = w16T; }")
                        && sa.contains("if (w16T != null && j.hunt == null && j.chain == 0 && j.task == w16T) weight = W16.lift(true, weight, true);")
                        && sa.contains("if (crew != null || errandFor != null || deliverTo != null) return null;"));
        check("H3 no RNG in W16", !w16.contains("RNG.") && !w16.contains("new Random") && !w16.contains("Math.random"));

        System.out.println("[TestW16Wool] DONE " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
