package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w126 (-Dbots.boat.direct, default off; the test notes section 5). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW126Boat <addons-src>/content/custom
 * Units 1-12 call the pure rules (W126Boat.direct / grace). W1-W4 read the AfkTasks wiring from the source: both boat
 * failure paths are guarded by W126Boat.ON, so flag off runs today's boatFallback unchanged. Run bare and with
 * -Dbots.boat.direct=true (F0 checks W126Boat.ON follows the property).
 */
public final class TestW126Boat {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW126Boat] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    /** The rule with the fare fixed at 30 and the reach at W126Boat.REACH. */
    static boolean d(boolean on, boolean bot, boolean landed, long spent, boolean used, int z, boolean out, boolean onK, double dist, int coins, boolean locked, boolean rum) {
        return W126Boat.direct(on, bot, landed, spent, used, z, out, onK, dist, W126Boat.REACH, coins, 30, locked, rum);
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean on = Boolean.getBoolean("bots.boat.direct");
        int R = W126Boat.REACH;
        check("F0 W126Boat.ON follows -Dbots.boat.direct (" + on + ")", W126Boat.ON == on);
        check("F0 REACH default 6, GRACE 20", (System.getProperty("bots.boat.direct.reach") != null || R == 6) && W126Boat.GRACE == 20);
        // 1
        check("1 flag off: direct false", !d(false, true, false, 0, false, 0, true, false, 2, 100, false, false));
        check("1 flag off: grace false", !W126Boat.grace(false, false, 30, false));
        // 2
        check("2 all good outbound: direct true", d(true, true, false, 0, false, 0, true, false, 2, 100, false, false));
        check("2b all good inbound (on Karamja): direct true", d(true, true, false, 0, false, 0, false, true, 2, 100, false, false));
        // 3
        check("3 real player: false", !d(true, false, false, 0, false, 0, true, false, 2, 100, false, false));
        // 4
        check("4 already landed: false", !d(true, true, true, 0, false, 0, true, false, 2, 100, false, false));
        check("4 already landed: grace false", !W126Boat.grace(true, true, 30, false));
        // 5
        check("5 spent > 0: direct false", !d(true, true, false, 30, false, 0, true, false, 2, 100, false, false));
        check("5 spent > 0: grace true", W126Boat.grace(true, false, 30, false));
        check("5 spent > 0, graced: grace false", !W126Boat.grace(true, false, 30, true));
        check("5 spent 0: grace false", !W126Boat.grace(true, false, 0, false));
        // 6
        check("6 used (second failure on the boat): false", !d(true, true, false, 0, true, 0, true, false, 2, 100, false, false));
        // 7
        check("7 z = 1: false", !d(true, true, false, 0, false, 1, true, false, 2, 100, false, false));
        // 8
        check("8 outbound already on Karamja: false", !d(true, true, false, 0, false, 0, true, true, 2, 100, false, false));
        check("8 inbound off Karamja: false", !d(true, true, false, 0, false, 0, false, false, 2, 100, false, false));
        // 9
        check("9 distance REACH + 1: false", !d(true, true, false, 0, false, 0, true, false, R + 1, 100, false, false));
        check("9 distance exactly REACH: true", d(true, true, false, 0, false, 0, true, false, R, 100, false, false));
        // 10
        check("10 pack coins 29: false", !d(true, true, false, 0, false, 0, true, false, 2, 29, false, false));
        check("10 pack coins 30: true", d(true, true, false, 0, false, 0, true, false, 2, 30, false, false));
        // 11
        check("11 movement locked: false", !d(true, true, false, 0, false, 0, true, false, 2, 100, true, false));
        // 12
        check("12 rum inbound: false", !d(true, true, false, 0, false, 0, false, true, 2, 100, false, true));
        check("12 rum outbound: true", d(true, true, false, 0, false, 0, true, false, 2, 100, false, true));
        // wiring (source)
        String a = new String(Files.readAllBytes(Paths.get(dir, "AfkTasks.java")), StandardCharsets.UTF_8).replace("\r\n", "\n");
        check("W1 timeout path guarded", a.contains("if (!(W126Boat.ON && w126(b, \"not across after 60 s\"))) boatFallback(\"not across after 60 s\"); return true; }"));
        check("W2 failed-step path guarded", a.contains("if (!(W126Boat.ON && w126(b, st.name))) boatFallback(st.name + \": \" + st.failure); return true; }"));
        check("W3 w126 called only behind W126Boat.ON", count(a, "w126(b, ") == 2 && count(a, "W126Boat.ON && w126(b, ") == 2);
        check("W4 direct boarding sails both ways", a.contains("Ships.PORT_SARIM_TO_KARAMAJA") && a.contains("Ships.KARAMJAMA_TO_PORT_SARIM") && a.contains("boards direct ("));
        System.out.println("[TestW126Boat] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
