package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w174 (-Dbots.slayer.masterFloor, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW174SlayerFloor <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.slayer.masterFloor=true. Pure rules (W174SlayerFloor) are called; the Slayer.errand
 * wiring is read from the source (errand() needs a world).
 */
public final class TestW174SlayerFloor {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW174SlayerFloor] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String s = read(dir, "Slayer.java").replace("\r\n", "\n"), w = read(dir, "W174SlayerFloor.java").replace("\r\n", "\n");
        boolean on = Boolean.getBoolean("bots.slayer.masterFloor");
        System.out.println("[TestW174SlayerFloor] flag: masterFloor=" + on);

        check("F1 ON follows its property (default off)", W174SlayerFloor.ON == on);
        check("F2 counters start at 0", W174SlayerFloor.FLOORS.get() == 0 && W174SlayerFloor.HOUR_FLOORS.get() == 0);

        // ---------------------------------------------------------------- pure rules
        check("R1 Vannaka requirement met -> Vannaka (over Mazchna)", W174SlayerFloor.floor(true, true) == W174SlayerFloor.VANNAKA && W174SlayerFloor.floor(true, false) == W174SlayerFloor.VANNAKA);
        check("R2 no Vannaka, Mazchna usable -> Mazchna", W174SlayerFloor.floor(false, true) == W174SlayerFloor.MAZCHNA);
        check("R3 neither -> Turael (no requirement)", W174SlayerFloor.floor(false, false) == W174SlayerFloor.TURAEL);
        check("R4 master() maps every rung, never null", W174SlayerFloor.master(0) != null && W174SlayerFloor.master(1) != null && W174SlayerFloor.master(2) != null
                && W174SlayerFloor.master(W174SlayerFloor.VANNAKA) == content.global.skill.slayer.Master.VANNAKA && W174SlayerFloor.master(W174SlayerFloor.TURAEL) == content.global.skill.slayer.Master.TURAEL);
        Pattern rx = Pattern.compile("^\\[W174\\] floor .+ -> (Turael|Mazchna|Vannaka) \\(combat \\d+, was none\\)$");
        String l = W174SlayerFloor.line("Bot7", W174SlayerFloor.VANNAKA, 113);
        check("R5 floor line matches the judge regex: " + l, l.equals("[W174] floor Bot7 -> Vannaka (combat 113, was none)") && rx.matcher(l).matches() && rx.matcher(W174SlayerFloor.line("A b", 0, 108)).matches());
        long t0 = 500L * 3_600_000L + 7;
        check("R6 first roll only opens the book; same hour no roll; next hour rolls", !W174SlayerFloor.roll(t0) && !W174SlayerFloor.roll(t0 + 1_000) && W174SlayerFloor.roll(t0 + 3_600_000L));
        check("R7 hourly line", W174SlayerFloor.hourlyLine(500, 3, 9, 1, 0, 2).equals("[W174] hourly hour=500 floors=3 total=9 turael=1 mazchna=0 vannaka=2"));
        check("R8 floor() and pick() draw no RNG", !w.contains("RNG.") && !w.contains("Random"));

        // ---------------------------------------------------------------- wiring (source)
        String hook = "if (to == null && Boolean.getBoolean(\"bots.slayer.masterFloor\")) to = W174SlayerFloor.pick(b);";
        int hk = s.indexOf(hook), cm = s.indexOf("Master to = VANNAKA ? chooseMaster(b) : Master.TURAEL;"), nul = s.indexOf("if (to == null) { s.nextErrand = now + ERRAND_COOL_MS;");
        check("W1 one hook, flag tested after the null test (off: W174 never initialised)", count(s, hook) == 1 && count(s, "W174SlayerFloor") == 1);
        check("W2 hook sits between chooseMaster and the no-master cool-down", cm > 0 && hk > cm && nul > hk && nul - hk < 260);
        int line = s.substring(0, Math.max(0, hk)).split("\n", -1).length;
        check("W3 hook outside skill track w150's L700-790 (line " + line + ")", line > 790);
        check("W4 the no-master line is unchanged", count(s, "skipped(bot, \"no master for combat \" + bot.getProperties().getCurrentCombatLevel());") == 1);

        System.out.println("[TestW174SlayerFloor] " + (fail == 0 ? "ALL PASS" : "FAILURES") + " pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
