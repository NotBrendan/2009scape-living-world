package content.custom;

/**
 * w69-levgate: the decision functions of W69Gate, offline. The Lev figures are the real hunt row of the q104 pairs: target
 * names = the 20 Canifis citizens (npc ids 6026-6045, listed level 24), spot [3489, 3490, 0], Werewolf form level 88.
 * Run bare (flags off) and with -Dbots.hunt.reachGate=true -Dbots.safe.strandedHome=true: both PASS.
 */
public final class TestW69Gate {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW69Gate] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }

    static final String[] LEV = {"Boris", "Imre", "Yuri", "Joseph", "Nikolai", "Eduard", "Lev", "Georgy", "Svetlana", "Irina", "Alexis", "Milla",
            "Galina", "Sofiya", "Ksenia", "Yadviga", "Nikita", "Vera", "Zoja", "Liliya"};
    static final int LEV_X = 3489, LEV_Y = 3490, LEV_LISTED = 24, GE_X = 3164, GE_Y = 3485, LUM_X = 3222, LUM_Y = 3218;
    static final long FARE = 180, RES = 200;

    public static void main(String[] a) throws Exception {
        boolean on = W69Gate.ANY;
        check("flags read: " + W69Gate.flags(), W69Gate.REACH == W69Gate.reachOn(Boolean.getBoolean("bots.hunt.reachGate"), Boolean.getBoolean("bots.jobLevelFloor"), System.getProperty("bots.jobLevelFloor.reach")) && W69Gate.STRANDED == Boolean.getBoolean("bots.safe.strandedHome"));
        check("hour line names its counters", W69Gate.hourLine().startsWith("[W69] hour: reachSkip=") && W69Gate.hourLine().contains(" strandPaid=") && W69Gate.hourLine().endsWith("flags=" + W69Gate.flags()));
        if (!on) check("flags off: no counter moved at class load", W69Gate.reachSkip == 0 && W69Gate.raised == 0 && W69Gate.strandPaid == 0 && W69Gate.strandFree == 0 && W69Gate.QUIET.isEmpty() && W69Gate.LAST.isEmpty());

        // ---- 1 reachGate: off = never a reason, whatever the figures
        check("off: Lev offered to combat 51 with 16 gp (train-88)", W69Gate.reachWhy(false, true, false, 16, FARE, RES, LEV_LISTED, 88, 51, 1, 12) == null);
        check("off: strandAct NONE", W69Gate.strandAct(false, true, true, false, 0, FARE, RES, 0, 1_000, 60_000) == W69Gate.NONE);

        // the real level
        check("table: a citizen family fights at 88", W69Gate.tableLevel(LEV) == 88 && W69Gate.tableLevel(new String[]{"lev"}) == 88);
        check("table: cows, null, empty = 0", W69Gate.tableLevel(new String[]{"Cow", "Cow calf"}) == 0 && W69Gate.tableLevel(null) == 0 && W69Gate.tableLevel(new String[]{null}) == 0);
        check("realLevel: Lev 24 -> 88 by table alone and by the family form alone", W69Gate.realLevel(LEV, LEV_LISTED, 0) == 88 && W69Gate.realLevel(new String[]{"Someone"}, 24, 88) == 88);
        check("realLevel: an ordinary hunt keeps its level", W69Gate.realLevel(new String[]{"Hill Giant"}, 28, 0) == 28 && W69Gate.realLevel(new String[]{"Hill Giant"}, 28, 12) == 28);
        check("needCombat: the list rule below 80, level + margin at 80+", W69Gate.needCombat(24, 12) == 36 && W69Gate.needCombat(79, 12) == 107 && W69Gate.needCombat(80, 12) == 92 && W69Gate.needCombat(88, 12) == 100 && W69Gate.needCombat(82, 0) == 90);

        // the cut
        check("mory: Canifis, its bank, the Paterdomus basement; not the GE, Lumbridge, the Varrock sewers", W69Gate.mory(LEV_X, LEV_Y) && W69Gate.mory(3512, 3480) && W69Gate.mory(3440, 9887) && W69Gate.mory(3431, 9897)
                && !W69Gate.mory(GE_X, GE_Y) && !W69Gate.mory(LUM_X, LUM_Y) && !W69Gate.mory(3237, 9866) && !W69Gate.mory(3399, 3490));
        check("cut: Lev from the GE and from Lumbridge, not from Canifis; cows from Lumbridge not", W69Gate.cut(LEV_X, LEV_Y, GE_X, GE_Y) && W69Gate.cut(LEV_X, LEV_Y, LUM_X, LUM_Y) && !W69Gate.cut(LEV_X, LEV_Y, 3512, 3480) && !W69Gate.cut(3253, 3270, LUM_X, LUM_Y));
        check("tripNeed: 2 fares + reserve from home, 1 from the spot side", W69Gate.tripNeed(false, FARE, RES) == 560 && W69Gate.tripNeed(true, FARE, RES) == 380);

        // the decision: the q104 bots (Sk9bord combat 51, Wurstfest 52: paid 180 gp out, 135-170 gp left)
        String w = W69Gate.reachWhy(true, true, false, 350, FARE, RES, LEV_LISTED, 88, 51, 1, 12);
        check("on: Lev refused to combat 51 (danger, combat 100)", w != null && w.startsWith("danger") && w.contains("level 88") && w.contains("needs combat 100"));
        boolean none = true;
        for (int cb = 3; cb <= 99; cb++) for (long gp : new long[]{0, 180, 560, 5_000, 1_000_000}) if (W69Gate.reachWhy(true, true, false, gp, FARE, RES, LEV_LISTED, 88, cb, 99, 12) == null) none = false;
        check("on: no bot under combat 100 gets Lev, at any purse or Prayer", none);
        w = W69Gate.reachWhy(true, true, false, 100_000, FARE, RES, LEV_LISTED, 88, 110, 42, 12);
        check("on: combat 110 without Prayer 43 refused", w != null && w.contains("Prayer 43"));
        w = W69Gate.reachWhy(true, true, false, 559, FARE, RES, LEV_LISTED, 88, 110, 43, 12);
        check("on: combat 110, Prayer 43, 559 gp: refused on the round trip (560)", w != null && w.startsWith("fare") && w.contains("560"));
        check("on: combat 110, Prayer 43, 560 gp: offered", W69Gate.reachWhy(true, true, false, 560, FARE, RES, LEV_LISTED, 88, 110, 43, 12) == null);
        check("on: already in Canifis: one fare home + reserve (380)", W69Gate.reachWhy(true, true, true, 379, FARE, RES, LEV_LISTED, 88, 110, 43, 12) != null && W69Gate.reachWhy(true, true, true, 380, FARE, RES, LEV_LISTED, 88, 110, 43, 12) == null);
        check("on: a Canifis-home bot (no cut) still needs the real level", W69Gate.reachWhy(true, false, true, 0, FARE, RES, LEV_LISTED, 88, 60, 43, 12) != null && W69Gate.reachWhy(true, false, true, 0, FARE, RES, LEV_LISTED, 88, 100, 43, 12) == null);
        check("on: an honest hunt on this side: never touched (cows at 0 gp, combat 3)", W69Gate.reachWhy(true, false, true, 0, FARE, RES, 2, 2, 3, 1, 12) == null && W69Gate.reachWhy(true, false, false, 0, FARE, RES, 28, 0, 3, 1, 12) == null);
        check("on: an honest level 42 hunt across the Salve: the fares, and the list level", W69Gate.reachWhy(true, true, false, 559, FARE, RES, 42, 42, 60, 1, 12) != null && W69Gate.reachWhy(true, true, false, 560, FARE, RES, 42, 42, 60, 1, 12) == null
                && W69Gate.reachWhy(true, true, false, 5_000, FARE, RES, 42, 42, 58, 1, 12) != null);

        // bots.jobLevelFloor on top: the floor only damps hunts under level 15 for combat 60+; with the gate on what is left to pick has no no-return hunt
        boolean floorClean = true;
        for (int cb = 60; cb <= 99; cb++) {
            if (W50Look.levelFloor(true, LEV_LISTED, cb, false, false) != 1.0) floorClean = false; // Lev (24) is never floored: it wins by default when chickens and cows are
            if (W50Look.levelFloor(true, 2, cb, false, false) >= 1.0) floorClean = false;           // the low hunts are
            if (W69Gate.reachWhy(true, true, false, 1_000_000, FARE, RES, LEV_LISTED, 88, cb, 99, 12) == null) floorClean = false; // and the gate takes Lev out for every floored bot
            for (long gp = 0; gp < 560; gp += 20) if (W69Gate.reachWhy(true, true, false, gp, FARE, RES, 42, 42, cb, 99, 12) == null) floorClean = false; // any other hunt across the Salve: only with the trip home paid for
        }
        check("jobLevelFloor + reachGate: a floored bot (combat 60-99) cannot be left Lev, or any Salve hunt without the fares home", floorClean);

        // the counted hook
        int s0 = W69Gate.reachSkip, d0 = W69Gate.reachDanger, f0 = W69Gate.reachFare, l0 = W69Gate.reachLines;
        check("gate skips, counts danger, one line", W69Gate.reachGate("Sk9bord", "Levs", true, false, 350, FARE, LEV_LISTED, 88, 51, 1, true) && W69Gate.reachSkip == s0 + 1 && W69Gate.reachDanger == d0 + 1 && W69Gate.reachLines == l0 + 1);
        check("gate quiet on repeat (counted, no second line)", W69Gate.reachGate("Sk9bord", "Levs", true, false, 350, FARE, LEV_LISTED, 88, 51, 1, true) && W69Gate.reachSkip == s0 + 2 && W69Gate.reachLines == l0 + 1);
        check("gate from able(): skip, not counted", W69Gate.reachGate("Sk9bord", "Levs", true, false, 350, FARE, LEV_LISTED, 88, 51, 1, false) && W69Gate.reachSkip == s0 + 2);
        check("gate counts a fare skip apart", W69Gate.reachGate("Rich110", "Ghouls", true, false, 300, FARE, 42, 42, 110, 43, true) && W69Gate.reachFare == f0 + 1 && W69Gate.reachDanger == d0 + 2);
        check("gate lets a fit bot go, nothing counted", !W69Gate.reachGate("Rich110", "Levs", true, false, 9_000, FARE, LEV_LISTED, 88, 110, 43, true) && W69Gate.reachSkip == s0 + 3);

        // ---- 2 strandedHome
        long now = 10_000_000L, cool = 30 * 60_000L;
        check("strand: Sk9bord 170 gp, Wurstfest 135 gp in Canifis: the free way", W69Gate.strandAct(true, true, true, false, 170, FARE, RES, 0, now, cool) == W69Gate.FREE && W69Gate.strandAct(true, true, true, false, 135, FARE, RES, 0, now, cool) == W69Gate.FREE);
        check("strand: free way off: left to the rescue", W69Gate.strandAct(true, false, true, false, 170, FARE, RES, 0, now, cool) == W69Gate.LEFT);
        check("strand: 180-379 gp pays the fare home", W69Gate.strandAct(true, true, true, false, 180, FARE, RES, 0, now, cool) == W69Gate.PAID && W69Gate.strandAct(true, false, true, false, 379, FARE, RES, 0, now, cool) == W69Gate.PAID);
        check("strand: 380 gp is not stranded (jobs west are offered and paid)", W69Gate.strandAct(true, true, true, false, 380, FARE, RES, 0, now, cool) == W69Gate.NONE);
        check("strand: not in Morytania, or at home there: nothing", W69Gate.strandAct(true, true, false, false, 0, FARE, RES, 0, now, cool) == W69Gate.NONE && W69Gate.strandAct(true, true, true, true, 0, FARE, RES, 0, now, cool) == W69Gate.NONE);
        check("strand: once per 30 min", W69Gate.strandAct(true, true, true, false, 0, FARE, RES, now - cool + 1, now, cool) == W69Gate.NONE && W69Gate.strandAct(true, true, true, false, 0, FARE, RES, now - cool, now, cool) == W69Gate.FREE);
        check("strand: coins conserved: PAID only with the whole fare held", W69Gate.strandAct(true, true, true, false, 179, FARE, RES, 0, now, cool) != W69Gate.PAID);

        // ---- w71 D2: the family rule itself (HuntMap.build calls this function with the cache's definitions)
        java.util.Map<Integer, Object[]> defs = new java.util.HashMap<>(); // id -> {name, level, attackable}
        defs.put(6026, new Object[]{"Lev", 24, true}); defs.put(6006, new Object[]{"Werewolf", 88, true}); defs.put(6007, new Object[]{"Werewolf", 93, false});
        defs.put(100, new Object[]{"Goblin", 2, true}); defs.put(101, new Object[]{"Goblin", 5, true}); defs.put(102, new Object[]{"Goblin chief", 60, true}); defs.put(103, new Object[]{"Lev", 70, true});
        java.util.function.IntFunction<String> an = id -> { Object[] d = defs.get(id); return d != null && (Boolean) d[2] ? (String) d[0] : null; };
        java.util.function.IntUnaryOperator lv = id -> (Integer) defs.get(id)[1];
        java.util.Set<Integer> placed = new java.util.HashSet<>(java.util.Arrays.asList(6026, 100));
        java.util.Set<String> levN = new java.util.HashSet<>(java.util.Arrays.asList("Lev")), gobN = new java.util.HashSet<>(java.util.Arrays.asList("Goblin"));
        String[] un = new String[1];
        check("family: a placed citizen with a never-placed attackable Werewolf fights at 88 (the unattackable 93 is not counted)",
                W69Gate.unspawnedForm(java.util.Arrays.asList(6026, 6006, 6007), placed, levN, an, lv, un) == 88 && "Werewolf".equals(un[0]));
        check("family: a never-placed member with the hunt's own name is not a form (Goblin 5), a stronger other name is (Goblin chief 60)",
                W69Gate.unspawnedForm(java.util.Arrays.asList(100, 101), placed, gobN, an, lv, un) == 0 && un[0] == null
                        && W69Gate.unspawnedForm(java.util.Arrays.asList(100, 101, 102), placed, gobN, an, lv, un) == 60 && "Goblin chief".equals(un[0]));
        placed.add(102);
        check("family: a form the spawn file places is not raised; an unknown id, an empty or null family = 0",
                W69Gate.unspawnedForm(java.util.Arrays.asList(100, 101, 102), placed, gobN, an, lv, un) == 0
                        && W69Gate.unspawnedForm(java.util.Arrays.asList(100, 999), placed, gobN, an, lv, un) == 0
                        && W69Gate.unspawnedForm(new java.util.ArrayList<Integer>(), placed, gobN, an, lv, un) == 0 && W69Gate.unspawnedForm(null, placed, gobN, an, lv, null) == 0);
        check("family -> realLevel: Lev 24 with the form 88 is rated 88, goblins with no form keep 2",
                W69Gate.realLevel(new String[]{"Someone"}, 24, W69Gate.unspawnedForm(java.util.Arrays.asList(6026, 6006), placed, levN, an, lv, un)) == 88
                        && W69Gate.realLevel(new String[]{"Goblin"}, 2, W69Gate.unspawnedForm(java.util.Arrays.asList(100, 101), placed, gobN, an, lv, un)) == 2);
        int r0 = W69Gate.raised, rf0 = W69Gate.raisedFamily, rt0 = W69Gate.raisedTable;
        W69Gate.raised("Lev", 24, 88, "Werewolf", null, true); W69Gate.raised("Goblin", 2, 60, "Goblin chief", null, false);
        String rl = W69Gate.ratedLine(140);
        check("boot line counts table and family raises apart and names the family-only ones: " + rl, W69Gate.raised == r0 + 2 && W69Gate.raisedTable == rt0 + 1 && W69Gate.raisedFamily == rf0 + 1
                && rl.startsWith("[W69] reachGate rated " + (r0 + 2) + " of 140 hunts over their listed level: ") && rl.contains(" by the family rule alone [") && rl.contains("Goblin 2->60 as Goblin chief") && !rl.contains("Lev 24->88"));

        // ---- w71 D3: a hook that throws never reaches the think: false (as flag off), counted, one line
        int he = W69Gate.hookErrors;
        boolean g1 = W69Gate.guarded("test-hook", () -> { throw new IllegalStateException("boom"); }), g2 = W69Gate.guarded("test-hook", () -> { throw new StackOverflowError(); });
        check("guard: a throwing hook gives false twice, counted twice, one line; a clean one passes its answer through", !g1 && !g2 && W69Gate.hookErrors == he + 2 && W69Gate.QUIET.containsKey("err|test-hook")
                && W69Gate.guarded("test-ok", () -> true) && !W69Gate.guarded("test-ok", () -> false) && W69Gate.hookErrors == he + 2);
        check("guard: both Player hooks are safe on null (no throw, false)", !W69Gate.reachSkip(null, null, "x", 3, 0, true) && !W69Gate.strandedHome(null, 0));
        String sa = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a.length > 0 ? a[0] : "deployment/addons-src/content/custom", "SmartAdventurers.java")), java.nio.charset.StandardCharsets.UTF_8);
        int iStar = sa.indexOf("            if (starUntil > now) { starTick(now); return; }\r\n            if (W69Gate.STRANDED && !QuestBook.midQuest(bot) && W69Gate.strandedHome(bot, home)) { nextThink = now + 8_000; return; }");
        check("D4 order: strandedHome sits right under the star trip's line, skips a bot with a quest to resume, and is the only call", iStar > 0 && sa.indexOf("W69Gate.strandedHome(") == sa.lastIndexOf("W69Gate.strandedHome("));

        System.out.println("[TestW69Gate] " + (fail == 0 ? "ALL PASS" : "FAILED") + " (" + pass + " pass, " + fail + " fail, flags " + W69Gate.flags() + ")");
        if (fail != 0) System.exit(1);
    }
}
