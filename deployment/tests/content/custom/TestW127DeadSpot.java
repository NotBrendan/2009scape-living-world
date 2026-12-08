package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w127 (-Dbots.jobs.dropNoRoute, -Dbots.nav.rescueTraps, both default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW127DeadSpot <addons-src>/content/custom
 * Run bare (flags off) and with both flags on. The pure rules (rule, trapAt, walkOutDue) are called; the hooks need a world,
 * so their wiring is read from the source: two guarded returns in SmartAdventurers.plannedTiles, one guarded line in
 * Watchdog.loopFound, and the guards make flags-off the old values.
 */
public final class TestW127DeadSpot {
    static int pass, fail;
    static final String LOOP_RESCUE = "loops++;\n        rescue(p, at, 5, null, false, false, \"loop: tile ";
    static void check(String what, boolean ok) { System.out.println("[TestW127DeadSpot] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sa = read(dir, "SmartAdventurers.java"), wd = read(dir, "Watchdog.java");
        boolean on = Boolean.getBoolean("bots.jobs.dropNoRoute"), traps = Boolean.getBoolean("bots.nav.rescueTraps");
        System.out.println("[TestW127DeadSpot] flags: dropNoRoute=" + on + " rescueTraps=" + traps);

        check("F1 ON follows its property (default off)", W127DeadSpot.ON == on);
        check("F2 TRAPS_ON follows its property (default off)", W127DeadSpot.TRAPS_ON == traps);
        check("F3 drop timeout 60 min unless set", W127DeadSpot.DROP_MS == Math.max(1L, Long.getLong("bots.jobs.dropNoRouteMin", 60L)) * 60_000L);
        check("F4 counters start at 0", W127DeadSpot.DROPPED.get() == 0 && W127DeadSpot.WALKED.get() == 0 && W127DeadSpot.KEPT_PASS.get() == 0);

        // ---------------------------------------------------------------- pure rule: no route
        check("R1 no route, mainland, no pass: drop", W127DeadSpot.rule(-1, false, 3087, 3218, 1, true) == 1);
        check("R2 a route (tiles > 0): keep", W127DeadSpot.rule(240, false, 3087, 3218, 1, true) == 0);
        check("R3 not known (-2): keep", W127DeadSpot.rule(-2, false, 3087, 3218, 1, true) == 0);
        check("R4 across the Shantay Pass (slayer9b off): kept", W127DeadSpot.rule(-1, true, 3052, 3218, 1, true) == 2);
        check("R5 essence mine 2911,4832 (off the grid): kept", W127DeadSpot.rule(-1, false, 4832, 3218, 1, true) == 3);
        check("R6 Yaks 2323,3790 on the grid: drop", W127DeadSpot.rule(-1, false, 3790, 3218, 1, true) == 1);
        check("R7 grid edge y 4159 drops, 4160 kept", W127DeadSpot.rule(-1, false, 4159, 3218, 1, true) == 1 && W127DeadSpot.rule(-1, false, 4160, 3218, 1, true) == 3);

        check("R8 start off the grid (Zanaris 2447,4429): kept", W127DeadSpot.rule(-1, false, 3087, 4429, 1, true) == 4);
        check("R9 start cut off (9 distinct no-route jobs): kept; 8: drop", W127DeadSpot.rule(-1, false, 3087, 3887, 9, true) == 4 && W127DeadSpot.rule(-1, false, 3087, 3887, 8, true) == 1);
        check("R11 a field start (8x8 cell, not a bank): kept", W127DeadSpot.rule(-1, false, 3305, 3545, 1, false) == 4);
        check("R10 dungeon start (y > 6400) is not off-grid", W127DeadSpot.rule(-1, false, 3087, 9740, 1, true) == 1);

        // ---------------------------------------------------------------- pure rule: rescue traps
        check("T1 the four audit tiles are traps 0-3", W127DeadSpot.trapAt(2838, 3549) == 0 && W127DeadSpot.trapAt(2924, 3217) == 1
                && W127DeadSpot.trapAt(2497, 3503) == 2 && W127DeadSpot.trapAt(2498, 3504) == 2 && W127DeadSpot.trapAt(3016, 9740) == 3);
        check("T2 within 2 tiles counts, 3 does not", W127DeadSpot.trapAt(2840, 3551) == 0 && W127DeadSpot.trapAt(2841, 3549) == -1);
        check("T3 elsewhere: none", W127DeadSpot.trapAt(3222, 3218) == -1 && W127DeadSpot.trapAt(2509, 3087) == -1);
        check("T4 one waypoint per trap; the mine one climbs to the ladder top 3017,3339", W127DeadSpot.TRAP_OUT.length == W127DeadSpot.TRAP_BOX.length
                && W127DeadSpot.TRAP_OUT[3][0] == 3017 && W127DeadSpot.TRAP_OUT[3][1] == 3339 && W127DeadSpot.TRAP_OUT[3][3] == 1);
        boolean outsOk = true;
        for (int i = 0; i < 3; i++) outsOk &= W127DeadSpot.TRAP_OUT[i][3] == 0 && W127DeadSpot.trapAt(W127DeadSpot.TRAP_OUT[i][0], W127DeadSpot.TRAP_OUT[i][1]) == -1;
        check("T5 surface waypoints are walks, outside every trap box", outsOk);
        check("T6 walk-out due: first time, and after 15 min, not before", W127DeadSpot.walkOutDue(null, 1000L)
                && W127DeadSpot.walkOutDue(0L, 15 * 60_000L) && !W127DeadSpot.walkOutDue(0L, 15 * 60_000L - 1));

        check("S1 seed: planned at DEAD_TILES = dropped", W127DeadSpot.seedDropped(W127DeadSpot.DEAD_TILES, 0L, 1000L));
        check("S2 seed: live stuckLegs entry = dropped; expired or a route = not", W127DeadSpot.seedDropped(-1, 2000L, 1000L)
                && !W127DeadSpot.seedDropped(-1, 1000L, 1000L) && !W127DeadSpot.seedDropped(240, 0L, 1000L) && !W127DeadSpot.seedDropped(-1, 0L, 1000L));
        check("S3 seedSkip(): no bot or job = false", !W127DeadSpot.seedSkip(null, null, null));

        // ---------------------------------------------------------------- glue with the flags as given
        check("G1 planned(): a route is never changed", W127DeadSpot.planned(null, "x", null, null, null, 240) == 240);
        check("G2 planned(): flag off or no bot = tiles unchanged", W127DeadSpot.planned(null, "Ogres", null, null, null, -1) == -1);
        check("G3 walkOut(): no player = false", !W127DeadSpot.walkOut(null, null));
        check("G4 hour line names both flags", W127DeadSpot.hourLine().startsWith("[DeadSpot] hour: dropped 0") && W127DeadSpot.hourLine().contains("dropNoRoute " + on));

        // ---------------------------------------------------------------- wiring (source)
        check("W1 plannedTiles cache hit guarded by ON", count(sa, "return W127DeadSpot.ON ? W127DeadSpot.planned(bot, job, from, null, to, c[1]) : c[1];") == 1);
        check("W2 plannedTiles fresh plan guarded by ON", count(sa, "return W127DeadSpot.ON ? W127DeadSpot.planned(bot, job, from, start, to, tiles) : tiles;") == 1);
        check("W3 no other W127 call in SmartAdventurers", count(sa, "W127DeadSpot.") == 5);
        check("W6 seeded-hunt return: one guarded clause, Seed worlds only", count(sa, "Gates.canEnter(bot, j.hunt.spot) && !(Seed.ON && W127DeadSpot.seedSkip(this, bot, j))) return j;") == 1);
        check("W4 Watchdog.loopFound: one guarded line before the loop rescue", count(wd, "if (W127DeadSpot.TRAPS_ON && W127DeadSpot.walkOut(p, at)) return; // w127") == 1
                && count(wd, "W127DeadSpot.") == 2 && wd.indexOf("W127DeadSpot.walkOut(p, at)) return;") < wd.indexOf(LOOP_RESCUE)
                && wd.indexOf(LOOP_RESCUE) - wd.indexOf("W127DeadSpot.walkOut(p, at)) return;") < 200);
        check("W5 the [Jobs] line is unchanged", count(sa, "\": kept on its straight distance\") + \" when chosen from \" + o); }") == 1);

        System.out.println("[TestW127DeadSpot] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
