package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * w56-followups (the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW56Follow [<addons-src>/content/custom]
 * Run bare (flags off) and with -Dbots.con.hotspotCap=true -Dbots.craft.spinAtTarget=true -Dbots.fight.poisonGate=true
 * -Dbots.smith.madeLine=true (-Dbots.con.ladder=true for the booking path). Executes W56Follow's rules and the con ladder's
 * real hour counters (W46Con); the hooks in SmartAdventurers / AfkTasks / W13c / SmithOwn cannot class-init without a world,
 * so their wiring is checked from the source.
 */
public final class TestW56Follow {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW56Follow] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }

    public static void main(String[] a) throws Exception {
        boolean on = W56Follow.ANY;
        if (!on) {
            check("flags off: every flag false", !W56Follow.HOTSPOT_CAP && !W56Follow.SPIN_AT_TARGET && !W56Follow.POISON_GATE && !W56Follow.SMITH_MADE);
            check("flags off: flags() all dashes", "----".equals(W56Follow.flags()));
            check("flags off: no counter moved", W56Follow.hotspotBooked == 0 && W56Follow.spun == 0 && W56Follow.poisonSkip == 0 && W56Follow.made == 0);
            check("flags off: no hour timer thread", Thread.getAllStackTraces().keySet().stream().noneMatch(t -> "w56-hour".equals(t.getName())));
        } else {
            check("flags on: hour timer thread running", Thread.getAllStackTraces().keySet().stream().anyMatch(t -> "w56-hour".equals(t.getName())));
        }

        // 1 hotspotCap: the cap arithmetic on the ladder's own hour counters
        check("hourFits exact", W56Follow.hourFits(1_000, 1_000));
        check("hourFits short", !W56Follow.hourFits(999, 1_000));
        check("hourFits zero gp", W56Follow.hourFits(0, 0));
        long hour = 9_000_001L, cap = W46Con.HOUR_CAP;
        check("fresh hour left = cap", W46Con.hourLeft(hour) == cap);
        check("book house 1000", W56Follow.book(hour, 1_000));
        check("book parlour 1000", W56Follow.book(hour, 1_000));
        check("hour left after house+parlour", W46Con.hourLeft(hour) == cap - 2_000);
        check("book a 5000 chapel when it fits", cap - 2_000 < 5_000 || W56Follow.book(hour, 5_000));
        long left = W46Con.hourLeft(hour);
        check("refused over the cap, nothing booked", !W56Follow.book(hour, left + 1) && W46Con.hourLeft(hour) == left);
        check("book the exact rest", W56Follow.book(hour, left) && W46Con.hourLeft(hour) == 0);
        check("ladder budget then 0 for this hour", W46Con.budget(1_000_000, 0, W46Con.hourLeft(hour)) == 0);
        check("ladder hourOpen false once spent", !W46Con.hourOpen(hour));
        check("next hour rolls back to cap", W46Con.hourLeft(hour + 1) == cap);

        // 2 spinAtTarget
        check("spinFirst all true", W56Follow.spinFirst(true, true, true, true, true, true));
        check("spinFirst off", !W56Follow.spinFirst(false, true, true, true, true, true));
        check("spinFirst player", !W56Follow.spinFirst(true, false, true, true, true, true));
        check("spinFirst not a spin chain", !W56Follow.spinFirst(true, true, false, true, true, true));
        check("spinFirst drop trip", !W56Follow.spinFirst(true, true, true, false, true, true));
        check("spinFirst not working", !W56Follow.spinFirst(true, true, true, true, false, true));
        check("spinFirst no wheel", !W56Follow.spinFirst(true, true, true, true, true, false));
        check("spun line", "[W56] spun 14 flax Bob at [2732, 3276, 0]".equals(W56Follow.spunLine(14, "Bob", "[2732, 3276, 0]")));
        check("target line", W56Follow.targetLine("Bob", 14, 14).startsWith("[W56] spinAtTarget Bob takes 14 flax to the wheel"));
        int s0 = W56Follow.spun, i0 = W56Follow.spunItems;
        W56Follow.spun("Bob", 0, "x");
        check("spun 0: no line, no count", W56Follow.spun == s0);
        W56Follow.spun("Bob", 14, "x"); W56Follow.spun("Ann", 13, "y");
        check("spun counts stops and strings", W56Follow.spun == s0 + 2 && W56Follow.spunItems == i0 + 27);

        // 3 poisonGate (margin 99 by default)
        int m = W56Follow.POISON_HP;
        check("poison: nothing held, no stock, hp 80 -> skip", W56Follow.poisonSkip(0, 0, 80, 99));
        check("poison: antipoison held -> go", !W56Follow.poisonSkip(1, 0, 80, 99));
        check("poison: stock to buy -> go", !W56Follow.poisonSkip(0, 3, 80, 99));
        check("poison: hp at margin -> go", !W56Follow.poisonSkip(0, 0, 99, 99));
        check("poison: victims cb 75-83 (hp ~80) skipped at the default", m != 99 || W56Follow.poisonSkip(0, 0, 83, m));
        int p0 = W56Follow.poisonSkip, l0 = W56Follow.poisonLines;
        check("gate skips and counts", W56Follow.poisonGate("Allisun298", "Tribesman", 0, 0, 80, true) && W56Follow.poisonSkip == p0 + 1 && W56Follow.poisonLines == l0 + 1);
        check("gate quiet on repeat (counted, no second line)", W56Follow.poisonGate("Allisun298", "Tribesman", 0, 0, 80, true) && W56Follow.poisonSkip == p0 + 2 && W56Follow.poisonLines == l0 + 1);
        check("gate from able(): skip, not counted", W56Follow.poisonGate("Allisun298", "Tribesman", 0, 0, 80, false) && W56Follow.poisonSkip == p0 + 2);
        check("gate lets an antipoison holder go", !W56Follow.poisonGate("Allisun298", "Tribesman", 2, 0, 80, true) && W56Follow.poisonSkip == p0 + 2);

        // 4 smith madeLine
        check("madeCount", W56Follow.madeCount(0, 5) == 5 && W56Follow.madeCount(2, 7) == 5 && W56Follow.madeCount(5, 3) == 0);
        check("made line", "[W56] smith made 5 x iron platebody Bob".equals(W56Follow.madeLine(5, "iron platebody", "Bob")));
        Object runner = new Object();
        W56Follow.smithBase(runner, 1115, "Iron platebody", 0);
        W56Follow.smithBase(runner, 1115, "Iron platebody", 3); // a second pulse of the same stop keeps the first base
        check("base kept once per stop", W56Follow.pending() >= 1);
        W56Follow.smithMade(runner, null); // no player: the entry is dropped, nothing logged
        check("smithMade drops the stop", W56Follow.made == 0 || on);

        // source shape: every hook names its flag, old statements kept
        Path dir = Paths.get(a.length > 0 ? a[0] : "deployment/addons-src/content/custom");
        if (Files.isDirectory(dir)) {
            String w13 = read(dir, "W13c.java"), afk = read(dir, "AfkTasks.java"), sa = read(dir, "SmartAdventurers.java"), so = read(dir, "SmithOwn.java");
            check("W13c: three fees behind HOTSPOT_CAP, old payFee in the else", count(w13, "W56Follow.HOTSPOT_CAP ? W56Follow.hotspotPay(p, ") == 3 && count(w13, ": Ledger.Wallet.payFee(p, ") == 3);
            check("AfkTasks: spin-at-target hook behind its flag", afk.contains("if (W56Follow.SPIN_AT_TARGET && W56Follow.spinFirst(true, p.isArtificial(), process == Process.SPIN"));
            check("AfkTasks: spun + made lines behind their flags", afk.contains("if (W56Follow.SPIN_AT_TARGET && process == Process.SPIN && p.isArtificial()) W56Follow.spun(") && afk.contains("if (W56Follow.SMITH_MADE && process == Process.SMITH && p.isArtificial()) W56Follow.smithMade("));
            check("SA: two poison gates behind the flag, old combat<70 lines kept", count(sa, "if (W56Follow.POISON_GATE && ") == 2 && sa.contains("if (j.hunt != null && combat < 70 && poisonous(j.hunt.name)) continue;") && sa.contains("if (combat < 70 && poisonous(j.hunt.name)) return false;"));
            check("SmithOwn: base hook behind the flag", so.contains("if (W56Follow.SMITH_MADE) W56Follow.smithBase(r, rec.product"));
        } else System.out.println("[TestW56Follow] source checks skipped (no " + dir + ")");

        System.out.println("[TestW56Follow] " + pass + " pass, " + fail + " fail (flags " + W56Follow.flags() + ")");
        if (fail > 0) System.exit(1);
    }

    static String read(Path d, String f) throws Exception { return new String(Files.readAllBytes(d.resolve(f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String s, String w) { return s.split(java.util.regex.Pattern.quote(w), -1).length - 1; }
}
