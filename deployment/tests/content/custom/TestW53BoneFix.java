package content.custom;

import core.game.node.entity.player.Player;
import core.game.node.entity.player.info.PlayerDetails;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * w53 (-Dbots.con.boneFix, default off; the test notes): W46Hooks.plan's busy gate now also holds a bot on a bone run.
 * Executes the real W46Hooks.plan on a headless Brain + Player (bots.plankTypes set by the test before any class reads it):
 * a bone-only bot passes the gate with the flag off (old behaviour pinned: the ladder turn is counted, w46Count 1) and is held
 * with it on (w46Count 0, one "[W53] boneFix" line). The other arm runs in a child JVM, so one run checks both settings.
 *   java -cp "out;server.jar" content.custom.TestW53BoneFix [addons-src/content/custom]
 * Prints PASS/FAIL lines and "[TestW53BoneFix] DONE n pass, m fail"; exit 1 on any fail.
 */
public final class TestW53BoneFix {
    static int pass, fail;
    static void check(String what, boolean ok) { if (ok) pass++; else fail++; System.out.println("[TestW53BoneFix] " + (ok ? "PASS " : "FAIL ") + what); }

    /** One trip end through the real W46Hooks.plan; returns {plan result 0/1, w46Count, fires delta}. */
    static long[] trip(Player p, int bone, int mill) {
        SmartAdventurers.Brain b = new SmartAdventurers.Brain();
        b.bone = bone; b.mill = mill; b.w46Next = Long.MAX_VALUE; // a counted turn stops at "now < w46Next": no run, no engine calls
        int f0 = W53BoneFix.FIRES;
        boolean r = W46Hooks.plan(b, p, 1000L);
        return new long[]{r ? 1 : 0, b.w46Count, W53BoneFix.FIRES - f0};
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("bots.plankTypes", "true"); // W46Hooks.plan returns at once without it (nails and plank levels are that flag's)
        final boolean on = Boolean.getBoolean("bots.con.boneFix");
        final String arm = on ? "on" : "off";
        check(arm + ": ON=" + W53BoneFix.ON + " matches -Dbots.con.boneFix, FIRES 0", W53BoneFix.ON == on && W53BoneFix.FIRES == 0);
        check(arm + ": W7cSkills.PLANK_TYPES set for the test", W7cSkills.PLANK_TYPES);

        // pure hook
        check(arm + ": hold(0) is false and counts nothing", !W53BoneFix.hold(0, null) && W53BoneFix.FIRES == 0);
        check(arm + ": hold(1) is true, counts one, logs", W53BoneFix.hold(1, null) && W53BoneFix.FIRES == 1);

        Player p = new Player(new PlayerDetails("w53bone"));
        long[] idle = trip(p, 0, 0), bone = trip(p, 1, 0), mill = trip(p, 0, 1);
        check(arm + ": control, no errand: gate passed, turn counted (count " + idle[1] + ", fires " + idle[2] + ")", idle[0] == 0 && idle[1] == 1 && idle[2] == 0);
        check(arm + ": plank run (mill) held by the old clause in both arms (count " + mill[1] + ", fires " + mill[2] + ")", mill[0] == 0 && mill[1] == 0 && mill[2] == 0);
        if (on) check("on: bone run held by the fix (count " + bone[1] + ", fires " + bone[2] + ")", bone[0] == 0 && bone[1] == 0 && bone[2] == 1);
        else check("off: bone run passes the gate as before (old behaviour pinned: count " + bone[1] + ", fires " + bone[2] + ")", bone[0] == 0 && bone[1] == 1 && bone[2] == 0);

        // source shape: the hook sits after the old clauses, flag first
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        String w46 = new String(Files.readAllBytes(Paths.get(dir, "W46Hooks.java")), StandardCharsets.UTF_8);
        check(arm + ": W46Hooks.plan hook line", w46.contains("if (b.shopAt != null || b.mill != 0 || b.w46Trip > now || W53BoneFix.ON && W53BoneFix.hold(b.bone, bot)) return false;"));

        // the other arm in a child JVM
        if (System.getProperty("w53.child") == null) {
            String jvm = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
            java.util.List<String> cmd = new java.util.ArrayList<>(java.util.List.of(jvm, "-Dw53.child=1", "-Dbots.con.boneFix=" + !on, "-cp", System.getProperty("java.class.path"), TestW53BoneFix.class.getName()));
            for (String a : args) cmd.add(a);
            int rc = new ProcessBuilder(cmd).inheritIO().start().waitFor();
            check(arm + ": child arm -Dbots.con.boneFix=" + !on + " exit " + rc, rc == 0);
        }

        System.out.println("[TestW53BoneFix] DONE " + arm + " " + pass + " pass, " + fail + " fail");
        System.exit(fail > 0 ? 1 : 0);
    }
}
