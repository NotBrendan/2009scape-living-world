package content.custom;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w157 (-Dbots.thieve.tripPicks, default off; the test notes). Plain java:
 *   java -cp "<build>;server.jar" content.custom.TestW157ThieveTrip <addons-src>/content/custom
 * Run bare (off) and with -Dbots.thieve.tripPicks=true (on). The pure rules are called; the one SmartAdventurers hook is read
 * from the source (behind W157ThieveTrip.ON, after the W43 stall line, before the Runner is made).
 */
public final class TestW157ThieveTrip {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW157ThieveTrip] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean asked = Boolean.getBoolean("bots.thieve.tripPicks");
        PrintStream out0 = System.out; ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true, "UTF-8"));
        boolean on;
        try { on = W157ThieveTrip.ON; } finally { System.setOut(out0); }
        check("class init prints nothing", buf.toString("UTF-8").isEmpty());
        check("ON follows the one property (" + asked + ")", on == asked);

        // rows
        check("four rows", W157ThieveTrip.row("pp_man") == 0 && W157ThieveTrip.row("pp_farmer") == 1 && W157ThieveTrip.row("pp_warrior") == 2 && W157ThieveTrip.row("pp_guard") == 3);
        check("knights, master farmers, stalls, wool, null are not rows", W157ThieveTrip.row("pp_knight") == -1 && W157ThieveTrip.row("pp_master_farmer") == -1
            && W157ThieveTrip.row("stall_baker") == -1 && W157ThieveTrip.row("c_wool") == -1 && W157ThieveTrip.row(null) == -1 && W157ThieveTrip.row("") == -1);
        check("unit: man 3, farmer 10, warrior 18, guard 30, other 0", W157ThieveTrip.unit("pp_man") == 3 && W157ThieveTrip.unit("pp_farmer") == 10
            && W157ThieveTrip.unit("pp_warrior") == 18 && W157ThieveTrip.unit("pp_guard") == 30 && W157ThieveTrip.unit("pp_knight") == 0 && W157ThieveTrip.unit("iron") == 0);

        // trip target
        check("off: every row keeps the base", W157ThieveTrip.trip(false, "pp_warrior", 56) == 56 && W157ThieveTrip.trip(false, "pp_man", 56) == 56 && W157ThieveTrip.trip(false, "pp_guard", 7) == 7);
        check("on: 10 pockets a row (30 / 100 / 180 / 300)", W157ThieveTrip.trip(true, "pp_man", 56) == 30 && W157ThieveTrip.trip(true, "pp_farmer", 56) == 100
            && W157ThieveTrip.trip(true, "pp_warrior", 56) == 180 && W157ThieveTrip.trip(true, "pp_guard", 56) == 300);
        check("on: the test knob tripMax does not shrink a sized trip", W157ThieveTrip.trip(true, "pp_warrior", 5) == 180);
        check("on: other jobs keep the base", W157ThieveTrip.trip(true, "pp_knight", 1500) == 1500 && W157ThieveTrip.trip(true, "stall_baker", 28) == 28 && W157ThieveTrip.trip(true, null, 56) == 56);
        check("a sized trip is over the old 14 for every row", W157ThieveTrip.trip(true, "pp_man", 56) > 14);
        // the Runner's own expression: min(tripMax, max(min(14, tripMax), want)) with tripMax = want = target
        int t = W157ThieveTrip.trip(true, "pp_warrior", 56);
        check("the Runner target comes out as the sized trip", Math.min(t, Math.max(Math.min(14, t), t)) == 180);

        // xp
        check("xpOf: 10 warrior pockets 260, 10 farmer 145, 10 man 80, 10 guard 468", W157ThieveTrip.xpOf("pp_warrior", 10) == 260 && W157ThieveTrip.xpOf("pp_farmer", 10) == 145
            && W157ThieveTrip.xpOf("pp_man", 10) == 80 && W157ThieveTrip.xpOf("pp_guard", 10) == 468);
        check("xpOf: 1 warrior pocket 26; other rows and n <= 0 give 0", W157ThieveTrip.xpOf("pp_warrior", 1) == 26 && W157ThieveTrip.xpOf("pp_knight", 10) == 0 && W157ThieveTrip.xpOf("pp_man", 0) == 0 && W157ThieveTrip.xpOf("pp_man", -3) == 0);

        // lines
        String fire = W157ThieveTrip.fireLine("Immef", "pp_warrior", 180, 56, 31);
        check("fire line shape", fire.equals("[W157] trip Immef pickpockets pp_warrior for 10 pockets (target 180, was 14, Thieving 31)"));
        String hour = W157ThieveTrip.hourLine(1234);
        check("hour line shape", hour.startsWith("[W157] hour: trips=") && hour.contains(" man=") && hour.contains(" farmer=") && hour.contains(" warrior=") && hour.contains(" guard=")
            && hour.contains(" picksPlanned=") && hour.contains(" thieveXp=1234 coinsPlanned=") && hour.contains(" capped=") && hour.endsWith(" coinsHour=" + W157ThieveTrip.COINS_HOUR));
        check("hourMs clamps", W157ThieveTrip.hourMs(0) == 1000L && W157ThieveTrip.hourMs(-5) == 1000L && W157ThieveTrip.hourMs(3_600_000L) == 3_600_000L);
        check("no trip counted by the pure calls", W157ThieveTrip.trips == 0 && W157ThieveTrip.picksPlanned == 0);
        check("xpNow with no bots is 0", W157ThieveTrip.xpNow() == 0);

        // fix1: the hour ceiling (explicit cap 2500, explicit clock; the static window is this test's alone)
        check("coinsHour default 2500 (or the property)", W157ThieveTrip.COINS_HOUR == Integer.getInteger("bots.thieve.tripPicks.coinsHour", 2500));
        long t0 = 10_000_000L; W157ThieveTrip.winStart = 0; W157ThieveTrip.winCoins = 0; W157ThieveTrip.capped = 0; W157ThieveTrip.coinsPlanned = 0;
        boolean under = true; for (int i = 0; i < 12; i++) under &= W157ThieveTrip.allow(t0 + i, 180, 2500); // 12 warrior trips = 2,160
        check("under the ceiling allows (12 warrior trips, 2,160 planned)", under && W157ThieveTrip.winCoins == 2160 && W157ThieveTrip.coinsPlanned == 2160 && W157ThieveTrip.capped == 0);
        check("small trips up to 2,200 are allowed", W157ThieveTrip.allow(t0 + 20, 30, 2500) && W157ThieveTrip.allow(t0 + 21, 10, 2500) && W157ThieveTrip.winCoins == 2200);
        check("a 300-coin guard trip is allowed at 2,200 spent (2,500 exactly)", W157ThieveTrip.allow(t0 + 22, 300, 2500) && W157ThieveTrip.winCoins == 2500);
        check("the trip that would pass the ceiling is refused and counted", !W157ThieveTrip.allow(t0 + 30, 30, 2500) && W157ThieveTrip.capped == 1 && W157ThieveTrip.winCoins == 2500 && W157ThieveTrip.coinsPlanned == 2500);
        check("still refused one ms before the hour", !W157ThieveTrip.allow(t0 + 3_599_999L, 180, 2500) && W157ThieveTrip.capped == 2);
        check("the window resets at 60 min", W157ThieveTrip.allow(t0 + 3_600_000L, 180, 2500) && W157ThieveTrip.winCoins == 180 && W157ThieveTrip.winStart == t0 + 3_600_000L && W157ThieveTrip.coinsPlanned == 2680);
        W157ThieveTrip.winCoins = 2201;
        check("a 300-coin guard trip is refused when 2,201 is spent", !W157ThieveTrip.allow(t0 + 3_600_001L, 300, 2500) && W157ThieveTrip.winCoins == 2201);
        check("a 180-coin warrior trip still fits at 2,201", W157ThieveTrip.allow(t0 + 3_600_002L, 180, 2500) && W157ThieveTrip.winCoins == 2381);
        int cap0 = W157ThieveTrip.capped; W157ThieveTrip.winStart = 0; W157ThieveTrip.winCoins = 0;
        check("coinsHour=0 refuses everything", !W157ThieveTrip.allow(t0, 30, 0) && !W157ThieveTrip.allow(t0 + 1, 180, 0) && W157ThieveTrip.capped == cap0 + 2 && W157ThieveTrip.winCoins == 0);
        check("a refused trip counts no trip", W157ThieveTrip.trips == 0 && W157ThieveTrip.picksPlanned == 0);
        W157ThieveTrip.winStart = 0; W157ThieveTrip.winCoins = 0; W157ThieveTrip.capped = 0; W157ThieveTrip.coinsPlanned = 0;

        // wiring, read from the source
        String sa = read(dir, "SmartAdventurers.java");
        check("SmartAdventurers names W157ThieveTrip on exactly one line", count(sa, "W157ThieveTrip.ON") == 1 && count(sa, "W157ThieveTrip.start(") == 1);
        String hook = "if (W157ThieveTrip.ON && job.hunt == null && errandFor == null && W157ThieveTrip.unit(job.task.key) > 0) { tripMax = W157ThieveTrip.start(p, job.task.key, tripMax); want = tripMax; }";
        int at = sa.indexOf(hook);
        check("the hook is one guarded statement", at > 0);
        check("the hook sits after the W43 stall line and before the Runner is made", at > sa.indexOf("tripMax = W43Thieve.trip(true, job.task.key, tripMax)") && at < sa.indexOf("AfkTasks.Runner r = new AfkTasks.Runner(p, job.task, !w5Power"));
        String me = read(dir, "W157ThieveTrip.java");
        check("one property decides ON; no RNG", count(me, "Boolean.getBoolean(\"bots.thieve.tripPicks\")") == 1 && !me.contains("RNG.") && !me.contains("new Random") && !me.contains("Math.random"));
        int al = me.indexOf("if (!allow(System.currentTimeMillis(), target)) return base;");
        check("start() asks the ceiling before the counters, the FIRST put and the fire line", al > 0 && al < me.indexOf("trips++; byRow[r]++;") && al < me.indexOf("FIRST.put(p,") && al < me.indexOf("System.out.println(fireLine("));
        check("the ceiling window is a fixed real hour", me.contains("if (now - winStart >= 3_600_000L) { winStart = now; winCoins = 0; }"));
        check("the timer starts only behind ON", me.indexOf("if (ON) {") > 0 && me.indexOf("if (ON) {") < me.indexOf("new java.util.Timer("));

        System.out.println("[TestW157ThieveTrip] " + pass + " passed, " + fail + " failed" + (on ? " (flag on)" : " (flag off)"));
        if (fail > 0) System.exit(1);
    }
}
