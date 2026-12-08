package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w117 (-Dnav.seaRecheck, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW117SeaRecheck <addons-src>/content/custom
 * fix1 (review must-fix 3 + should-fix 4): W50Look.telePending in the pending term; the cap resets on arrival (per leg).
 * fix2 (afford gate, ab117r M2): re-plan only with coins >= reserve (2 x crossing fare + teleport fare back, or
 * -Dnav.seaRecheck.reserve); below it the leg keeps the flag-off walk and prints one "skips" line (A1-A9, W8-W10).
 * fix3 (review re-check M1, M3): on Karamja a TO_BANK leg to a bank past TELEPORT_MIN from the Port Sarim landing banks
 * in boat range of it (Draynor) instead, one "banks at Draynor by boat" line (B1-B9, W11-W13); the reserve's boat test uses
 * goTo's boatOk, telePending and fareFits (M1-M7, W14).
 * Run bare (flag off) and with -Dnav.seaRecheck=true. The pure rule (W117SeaRecheck.fire) is called; the AfkTasks wiring is
 * read from the source (walk() needs a world): one guarded line at the top of walk(), after the boat tick, and the P90
 * climb-out that caused L13 is unchanged (the next tick's walk() catches it from the surface).
 */
public final class TestW117SeaRecheck {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW117SeaRecheck] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String a = read(dir, "AfkTasks.java").replace("\r\n", "\n"), w = read(dir, "W117SeaRecheck.java").replace("\r\n", "\n");
        boolean on = Boolean.getBoolean("nav.seaRecheck");
        System.out.println("[TestW117SeaRecheck] flag: seaRecheck=" + on);

        check("F1 ON follows its property (default off)", W117SeaRecheck.ON == on);
        check("F2 counters start at 0 (nothing fires at load)", W117SeaRecheck.FIRED.get() == 0 && W117SeaRecheck.CAPPED.get() == 0 && W117SeaRecheck.SKIPPED.get() == 0 && W117SeaRecheck.BOAT_BANKS.get() == 0);
        check("F3 fix2: reserve override unset by default (0 = computed)", W117SeaRecheck.RESERVE == Long.getLong("nav.seaRecheck.reserve", 0L));

        // ---------------------------------------------------------------- pure rule
        check("R1 bot walking to a spot across the sea, nothing pending: fires", W117SeaRecheck.fire(true, true, false, false, false, true, 0));
        check("R2 same side of the sea: no", !W117SeaRecheck.fire(true, true, false, false, false, false, 0));
        check("R3 a player (not artificial): no", !W117SeaRecheck.fire(false, true, false, false, false, true, 0));
        check("R4 not a walk state (WORK/RETREAT/RECOVER/BANKING): no", !W117SeaRecheck.fire(true, false, false, false, false, true, 0));
        check("R5 boat already set: no", !W117SeaRecheck.fire(true, true, true, false, false, true, 0));
        check("R6 teleport pending (lands next tick): no", !W117SeaRecheck.fire(true, true, false, true, false, true, 0));
        check("R7 a shop walk's crossOnly runner: no", !W117SeaRecheck.fire(true, true, false, false, true, true, 0));
        int c0 = W117SeaRecheck.CAPPED.get();
        check("R8 cap: re-plan 3 of 3 refused and counted", !W117SeaRecheck.fire(true, true, false, false, false, true, W117SeaRecheck.CAP) && W117SeaRecheck.CAPPED.get() == c0 + 1 && W117SeaRecheck.CAP == 3);
        check("R9 FIRED counts only fires (R1 = 1)", W117SeaRecheck.FIRED.get() == 1);
        check("R10 log line", W117SeaRecheck.line("Bot1", 3017, 3339, 2873, 3103, 1).equals("[SeaRecheck] Bot1 at 3017,3339 walking to 2873,3103 across the sea: re-planned the crossing (1)"));

        // ---------------------------------------------------------------- fix2 afford gate (pure)
        check("A1 boat crossing at farm prices: 2 x 30 + 180 = 240", W117SeaRecheck.reserve(0, true, 30, 180) == 240);
        check("A2 teleport crossing: 3 x 180 = 540", W117SeaRecheck.reserve(0, false, 30, 180) == 540);
        check("A3 fare floor 100 (Preflight.fare): boat 160, teleport 300", W117SeaRecheck.reserve(0, true, 30, 100) == 160 && W117SeaRecheck.reserve(0, false, 30, 100) == 300);
        check("A4 override > 0 wins; <= 0 means computed", W117SeaRecheck.reserve(400, true, 30, 180) == 400 && W117SeaRecheck.reserve(-1, true, 30, 180) == 240);
        int s0 = W117SeaRecheck.SKIPPED.get();
        check("A5 coins == reserve: re-plan, not counted", W117SeaRecheck.afford(240, 240) && W117SeaRecheck.SKIPPED.get() == s0);
        check("A6 coins above: re-plan", W117SeaRecheck.afford(280, 240) && W117SeaRecheck.SKIPPED.get() == s0);
        check("A7 ab117r seed 150 < 240: skip, counted", !W117SeaRecheck.afford(150, 240) && W117SeaRecheck.SKIPPED.get() == s0 + 1);
        check("A8 broke (0 gp): skip", !W117SeaRecheck.afford(0, 240) && W117SeaRecheck.SKIPPED.get() == s0 + 2);
        check("A9 skip line", W117SeaRecheck.skipLine("Not Ice", 150, 240, 1).equals("[SeaRecheck] Not Ice skips: coins 150 < reserve 240 (1)"));

        // ---------------------------------------------------------------- fix3 M1 boat bank (pure)
        check("B1 ab117r: bot on Karamja, TO_BANK, Ardougne south (~370 from the Sarim landing): swap", W117SeaRecheck.boatBank(true, true, true, true, true, 370.0, 320));
        check("B2 flag off (on=false): never", !W117SeaRecheck.boatBank(false, true, true, true, true, 370.0, 320));
        check("B3 a player: no", !W117SeaRecheck.boatBank(true, false, true, true, true, 370.0, 320));
        check("B4 TO_SPOT / TO_FURNACE: no", !W117SeaRecheck.boatBank(true, true, false, true, true, 370.0, 320));
        check("B5 not on Karamja: no", !W117SeaRecheck.boatBank(true, true, true, false, true, 370.0, 320));
        check("B6 bank on Karamja's side (not across): no", !W117SeaRecheck.boatBank(true, true, true, true, false, 370.0, 320));
        check("B7 bank already within TELEPORT_MIN (Draynor 63, edge 320): keep", !W117SeaRecheck.boatBank(true, true, true, true, true, 63.0, 320) && !W117SeaRecheck.boatBank(true, true, true, true, true, 320.0, 320));
        check("B8 the line", W117SeaRecheck.boatBankLine("Not Ice", "Draynor", 2).equals("[SeaRecheck] Not Ice banks at Draynor by boat (2)"));
        core.game.world.map.Location sarim = AfkTasks.Runner.BOAT_LAND_SARIM, dray = core.game.world.map.Location.create(3092, 3245, 0), ardS = core.game.world.map.Location.create(2654, 3284, 0);
        double dd = dray.getDistance(sarim), da = ardS.getDistance(sarim);
        check("B9 Draynor within TELEPORT_MIN of the Sarim landing (" + (int) dd + "), Ardougne south past it (" + (int) da + "), Draynor near the seamen (<= BOAT_NEAR)", dd <= AfkTasks.Runner.TELEPORT_MIN && da > AfkTasks.Runner.TELEPORT_MIN && QuestPiratesTreasure.SEAMEN_AT.getDistance(dray) <= AfkTasks.Runner.BOAT_NEAR);

        // ---------------------------------------------------------------- fix3 M3 boat test with goTo's terms (pure)
        check("M1 all terms true: boat (reserve 240)", W117SeaRecheck.boatLeg(true, false, true, 280, 30, true, true));
        check("M2 noBoat (the boat failed, boatOk false): teleport", !W117SeaRecheck.boatLeg(false, false, true, 280, 30, true, true));
        check("M3 teleport pending: teleport", !W117SeaRecheck.boatLeg(true, true, true, 280, 30, true, true));
        check("M4 full pack, no coins in it (fareFits false): teleport", !W117SeaRecheck.boatLeg(true, false, false, 280, 30, true, true));
        check("M5 under the fare: teleport", !W117SeaRecheck.boatLeg(true, false, true, 29, 30, true, true));
        check("M6 boarding NPC past BOAT_NEAR / goal past TELEPORT_MIN: teleport", !W117SeaRecheck.boatLeg(true, false, true, 280, 30, false, true) && !W117SeaRecheck.boatLeg(true, false, true, 280, 30, true, false));
        check("M7 reserve stays 240 boat / 540 teleport", W117SeaRecheck.reserve(0, W117SeaRecheck.boatLeg(true, false, true, 280, 30, true, true), 30, 180) == 240 && W117SeaRecheck.reserve(0, W117SeaRecheck.boatLeg(false, false, true, 280, 30, true, true), 30, 180) == 540);

        // ---------------------------------------------------------------- the L13 case through the real acrossSea (no planner built: box test)
        check("S1 L13: Falador climb-out 3017,3339 -> harpie spot 2873,3103 is across the sea", AfkTasks.Runner.acrossSea(core.game.world.map.Location.create(3017, 3339, 0), core.game.world.map.Location.create(2873, 3103, 0)));
        check("S2 the old bug: from underground 3029,9735 acrossSea is false (why goTo walked)", !AfkTasks.Runner.acrossSea(core.game.world.map.Location.create(3029, 9735, 0), core.game.world.map.Location.create(2873, 3103, 0)));
        check("S3 volcano exit 2856,3168 (on Karamja) -> 2873,3103: not across (p86 climbs unchanged)", !AfkTasks.Runner.acrossSea(core.game.world.map.Location.create(2856, 3168, 0), core.game.world.map.Location.create(2873, 3103, 0)));

        // ---------------------------------------------------------------- wiring (source)
        String hook = "if (W117SeaRecheck.ON && dest != null && !seaSkipLeg && W117SeaRecheck.fire(p.isArtificial(), state == State.TO_SPOT || state == State.TO_BANK || state == State.TO_FURNACE, boat != null, p.getProperties().getTeleportLocation() != null || W50Look.telePending(p), crossOnly, acrossSea(p.getLocation(), dest), seaRechecks))";
        int wk = a.indexOf("        void walk(State next) {\n"), bt = a.indexOf("if (boat != null && boatTick()) return;", wk), hk = a.indexOf(hook), myre = a.indexOf("if (REACH_MYRE && Gates.swampGatePass(p))", wk);
        check("W1 one hook, guarded by ON first, in walk() after the boat tick and before everything else", count(a, hook) == 1 && wk > 0 && bt > wk && hk > bt && hk < myre);
        check("W2 hook re-runs goTo and returns (one tick), counts per runner", a.indexOf("} else { seaRechecks++; System.out.println(W117SeaRecheck.line(", hk) > hk && a.indexOf("goTo(state, go); return; }", hk) < myre);
        check("W3 W117SeaRecheck referenced only in the hook (5), the field comment, seaReserve (3), the arrival and goTo resets", count(a, "W117SeaRecheck.") == 16 && count(a, "int seaRechecks;") == 1);
        int arr = a.indexOf("if (W117SeaRecheck.ON) { seaRechecks = 0; seaSkipLeg = false; }"), nx = a.indexOf("state = next;", arr);
        check("W6 fix1: per-leg cap, reset behind ON right before the arrival state = next", count(a, "if (W117SeaRecheck.ON) { seaRechecks = 0; seaSkipLeg = false; }") == 1 && arr > hk && nx > arr && nx - arr < 160);
        check("W7 fix1: a bots.realTeleAnim cast counts as a pending teleport (review must-fix 3)", a.indexOf("|| W50Look.telePending(p), crossOnly", hk) > hk && a.indexOf("|| W50Look.telePending(p), crossOnly", hk) < myre);
        check("W4 P90 climb-out branch unchanged (still goTo(state, go) the same tick)", count(a, "if (Exit1.ON) Exit1.left(p, \"the dungeon\");") == 1 && a.indexOf("goTo(state, go);", a.indexOf("climbed out of the dungeon at")) > 0);
        check("W5 no coin call in the rule class (money moves only in goTo's existing boat/teleport)", !w.contains("Ledger") && !w.contains("Wallet") && !w.contains("import core"));
        int gt = a.indexOf("if (!W117SeaRecheck.afford(sc, sr)) { seaSkipLeg = true; seaSkips++; System.out.println(W117SeaRecheck.skipLine(p.getUsername(), sc, sr, seaSkips)); } else {", hk);
        check("W8 fix2: the gate sits inside the hook, before the re-plan; the skip path falls through (no goTo, no return)", gt > hk && gt < a.indexOf("} else { seaRechecks++;", hk) && a.indexOf("goTo(state, go); return; } }", hk) > gt && a.indexOf("goTo(state, go); return; } }", hk) < myre);
        check("W9 fix2: coins read once (Ledger.Wallet.coins) and the reserve from seaReserve(go, sc)", a.indexOf("long sc = Ledger.Wallet.coins(p), sr = seaReserve(go, sc);", hk) > hk && a.indexOf("long sc = Ledger.Wallet.coins(p), sr = seaReserve(go, sc);", hk) < gt && count(a, "seaReserve(") == 2);
        check("W10 fix2: goTo clears the skip behind ON (a new walk asks again)", count(a, "if (W117SeaRecheck.ON) seaSkipLeg = false;") == 1 && a.indexOf("if (W117SeaRecheck.ON) seaSkipLeg = false;") > a.indexOf("underDest = null; upDest = null; // P90"));

        String sw = "if (W117SeaRecheck.ON && s == State.TO_BANK && where != null) { Location bb = seaBoatBank(where); if (bb != null) where = bb; }";
        int gs = a.indexOf("        boolean goTo(State s, Location where) {\n"), swi = a.indexOf(sw), ask = a.indexOf("final Location asked = where;", gs);
        check("W11 fix3: one swap, ON first, in goTo before asked/dest are set (the boat lands toward the swapped bank)", count(a, sw) == 1 && gs > 0 && swi > gs && ask > swi && ask - swi < 400);
        int sb = a.indexOf("        Location seaBoatBank(Location where) {\n");
        check("W12 fix3: seaBoatBank asks boatBank with karamja(here), a mainland bank across the sea and its distance to BOAT_LAND_SARIM", sb > 0 && a.indexOf("W117SeaRecheck.boatBank(true, p.isArtificial(), true, karamja(here), !karamja(where) && acrossSea(here, where), where.getDistance(BOAT_LAND_SARIM), TELEPORT_MIN)", sb) > sb && count(a, "seaBoatBank(") == 2);
        check("W13 fix3: picks a Gates-open bank within TELEPORT_MIN of the landing, counts and prints one line", a.indexOf("if (x <= TELEPORT_MIN && x < d) { d = x; best = b; }", sb) > sb && a.indexOf("System.out.println(W117SeaRecheck.boatBankLine(", sb) > sb && a.indexOf("System.out.println(W117SeaRecheck.boatBankLine(", sb) - sb < 1400);
        int sr = a.indexOf("        long seaReserve(Location go, long coins) {\n");
        check("W14 fix3 M3: seaReserve's boat test is boatLeg(!noBoat, teleport pending, fareFits, ...)", sr > 0 && a.indexOf("boolean boat = W117SeaRecheck.boatLeg(!noBoat, p.getProperties().getTeleportLocation() != null, fareFits, coins, BOAT_FARE,", sr) > sr && a.indexOf("boolean fareFits = p.getInventory().getAmount(995) >= BOAT_FARE || p.getInventory().freeSlots() > 0;", sr) > sr);

        System.out.println("[TestW117SeaRecheck] " + (fail == 0 ? "ALL PASS" : "FAILURES") + " pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
