package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w180-fulltrip (the test notes): -Dbots.fight.fullTrip, default off. Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW180FullTrip <addons-src>/content/custom
 * The pure rules of W180FullTrip are called; the SmartAdventurers wiring is read from the source (it cannot class-init
 * outside a world), including that the one hook sits behind the flag and only on fight trips.
 */
public final class TestW180FullTrip {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW180FullTrip] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sa = read(dir, "SmartAdventurers.java"), w = read(dir, "W180FullTrip.java");
        boolean on = Boolean.getBoolean("bots.fight.fullTrip");
        System.out.println("[TestW180FullTrip] flags: fullTrip=" + on);

        // ---------------------------------------------------------------- flag and defaults
        check("F1 the constant follows its property (default off)", W180FullTrip.ON == on && "bots.fight.fullTrip".equals(W180FullTrip.FLAG));
        check("F2 default loot floor 36", System.getProperty("bots.fight.fullTrip.loot") != null || W180FullTrip.LOOT == 36);

        // ---------------------------------------------------------------- the stop formula (same as the runner's)
        check("S1 stopFor(0, 56) = 14 (the old loot target)", W180FullTrip.stopFor(0, 56) == 14);
        check("S2 stopFor(36, 56) = 36", W180FullTrip.stopFor(36, 56) == 36);
        check("S3 stopFor(100, 56) = 56 (tripMax caps)", W180FullTrip.stopFor(100, 56) == 56);
        check("S4 stopFor(0, 10) = 10 (short-trip knob)", W180FullTrip.stopFor(0, 10) == 10);

        // ---------------------------------------------------------------- the gate
        int L = W180FullTrip.LOOT;
        check("G1 on, fight, food, full HP: want 0 -> loot floor", W180FullTrip.want(true, true, false, false, 5, 60, 60, 0, 56) == Math.min(56, L));
        check("G2 off: want unchanged", W180FullTrip.want(false, true, false, false, 5, 60, 60, 0, 56) == 0);
        check("G3 no food in pack (w124 foodPick's case): unchanged, why=1", W180FullTrip.want(true, true, false, false, 0, 60, 60, 0, 56) == 0
                && W180FullTrip.why(true, true, false, false, 0, 60, 60, 0, 56) == 1);
        check("G4 HP under half: unchanged, why=2", W180FullTrip.want(true, true, false, false, 5, 29, 60, 0, 56) == 0
                && W180FullTrip.why(true, true, false, false, 5, 29, 60, 0, 56) == 2);
        check("G5 HP exactly half: extended", W180FullTrip.want(true, true, false, false, 5, 30, 60, 0, 56) == Math.min(56, L));
        check("G6 errand: unchanged", W180FullTrip.want(true, true, true, false, 5, 60, 60, 7, 7) == 7);
        check("G7 chain: unchanged", W180FullTrip.want(true, true, false, true, 5, 60, 60, 0, 56) == 0);
        check("G8 market want above the floor kept (max)", W180FullTrip.want(true, true, false, false, 5, 60, 60, 50, 56) == 50
                && W180FullTrip.why(true, true, false, false, 5, 60, 60, 50, 56) == 3);
        check("G9 tripMax knob under the floor caps it", W180FullTrip.want(true, true, false, false, 5, 60, 60, 0, 20) == 20);
        check("G10 extended stop is above the old one", W180FullTrip.why(true, true, false, false, 5, 60, 60, 0, 56) == 0
                && W180FullTrip.stopFor(W180FullTrip.want(true, true, false, false, 5, 60, 60, 0, 56), 56) > W180FullTrip.stopFor(0, 56));
        check("C1 coin job (thieving, want 0) with the flag on: not a fight trip, want 0, stop stays 14",
                W180FullTrip.want(true, false, false, false, 5, 60, 60, 0, 56) == 0 && W180FullTrip.why(true, false, false, false, 5, 60, 60, 0, 56) == 4
                        && W180FullTrip.stopFor(W180FullTrip.want(true, false, false, false, 5, 60, 60, 0, 56), 56) == 14);

        // ---------------------------------------------------------------- lines
        String kl = W180FullTrip.keptLine("Bot1", 14, 36, 4, 50, 60, 15, 8.26);
        check("L1 kept line matches the F-check regex", kl.matches("^\\[W180\\] fullTrip \\S+ kept fighting: .+ \\(loot \\d+, min [0-9.]+\\)$") && kl.contains("min 8.3"));
        check("L2 hourly line starts [W180] on=[fullTrip]", W180FullTrip.line().startsWith("[W180] on=[fullTrip] starts="));

        // ---------------------------------------------------------------- wiring (source)
        String hook = "if (W180FullTrip.ON && errandFor == null && job.chain == 0 && (job.hunt != null || job.task.kind == AfkTasks.Kind.FIGHT)) want = W180FullTrip.trip(p, want, tripMax);";
        check("W1 exactly one W180FullTrip hook in SmartAdventurers, flag first, fight trips only", count(sa, "W180FullTrip.") == 2 && count(sa, hook) == 1);
        int ih = sa.indexOf(hook), iw44 = sa.indexOf("want = W44Fish.trip(true, true, want, W44Fish.TRIP);"), ir = sa.indexOf("AfkTasks.Runner r = new AfkTasks.Runner(p, job.task, !w5Power");
        check("W2 the hook sits after the W44 trip line and before the runner is made", iw44 > 0 && ih > iw44 && ir > ih);
        check("W3 the runner's stop formula is unchanged", sa.contains("Math.min(tripMax, Math.max(Math.min(14, tripMax), want)), buries, true);"));
        check("W4 no RNG in W180FullTrip", !w.contains("RNG.next") && !w.contains("Random(") && !w.contains("ThreadLocalRandom") && !w.contains("Math.random"));

        System.out.println("[TestW180FullTrip] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
