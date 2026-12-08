package content.custom;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * w80 (the test notes): -Dbots.jobLevelFloor carries -Dbots.hunt.reachGate (W69Gate.REACH), unless
 * -Dbots.jobLevelFloor.reach=false. The q104 stucks of the floor's ON arms were the ungated "hunt Lev at the levs" trip
 * (Lev listed 24, fights as a Werewolf 88; Canifis is cut off from the GE by the Salve: p38-navport, both ways); no Lev picker
 * ever printed a "[W50] levelFloor" line, so a fix inside the floor's own factor would not reach them: the floor turns the gate on.
 * Plain java, no world. Run bare (flags off: REACH is the reachGate flag alone, as train-94), with -Dbots.jobLevelFloor=true,
 * and with -Dbots.jobLevelFloor=true -Dbots.hunt.reachGate=true: all PASS.
 *   java -cp "out;server.jar" content.custom.TestW80FloorReach [addons custom dir]
 */
public final class TestW80FloorReach {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW80FloorReach] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }

    static final int LEV_LISTED = 24, LEV_REAL = 88;
    static final long FARE = 180, RES = 200;

    public static void main(String[] a) throws Exception {
        try { run(a.length > 0 ? a[0] : "deployment/addons-src/content/custom"); } catch (Throwable ex) { fail++; System.out.println("[TestW80FloorReach] FAIL error " + ex); }
        System.out.println("[TestW80FloorReach] DONE " + pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }

    static void run(String dir) throws Exception {
        boolean reachP = Boolean.getBoolean("bots.hunt.reachGate"), floorP = Boolean.getBoolean("bots.jobLevelFloor");
        String floorReachP = System.getProperty("bots.jobLevelFloor.reach");

        // ---- the pure rule
        check("reachOn: both off = off (train-94)", !W69Gate.reachOn(false, false, null) && !W69Gate.reachOn(false, false, "true") && !W69Gate.reachOn(false, false, "false"));
        check("reachOn: reachGate alone = on, whatever the floor's sub-flag", W69Gate.reachOn(true, false, null) && W69Gate.reachOn(true, false, "false") && W69Gate.reachOn(true, true, "false"));
        check("reachOn: jobLevelFloor alone carries the gate", W69Gate.reachOn(false, true, null) && W69Gate.reachOn(false, true, "true") && W69Gate.reachOn(false, true, ""));
        check("reachOn: jobLevelFloor with .reach=false does not", !W69Gate.reachOn(false, true, "false"));

        // ---- the loaded flags
        check("REACH as loaded = reachOn(props) (reachGate " + reachP + ", floor " + floorP + ", .reach " + floorReachP + ")", W69Gate.REACH == W69Gate.reachOn(reachP, floorP, floorReachP));
        if (!floorP) check("floor off: REACH is bots.hunt.reachGate alone (identical to train-94)", W69Gate.REACH == reachP);
        if (floorP && !"false".equals(floorReachP)) check("floor on: the gate is on", W69Gate.REACH && W50Look.LEVEL_FLOOR);
        if (!reachP && !floorP) check("flags off: gate off, no counter moved", !W69Gate.REACH && W69Gate.reachSkip == 0 && W69Gate.raised == 0 && W69Gate.QUIET.isEmpty());

        // ---- what the floor's ON arm now gets: the q104 Lev pickers (combat 51-68, 135-560 gp, home on the GE side)
        boolean lev = true;
        for (int cb = 3; cb <= 99; cb++) for (long gp : new long[]{0, 180, 350, 560, 1_000_000})
            if (W69Gate.reachWhy(W69Gate.REACH, true, false, gp, FARE, RES, LEV_LISTED, LEV_REAL, cb, 99, 12) == null) lev = false;
        if (W69Gate.REACH) check("gate on: no bot under combat 100 is offered Lev, any purse", lev);
        else check("gate off: Lev still offered as train-94 (combat 51, 350 gp)", W69Gate.reachWhy(false, true, false, 350, FARE, RES, LEV_LISTED, LEV_REAL, 51, 1, 12) == null);
        boolean salve = true;
        for (int cb = 3; cb <= 99; cb++) for (long gp = 0; gp < 560; gp += 20)
            if (W69Gate.reachWhy(W69Gate.REACH, true, false, gp, FARE, RES, 42, 42, cb, 99, 12) == null) salve = false;
        if (W69Gate.REACH) check("gate on: no hunt across the Salve without 2 fares + reserve (560)", salve);
        // the floor itself is unchanged: Lev (24) never floored, the low hunts are (combat 60+, not broke, not exempt)
        boolean floor = true;
        for (int cb = 3; cb <= 126; cb++) {
            if (W50Look.levelFloor(true, LEV_LISTED, cb, false, false) != 1.0) floor = false;
            if (W50Look.levelFloor(true, 2, cb, false, false) != (cb >= 60 ? W50Look.FLOOR_X : 1.0)) floor = false;
            if (W50Look.levelFloor(true, 2, cb, true, false) != 1.0 || W50Look.levelFloor(true, 2, cb, false, true) != 1.0 || W50Look.levelFloor(false, 2, cb, false, false) != 1.0) floor = false;
        }
        check("levelFloor factor unchanged (x0.15 under level 15 for combat 60+, not broke/exempt; off x1.0)", floor);

        // ---- the wiring: both chooseJob filters and HuntMap's real-level rating key on W69Gate.REACH, so the floor reaches every bot
        java.nio.file.Path sa = Paths.get(dir, "SmartAdventurers.java"), hm = Paths.get(dir, "HuntMap.java"), gt = Paths.get(dir, "W69Gate.java");
        if (Files.exists(sa) && Files.exists(hm) && Files.exists(gt)) {
            String s = new String(Files.readAllBytes(sa), "UTF-8"), h = new String(Files.readAllBytes(hm), "UTF-8"), g = new String(Files.readAllBytes(gt), "UTF-8");
            check("source: chooseJob hunt filter and crew filter gated by W69Gate.REACH", s.contains("if (W69Gate.REACH && j.hunt != null && W69Gate.reachSkip(bot, j.hunt, j.label(), combat, home, true)) continue;")
                    && s.contains("if (W69Gate.REACH && W69Gate.reachSkip(bot, j.hunt, j.label(), combat, home, false)) return false;"));
            check("source: HuntMap rates the real level under W69Gate.REACH", h.contains("if (W69Gate.REACH) {") && h.contains("h.realLevel = W69Gate.realLevel("));
            check("source: REACH = reachOn(reachGate, jobLevelFloor, jobLevelFloor.reach)", g.contains("static final boolean REACH = reachOn(Boolean.getBoolean(\"bots.hunt.reachGate\"), Boolean.getBoolean(\"bots.jobLevelFloor\"), System.getProperty(\"bots.jobLevelFloor.reach\"));"));
            check("source: the floor's own hook unchanged", s.contains("if (W50Look.LEVEL_FLOOR && j.hunt != null) score *= W50Look.levelFloor(j.hunt.npcLevel, combat, broke, errand() || crew != null && crew.leader != this);"));
        } else check("source dir found: " + dir, false);
    }
}
