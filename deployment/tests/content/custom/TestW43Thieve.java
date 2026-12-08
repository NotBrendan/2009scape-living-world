package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w43-thieve (the test notes): -Dbots.thieve.ladder (needs -Dbots.thieve.stalls), default off. Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW43Thieve <addons-src>/content/custom
 * Run it bare (flags off), with both flags, with the farm markers plus -Dsmartbots.seed.fire=thieve.ladder (seeded), and with
 * the seed flag but no farm markers (refused). The pure rules (W43Thieve, W5bSkills, SeedFire) are called; the wiring is read
 * from the source (SmartAdventurers cannot class-init outside a world), including that each hook sits behind the flag.
 */
public final class TestW43Thieve {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW43Thieve] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    /** A fake bot for SeedFire.give. */
    static final class Fake implements SeedFire.Target {
        final int[] lv = new int[30]; final java.util.Map<Integer, Integer> bank = new java.util.HashMap<>(); long coins; int[] at;
        public int level(int s) { return lv[s]; } public void raise(int s, int l) { lv[s] = l; }
        public int bank(int id) { return bank.getOrDefault(id, 0); } public void bankAdd(int id, int n) { bank.merge(id, n, Integer::sum); }
        public long coins() { return coins; } public void setCoins(long n) { coins = n; } public void addCoins(long n) { coins += n; }
        public void quest(String q) { } public void at(int x, int y, int z) { at = new int[]{x, y, z}; }
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sa = read(dir, "SmartAdventurers.java"), mb = read(dir, "MarketBrain.java"), w = read(dir, "W43Thieve.java"), at = read(dir, "AfkTasks.java"), w5 = read(dir, "W5bSkills.java");
        boolean on = Boolean.getBoolean("bots.thieve.ladder"), base = Boolean.getBoolean("bots.thieve.stalls");
        System.out.println("[TestW43Thieve] flags: thieveLadder=" + on + " stalls=" + base + " seedFire=" + SeedFire.ON + " (asked " + SeedFire.ASKED + ", farm " + Seed.ALLOWED + ")");

        // ---------------------------------------------------------------- flag
        check("F1 the constants follow their properties (default off); active only with bots.thieve.stalls", W43Thieve.ON == on && W43Thieve.BASE == base && W43Thieve.ACTIVE == (on && base)
                && "bots.thieve.ladder".equals(W43Thieve.FLAG) && "bots.thieve.stalls".equals(W43Thieve.NEEDS) && W5bSkills.STALLS == base);
        check("F2 defaults: every 5th choice, 6% of starts, 220 tiles, 6,000 gp for a teleport trip, 140 pulses at an empty stall", System.getProperty("bots.thieve.ladder.every") != null
                || W43Thieve.EVERY == 5 && W43Thieve.WANT_PCT == 6 && W43Thieve.REACH == 220 && W43Thieve.TELE_COINS == 6_000 && W43Thieve.WAIT == 140);

        // ---------------------------------------------------------------- off: every rule is the identity
        check("O1 off: the weight, the trip and the wait are untouched", W43Thieve.weight(false, 0.0, true) == 0.0 && W43Thieve.weight(false, 0.3, true) == 0.3
                && W43Thieve.trip(false, "stall_gem", 56) == 56 && W43Thieve.wait(false, 20) == 20 && W43Thieve.wait(false, 110) == 110);
        check("O2 off: no tier, no new product row, no broke refusal", W43Thieve.pickTier(false, 99, new boolean[]{true, true, true, true, true}) == -1
                && W43Thieve.products(false, "stall_gem") == null && W43Thieve.products(false, "stall_fur") == null && !W43Thieve.brokeRefused(false, true, "stall_gem"));
        check("O3 the stall rows follow the flags: bots.thieve.stalls alone keeps baker and silk only; with the ladder the fur, silver and gem stalls too",
                W5bSkills.stallProducts(false, "stall_gem") == null && W5bSkills.stallProducts(false, "stall_baker") == null
                && java.util.Arrays.equals(W5bSkills.stallProducts(true, "stall_baker"), new int[]{1891, 2309, 1901}) && java.util.Arrays.equals(W5bSkills.stallProducts(true, "stall_silk"), new int[]{950})
                && (on ? java.util.Arrays.equals(W5bSkills.stallProducts(true, "stall_fur"), new int[]{6814, 958}) && java.util.Arrays.equals(W5bSkills.stallProducts(true, "stall_silver"), new int[]{442})
                        && java.util.Arrays.equals(W5bSkills.stallProducts(true, "stall_gem"), new int[]{1623, 1605, 1603, 1601})
                    : W5bSkills.stallProducts(true, "stall_fur") == null && W5bSkills.stallProducts(true, "stall_silver") == null && W5bSkills.stallProducts(true, "stall_gem") == null)
                && W5bSkills.stallProducts(true, "stall_seed") == null);

        // ---------------------------------------------------------------- the stall ladder
        boolean[] all = {true, true, true, true, true};
        check("L1 stall by level: none under 5, baker 5-19, silk 20-34, fur 35-49, silver 50-74, gem 75+", W43Thieve.pickTier(true, 1, all) == -1 && W43Thieve.pickTier(true, 4, all) == -1
                && W43Thieve.pickTier(true, 5, all) == 0 && W43Thieve.pickTier(true, 19, all) == 0 && W43Thieve.pickTier(true, 20, all) == 1 && W43Thieve.pickTier(true, 34, all) == 1
                && W43Thieve.pickTier(true, 35, all) == 2 && W43Thieve.pickTier(true, 49, all) == 2 && W43Thieve.pickTier(true, 50, all) == 3 && W43Thieve.pickTier(true, 74, all) == 3
                && W43Thieve.pickTier(true, 75, all) == 4 && W43Thieve.pickTier(true, 99, all) == 4);
        check("L2 the task names, keys and levels match AfkTasks (NEEDS, the Task rows) and the local table in w43Turn", String.join(",", W43Thieve.TIER_TASK).equals("ST_BAKER,ST_SILK,ST_FUR,ST_SILVER,ST_GEM")
                && at.contains("{Task.ST_BAKER, Skills.THIEVING, 5}, {Task.ST_SILK, Skills.THIEVING, 20}, {Task.ST_SEED, Skills.THIEVING, 27}, {Task.ST_FUR, Skills.THIEVING, 35}, {Task.ST_SILVER, Skills.THIEVING, 50}, {Task.ST_GEM, Skills.THIEVING, 75}}")
                && at.contains("ST_FUR(\"stall_fur\"") && at.contains("ST_SILVER(\"stall_silver\"") && at.contains("ST_GEM(\"stall_gem\"") && at.contains("ST_BAKER(\"stall_baker\"") && at.contains("ST_SILK(\"stall_silk\"")
                && sa.contains("final AfkTasks.Task[] W43_TASKS = {AfkTasks.Task.ST_BAKER, AfkTasks.Task.ST_SILK, AfkTasks.Task.ST_FUR, AfkTasks.Task.ST_SILVER, AfkTasks.Task.ST_GEM};"));
        check("L3 the loot is the engine's (the ids AfkTasks.STALL_LOOT holds for the players' runs)", at.contains("STALL_LOOT.put(Task.ST_FUR, ids(6814, 958));") && at.contains("STALL_LOOT.put(Task.ST_SILVER, ids(442));")
                && at.contains("STALL_LOOT.put(Task.ST_GEM, ids(1623, 1605, 1603, 1601));") && java.util.Arrays.equals(W43Thieve.products(true, "stall_gem"), W43Thieve.GEM_LOOT) && W43Thieve.products(true, "stall_gem") != W43Thieve.GEM_LOOT
                && W43Thieve.products(true, "stall_baker") == null && W43Thieve.products(true, "stall_seed") == null && W43Thieve.products(true, null) == null);
        check("L4 gem stall taken: a level 80 bot steps down to silver, then fur", W43Thieve.pickTier(true, 80, new boolean[]{true, true, true, true, false}) == 3 && W43Thieve.pickTier(true, 80, new boolean[]{true, true, true, false, false}) == 2);
        check("L5 a stall above the level is never taken; nothing free: no tier (the turn waits)", W43Thieve.pickTier(true, 20, new boolean[]{false, false, true, true, true}) == -1
                && W43Thieve.pickTier(true, 99, new boolean[5]) == -1 && W43Thieve.pickTier(true, 99, null) == -1);
        check("L6 the lift only raises: a ladder row gets LIFT, a better weight and other rows are untouched",
                W43Thieve.weight(true, 0.0, true) == W43Thieve.LIFT && W43Thieve.weight(true, 99.0, true) == 99.0 && W43Thieve.weight(true, 0.0, false) == 0.0 && W43Thieve.LIFT > 10);
        check("L7 seats per stall: gem 1, silver 1, the others 2; never more than the market's 3", W43Thieve.seat(4, 0) && !W43Thieve.seat(4, 1) && W43Thieve.seat(3, 0) && !W43Thieve.seat(3, 1)
                && W43Thieve.seat(0, 1) && !W43Thieve.seat(0, 2) && W43Thieve.seat(2, 1) && !W43Thieve.seat(2, 2) && !W43Thieve.seat(-1, 0) && !W43Thieve.seat(5, 0) && W5bSkills.STALL_SEATS <= 3);

        check("L8 review fix: every pick of a new stall keeps its seats: a second bot is refused the gem and silver stalls, a third the fur stall; baker, silk and other jobs are left to the market's seats; off: never",
                W43Thieve.stallFull(true, "stall_gem", 1) && !W43Thieve.stallFull(true, "stall_gem", 0) && W43Thieve.stallFull(true, "stall_silver", 1) && !W43Thieve.stallFull(true, "stall_silver", 0)
                && W43Thieve.stallFull(true, "stall_fur", 2) && !W43Thieve.stallFull(true, "stall_fur", 1) && !W43Thieve.stallFull(true, "stall_baker", 9) && !W43Thieve.stallFull(true, "stall_silk", 9)
                && !W43Thieve.stallFull(true, "pp_man", 9) && !W43Thieve.stallFull(true, null, 9) && !W43Thieve.stallFull(false, "stall_gem", 9));
        int sf = sa.indexOf("if (W43Thieve.ACTIVE && j.hunt == null && W43Thieve.stallFull(true, j.task.key, crowd(j.task))) { W43Thieve.seatSkips++; continue; }");
        int sb0 = sa.indexOf("static boolean stallBlocked(Job j, int combat) {"); String sbl = sb0 >= 0 ? sa.substring(sb0, sa.indexOf("}", sa.indexOf("return combat < W5bSkills.STALL_MIN_COMBAT", sb0))) : "";
        check("L9 review fix wiring: the seat gate is in chooseJob's row loop for every row (no turn test), before the zero-weight skip and the RNG draw, and in stallBlocked (crews, errands)",
                sf > sa.indexOf("for (Job j : JOBS) {\n                if (j.rcRow) { double rs = RcRuns.score(") && sf < sa.indexOf("if (weight <= 0 && !(broke && coinJob)") && sf < sa.indexOf("double score = weight / (1 + dist / 150.0) * (0.8 + RNG.nextDouble() * 0.4);")
                && sbl.contains("if (W43Thieve.ACTIVE && W43Thieve.stallFull(true, j.task.key, crowd(j.task))) return true;") && count(sa, "W43Thieve.stallFull(") == 2
                && sa.contains("if (W5bSkills.STALLS && stallBlocked(j, combat)) continue;") && sa.contains("if (W5bSkills.STALLS && stallBlocked(j, combat)) return false;"));
        // ---------------------------------------------------------------- turns, reach and volume
        int due = 0; for (int n = 1; n <= 100; n++) if (W43Thieve.turnDue(n, 5, 3)) due++;
        check("V1 one choice in five is a stall turn, by counter", due == 20 && W43Thieve.turnDue(2, 5, 3) && !W43Thieve.turnDue(3, 5, 3) && !W43Thieve.turnDue(0, 5, 0));
        int o = W43Thieve.offset("Lady2022", 5);
        check("V2 the offset is the bot's own, stable, inside 0..every-1, and case-blind", o >= 0 && o < 5 && o == W43Thieve.offset("lady2022", 5) && W43Thieve.offset("x", 1) == 0 && W43Thieve.offset(null, 5) == 0);
        check("V3 a seeded bot (every 1) turns at every choice", W43Thieve.turnDue(1, 1, 0) && W43Thieve.turnDue(2, 1, 0) && W43Thieve.turnDue(77, 1, 0));
        check("V4 the share cap: under 6% of starts lifts, at 6% it does not; nothing at boot", W43Thieve.under(5, 100, 6) && !W43Thieve.under(6, 100, 6) && !W43Thieve.under(0, 0, 6) && W43Thieve.under(0, 1, 6));
        check("V5 reach: a walk up to 220 tiles (Seers, Catherby), never the 221-320 band (Falador on foot), a teleport trip only with 6,000 gp",
                W43Thieve.inReach(22, 0, 220, 320, 6_000) && W43Thieve.inReach(220, 500, 220, 320, 6_000) && !W43Thieve.inReach(221, 1_000_000, 220, 320, 6_000) && !W43Thieve.inReach(320, 1_000_000, 220, 320, 6_000)
                && W43Thieve.inReach(321, 6_000, 220, 320, 6_000) && !W43Thieve.inReach(321, 5_999, 220, 320, 6_000) && W43Thieve.inReach(560, 20_000, 220, 320, 6_000));
        int picks = 0, stall = 0;
        for (int round = 1; round <= 20; round++) for (int b = 0; b < 60; b++) {
            boolean lift = W43Thieve.turnDue(round, 5, W43Thieve.offset("bot" + b, 5)) && W43Thieve.under(stall, picks, 6);
            picks++; if (lift) stall++;
        }
        check("V6 60 bots x 20 choices, every one in reach: stall jobs land at 5-6% of starts (" + stall + "/" + picks + ")", stall * 100 >= picks * 5 && stall * 100 <= picks * 6 + 100);

        // ---------------------------------------------------------------- trips (no stuck loop at a slow stall)
        check("T1 a trip by stall: 28 cakes, 28 silk, 20 furs, 12 silver ore, 4 gems; another job keeps its own", W43Thieve.trip(true, "stall_baker", 56) == 28 && W43Thieve.trip(true, "stall_silk", 56) == 28
                && W43Thieve.trip(true, "stall_fur", 56) == 20 && W43Thieve.trip(true, "stall_silver", 56) == 12 && W43Thieve.trip(true, "stall_gem", 56) == 4 && W43Thieve.trip(true, "pp_man", 56) == 56 && W43Thieve.trip(true, "stall_seed", 56) == 56);
        boolean shortTrips = true; for (int i = 0; i < 5; i++) if (W43Thieve.tripTicks(i) > 1200 || W43Thieve.TIER_TRIP[i] < 1 || W43Thieve.TIER_TRIP[i] > 28) shortTrips = false;
        check("T2 every trip is at most 1,200 ticks (12 min) of stall time and at most one pack; the respawns are the engine's (4, 13, 25, 50, 300)", shortTrips
                && java.util.Arrays.equals(W43Thieve.TIER_RESPAWN, new int[]{4, 13, 25, 50, 300}) && W43Thieve.tripTicks(4) == 1200);
        check("T3 a bot waits out the slowest stall: 140 pulses x 3 ticks > 300 ticks; the wait is never shorter than the base", W43Thieve.wait(true, 20) * 3 > 300 && W43Thieve.wait(true, 20) == 140 && W43Thieve.wait(true, 110) == 140 && W43Thieve.wait(true, 500) == 500
                && sa.contains("r.setDelay(3);"));
        check("T4 the runner hooks: the wait and the step-away are for a bot on a stall, behind the active flag; a player's run is as before",
                at.contains("if (++noTargetTicks > (task.kind == Kind.STALL && p.isArtificial() && W43Thieve.ACTIVE ? W43Thieve.wait(true, collected == 0 ? 20 : 110) : collected == 0 ? 20 : 110)) { noTargetTicks = 0; relocate(); return; }")
                && at.contains("if (p.isArtificial() && !W43Thieve.ACTIVE) return false;") && at.contains("if (!stallStepping && p.isArtificial()) W43Thieve.caught++;")
                && at.contains("if (!stallStepping && ++stallCaughtN >= STALL_CAUGHT_MAX) { finish(\"Caught at the stall \"") && at.contains("else if (now - stallHitSince >= STALL_HIT_MAX) { finish(\"Attacked for \"") && count(at, "W43Thieve.") == 4);

        // ---------------------------------------------------------------- economy
        check("E1 the new stalls are never a broke bot's job; baker and silk stay as bots.thieve.stalls has them", W43Thieve.brokeRefused(true, true, "stall_fur") && W43Thieve.brokeRefused(true, true, "stall_silver")
                && W43Thieve.brokeRefused(true, true, "stall_gem") && !W43Thieve.brokeRefused(true, true, "stall_baker") && !W43Thieve.brokeRefused(true, true, "stall_silk") && !W43Thieve.brokeRefused(true, false, "stall_gem") && !W43Thieve.brokeRefused(true, true, "pp_man"));
        StringBuilder code = new StringBuilder(); for (String line : w.split("\n")) { String t = line.trim(); if (t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue; int c = line.indexOf(" // "); code.append(c >= 0 ? line.substring(0, c) : line).append('\n'); }
        String wc = code.toString();
        check("E2 the rules class has no RNG, no engine import, no other project class and no item or coin call (comments aside)", !wc.contains("Random") && !wc.contains("RNG") && !wc.contains("import ") && !wc.contains("Ledger.") && !wc.contains("getBank")
                && !wc.contains("W5bSkills") && !wc.contains("AfkTasks") && !wc.contains("SmartAdventurers") && !wc.contains("MarketBrain") && wc.contains("static int pickTier("));
        int t0 = sa.indexOf("AfkTasks.Task w43Turn(boolean broke, int combat, long nowMs) {"), t1 = sa.indexOf("Job chooseJob() { boolean f = false;");
        String turn = t0 >= 0 && t1 > t0 ? sa.substring(t0, t1) : "";
        check("E3 the haul takes the base path: no item, coin, ledger or sell switch anywhere in the w43 code", !turn.contains("Ledger.Wallet.pay") && !turn.contains("Ledger.consume") && !turn.contains("new Item(") && !turn.contains(".add(") && !turn.contains(".remove(")
                && !sa.contains("W43Thieve.ACTIVE) r.") && !sa.contains("W43Thieve.ACTIVE) { r.") && count(sa, "Ledger.Wallet.coins(bot), W43Thieve.REACH") == 1);
        check("E4 pickpocketing is untouched: no w43 statement names a THIEVE row, a coin job or the thieving damp", !turn.contains("Kind.THIEVE") && !turn.contains("coinJob") && count(sa, "W43Thieve.ACTIVE && job.hunt == null && job.task.kind == AfkTasks.Kind.STALL") == 1
                && count(sa, "boolean st43 = job.hunt == null && job.task.kind == AfkTasks.Kind.STALL;") == 1);

        // ---------------------------------------------------------------- wiring: every hook behind the flag
        boolean gated = true;
        for (String line : sa.split("\n")) {
            String t = line.trim();
            if (!t.contains("W43Thieve.") && !t.contains("w43Turn(")) continue;
            if (t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue;
            int here = sa.indexOf(t);
            if (here >= t0 && here < t1) continue; // the helper body (called only from the gated hook)
            if (!(t.startsWith("if (W43Thieve.ACTIVE") || t.startsWith("AfkTasks.Task w43T = null; if (W43Thieve.ACTIVE) {"))) { gated = false; System.out.println("[TestW43Thieve] ungated: " + t.substring(0, Math.min(140, t.length()))); }
        }
        check("W1 every W43 statement in SmartAdventurers starts behind W43Thieve.ACTIVE", gated && t0 > 0);
        check("W2 seven hooks: turn, lift, broke gate, seat gate (row loop and stallBlocked), trip, start line (+ the hourly line in MarketBrain, the row line in W5bSkills)", count(sa, "if (W43Thieve.ACTIVE") == 7
                && count(sa, "if (W43Thieve.ACTIVE) { w43Want = null; w43T = w43Turn(broke, combat, nowMs);") == 1 && count(mb, "if (W43Thieve.ON) TIMER.schedule(") == 1
                && count(w5, "if (W43Thieve.ON) return W43Thieve.products(true, key);") == 1 && count(w5, "W43Thieve.") == 2);
        int lift = sa.indexOf("if (W43Thieve.ACTIVE && w43T != null && j.hunt == null && j.task == w43T) weight = W43Thieve.weight(true, weight, true);"), skip = sa.indexOf("if (weight <= 0 && !(broke && coinJob)"), rng = sa.indexOf("double score = weight / (1 + dist / 150.0) * (0.8 + RNG.nextDouble() * 0.4);");
        int seats = sa.indexOf("if (!W5bSkills.stallSeat(stallCrowd(), W5bSkills.STALL_SEATS)) { W5bSkills.stallFull++; continue; }");
        check("W3 the lift sits after the power weights, before the zero-weight skip, the market's seat gate and the score's RNG draw; the turn is asked after broke and combat are known", lift > sa.indexOf("int w8k = W8Polish.powerKind(") && lift < skip && skip < seats && seats < rng
                && sa.indexOf("w43T = w43Turn(broke, combat, nowMs);") > sa.indexOf("boolean brokeFree = BROKE_JOB && broke;") && sa.indexOf("boolean brokeFree = BROKE_JOB && broke;") > sa.indexOf("int combat = effectiveCombat();\n            long nowMs"));
        check("W4 the turn: refused for a broke bot, a crew, an order, Thieving under 5; no RNG; cap, combat, reach, gate, market seats, stall seats and blacklist read",
                turn.contains("if (broke || crew != null || errandFor != null || deliverTo != null) return null;") && turn.contains("if (top < 0) return null;") && !turn.contains("RNG")
                && turn.contains("W43Thieve.under(W43Thieve.stallPicks, W43Thieve.picks, W43Thieve.WANT_PCT)") && turn.contains("if (combat < W5bSkills.STALL_MIN_COMBAT)") && turn.contains("if (Gates.canEnter(bot, x.at))")
                && turn.contains("W43Thieve.inReach(dist, Ledger.Wallet.coins(bot), W43Thieve.REACH, AfkTasks.Runner.TELEPORT_MIN, W43Thieve.TELE_COINS)") && turn.contains("if (!W5bSkills.stallSeat(stallCrowd(), W5bSkills.STALL_SEATS))")
                && turn.contains("blacklist.getOrDefault(row.label(), 0L) <= nowMs && W43Thieve.seat(i, crowd(W43_TASKS[i]))") && turn.contains("SeedFire.has(bot, W43Thieve.FLAG) ? 1 : W43Thieve.EVERY"));
        check("W5 the turn is spent only when the ladder job starts (no loop: a refused turn leaves the normal choice)", count(sa, "w43Pending = false;") == 1
                && sa.contains("if (st43 && w43Want == job.task && errandFor == null) { w43Pending = false; W43Thieve.started(job.task.key);") && sa.contains("} w43Want = null; } // w43-thieve"));
        int br0 = sa.indexOf("static final class Brain extends Script {"), statics = 0; String brain = br0 >= 0 ? sa.substring(br0) : "";
        for (String line : sa.split("\n")) { String x = line.trim(); if (x.startsWith("static ") && (x.contains("w43") || x.contains("W43"))) statics++; }
        boolean hotStatic = false; for (String src : new String[]{mb, at}) for (String line : src.split("\n")) { String x = line.trim(); if (x.startsWith("static ") && x.contains("W43")) hotStatic = true; }
        check("I1 class init: no static W43 field or block in SmartAdventurers, MarketBrain or AfkTasks (the task table is a local of w43Turn); W5bSkills reads the flag only inside stallProducts, after its own off test",
                statics == 0 && !hotStatic && br0 > 0 && !sa.contains("static final AfkTasks.Task[] W43_TASKS") && count(sa, "W43_TASKS = {") == 1
                && w5.indexOf("if (W43Thieve.ON) return W43Thieve.products(true, key);") > w5.indexOf("if (!on || key == null) return null;") && brain.contains("AfkTasks.Task w43Turn("));

        // ---------------------------------------------------------------- the log lines and the fire regex
        Pattern fire = Pattern.compile("^\\[W43\\] ladder .+ steals from the (baker|silk|fur|silver|gem) stall at .+ \\(Thieving \\d+, trip \\d+, stall picks \\d+/\\d+\\)");
        Pattern hour = Pattern.compile("^\\[W43\\] on=.*\\bstarts=(\\d+)");
        check("R1 the fire regex matches the start line the source prints", fire.matcher("[W43] ladder Iron Lungsta steals from the gem stall at the Ardougne market (Thieving 76, trip 4, stall picks 3/61)").find()
                && sa.contains("System.out.println(\"[W43] ladder \" + p.getUsername() + \" steals from the \" + W43Thieve.TIER_NAME[Math.max(0, W43Thieve.tierOf(job.task.key))] + \" stall at \" + spotName + \" (Thieving \" + p.getSkills().getStaticLevel(Skills.THIEVING) + \", trip \" + W43Thieve.trip(true, job.task.key, 0) + \", stall picks \" + W43Thieve.stallPicks + \"/\" + W43Thieve.picks + \")\");")
                && String.join(",", W43Thieve.TIER_NAME).equals("baker,silk,fur,silver,gem"));
        W43Thieve.picked(false); W43Thieve.picked(true); W43Thieve.started("stall_gem"); W43Thieve.started("stall_silk");
        String ln = W43Thieve.line(); java.util.regex.Matcher hm = hour.matcher(ln);
        check("R2 the hourly counter line (it says so when bots.thieve.stalls is missing): " + ln, hm.find() && Integer.parseInt(hm.group(1)) == 2 && ln.contains("byTier=baker:0,silk:1,fur:0,silver:0,gem:1") && ln.contains(" picks=2 stallPicks=1 ")
                && ln.contains("IDLE: needs -Dbots.thieve.stalls=true") == !base);

        // ---------------------------------------------------------------- the seed (farm worlds only)
        SeedFire.Recipe r = SeedFire.find("thieve.ladder");
        check("S1 SeedFire knows bots.thieve.ladder (short name too); the older stalls recipe is still its own row", r != null && r == SeedFire.find("bots.thieve.ladder") && r.name.equals(W43Thieve.FLAG) && SeedFire.find("thieve.stalls") != null && SeedFire.find("thieve.stalls") != r);
        Fake f = new Fake(); f.coins = 37; String got = r == null ? "" : SeedFire.give(f, r);
        final int TH = core.game.node.entity.skill.Skills.THIEVING, DEF = core.game.node.entity.skill.Skills.DEFENCE;
        check("S2 the seeded state: Thieving 76, Attack/Strength/Defence 30, Hitpoints 40, 20,000 gp, the Ardougne south bank (" + got.trim() + ")", f.lv[TH] == 76 && f.lv[DEF] == 30 && f.lv[core.game.node.entity.skill.Skills.ATTACK] == 30
                && f.lv[core.game.node.entity.skill.Skills.HITPOINTS] == 40 && f.coins == 20_000 && f.at != null && f.at[0] == 2654 && f.at[1] == 3284);
        double d = Math.hypot(2662 - f.at[0], 3305 - f.at[1]); int effCombat = Math.min(38, f.lv[DEF] + 25); // combat of 30/30/30/40 is 38 by the 2009 formula; effectiveCombat caps at Defence + 25
        int tier = W43Thieve.pickTier(true, f.lv[TH], all);
        check("S3 proven to trigger: the seeded bot is not broke, every choice is a turn, it passes the combat gate, the market is " + (int) d + " tiles away, its stall is the gem stall, and the next two seeded bots step down to silver and fur",
                f.coins >= 400 && W43Thieve.turnDue(1, 1, 0) && effCombat >= W5bSkills.STALL_MIN_COMBAT && W43Thieve.inReach(d, f.coins, W43Thieve.REACH, 320, W43Thieve.TELE_COINS) && W43Thieve.under(0, 1, W43Thieve.WANT_PCT) && tier == 4
                && W43Thieve.pickTier(true, 76, new boolean[]{true, true, true, W43Thieve.seat(3, 0), W43Thieve.seat(4, 1)}) == 3 && W43Thieve.pickTier(true, 76, new boolean[]{true, true, W43Thieve.seat(2, 0), W43Thieve.seat(3, 1), W43Thieve.seat(4, 1)}) == 2
                && at.contains("SPOTS.put(t, new Spot[]{sp(\"the Ardougne market\", 2662, 3305)});"));
        SeedFire.Recipe[] act = {r};
        int in = 0; for (int b = 0; b < 75; b++) if (SeedFire.hasFor("Bot" + b, W43Thieve.FLAG, act, 20)) in++;
        check("S4 20% of a 75-bot world is picked by name hash (" + in + "), nobody for another switch or an empty list", in >= 8 && in <= 24 && !SeedFire.hasFor("Bot1", "bots.thieve.stalls", act, 100) && !SeedFire.hasFor("Bot1", W43Thieve.FLAG, new SeedFire.Recipe[0], 100) && SeedFire.hasFor("Bot1", W43Thieve.FLAG, act, 100));
        boolean asked = System.getProperty("smartbots.seed.fire") != null;
        boolean mine = false; for (SeedFire.Recipe x : SeedFire.ACTIVE) if (x.name.equals(W43Thieve.FLAG)) mine = true;
        check("S5 refused off the farm: has(null) false; the recipe is active only when asked for on a farm world (asked " + asked + ", farm " + Seed.ALLOWED + ", active " + mine + ")",
                !SeedFire.has(null, W43Thieve.FLAG) && SeedFire.ON == (asked && Seed.ALLOWED) && (!mine || SeedFire.ON) && (SeedFire.ON || SeedFire.ACTIVE.length == 0));

        System.out.println("[TestW43Thieve] " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
