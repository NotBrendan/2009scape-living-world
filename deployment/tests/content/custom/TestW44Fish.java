package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w44-fish (the test notes): -Dbots.fish.ladder, default off. Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW44Fish <addons-src>/content/custom
 * Run it bare (flag off), with -Dbots.fish.ladder=true, with the farm markers plus -Dsmartbots.seed.fire=fish.ladder (seeded),
 * and with the seed flag but no farm markers (refused). The pure rules (W44Fish, SeedFire) are called; the wiring is read
 * from the source (SmartAdventurers cannot class-init outside a world), including that each hook sits behind the flag.
 */
public final class TestW44Fish {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW44Fish] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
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
        String sa = read(dir, "SmartAdventurers.java"), mb = read(dir, "MarketBrain.java"), w = read(dir, "W44Fish.java"), afk = read(dir, "AfkTasks.java");
        boolean on = Boolean.getBoolean("bots.fish.ladder");
        System.out.println("[TestW44Fish] flags: fishLadder=" + on + " seedFire=" + SeedFire.ON + " (asked " + SeedFire.ASKED + ", farm " + Seed.ALLOWED + ")");

        // ---------------------------------------------------------------- flag
        check("F1 the constant follows its property (default off)", W44Fish.ON == on && "bots.fish.ladder".equals(W44Fish.FLAG));
        check("F2 defaults: every 5th choice, 15% of starts, 150 tiles, 28 fish, 200 gp reserve, 5,000 gp for a far trip",
                System.getProperty("bots.fish.ladder.every") != null || W44Fish.EVERY == 5 && W44Fish.WANT_PCT == 15 && W44Fish.REACH == 150 && W44Fish.TRIP == 28 && W44Fish.RESERVE == 200 && W44Fish.FAR_COINS == 5_000);

        // ---------------------------------------------------------------- off: every rule is the identity
        boolean[] all = {true, true, true, true, true, true, true};
        check("O1 off: the weight is untouched", W44Fish.weight(false, 0.0, true) == 0.0 && W44Fish.weight(false, 0.3, true) == 0.3);
        check("O2 off: no rung, the base trip", W44Fish.pickRung(false, 99, all, false) == -1 && W44Fish.trip(false, true, 0, 28) == 0);

        // ---------------------------------------------------------------- the ladder
        check("L1 rung by level: net 1-4, bait 5, fly 20, tuna 35, lobster 40, swordfish 50, shark 76", W44Fish.pickRung(true, 1, all, false) == 0 && W44Fish.pickRung(true, 4, all, false) == 0
                && W44Fish.pickRung(true, 5, all, false) == 1 && W44Fish.pickRung(true, 19, all, false) == 1 && W44Fish.pickRung(true, 20, all, false) == 2 && W44Fish.pickRung(true, 34, all, false) == 2
                && W44Fish.pickRung(true, 35, all, false) == 3 && W44Fish.pickRung(true, 39, all, false) == 3 && W44Fish.pickRung(true, 40, all, false) == 4 && W44Fish.pickRung(true, 49, all, true) == 4
                && W44Fish.pickRung(true, 50, all, false) == 5 && W44Fish.pickRung(true, 75, all, false) == 5 && W44Fish.pickRung(true, 76, all, false) == 6 && W44Fish.pickRung(true, 99, all, true) == 6);
        check("L2 the task names, levels and tools match the job rows and AfkTasks", String.join(",", W44Fish.RUNG_TASK).equals("NET,BAIT,LURE,HARPOON,CAGE,HARPOON,HARPOON")
                && sa.contains("level = task == AfkTasks.Task.NET ? 1 : task == AfkTasks.Task.BAIT ? 5 : task == AfkTasks.Task.LURE ? 20 : task == AfkTasks.Task.CAGE ? 40 : 35;")
                && sa.contains("final AfkTasks.Task[] W44_TASKS = {AfkTasks.Task.NET, AfkTasks.Task.BAIT, AfkTasks.Task.LURE, AfkTasks.Task.HARPOON, AfkTasks.Task.CAGE, AfkTasks.Task.HARPOON, AfkTasks.Task.HARPOON};")
                && afk.contains("\"Net\", ids(317, 321), ids(303))") && afk.contains("\"Bait\", ids(327, 345, 349), ids(307))") && afk.contains("\"Lure\", ids(335, 331), ids(309))")
                && afk.contains("\"Cage\", ids(377), ids(301))") && afk.contains("\"Harpoon\", ids(359, 371, 383), ids(311))")
                && java.util.Arrays.equals(W44Fish.TOOL, new int[]{303, 307, 309, 311, 301, 311, 311}) && java.util.Arrays.equals(W44Fish.BAIT, new int[]{0, 313, 314, 0, 0, 0, 0}));
        check("L3 from 50 lobster and swordfish turns alternate; with no cage seat it stays swordfish; sharks do not alternate", W44Fish.pickRung(true, 60, all, true) == 4 && W44Fish.pickRung(true, 60, all, false) == 5
                && W44Fish.pickRung(true, 60, new boolean[]{true, true, true, true, false, true, false}, true) == 5 && W44Fish.pickRung(true, 80, all, true) == 6);
        check("L4 stepped down: no shark row -> swordfish; nothing past fly in reach -> fly; a rung above the level is never taken",
                W44Fish.pickRung(true, 80, new boolean[]{true, true, true, true, true, true, false}, false) == 5 && W44Fish.pickRung(true, 80, new boolean[]{true, true, true, false, false, false, false}, true) == 2
                && W44Fish.pickRung(true, 20, new boolean[]{false, false, false, true, true, true, true}, false) == -1);
        check("L5 nothing in reach: no rung (refused, the turn waits)", W44Fish.pickRung(true, 99, new boolean[7], false) == -1 && W44Fish.pickRung(true, 99, null, false) == -1);
        check("L6 the lift only raises", W44Fish.weight(true, 0.0, true) == W44Fish.LIFT && W44Fish.weight(true, 99.0, true) == 99.0 && W44Fish.weight(true, 0.0, false) == 0.0 && W44Fish.LIFT > 10);

        // ---------------------------------------------------------------- reach
        check("H1 a spot within 150 tiles on this side of the sea is walked to; 151 is not (a poor bot)", W44Fish.reach(150, 150, false, 0, 120, 600, 5000, 4) == W44Fish.WALK && W44Fish.reach(151, 150, false, 0, 120, 600, 5000, 4) == W44Fish.NO);
        check("H2 across the sea: the boat when its boarding point is within 120 tiles, whatever the straight distance", W44Fish.reach(181, 150, true, 69, 120, 600, 5000, 4) == W44Fish.BOAT && W44Fish.reach(40, 150, true, 121, 120, 600, 5000, 4) == W44Fish.NO);
        check("H3 far trips: 5,000 gp and the harpoon rung or above; never for net, bait or fly", W44Fish.reach(400, 150, false, 0, 120, 5000, 5000, 3) == W44Fish.FAR && W44Fish.reach(400, 150, false, 0, 120, 4999, 5000, 6) == W44Fish.NO
                && W44Fish.reach(400, 150, false, 0, 120, 99_999, 5000, 2) == W44Fish.NO && W44Fish.reach(300, 150, true, 195, 120, 20_000, 5000, 4) == W44Fish.FAR);
        check("H4 the Musa Point dock is a cage and harpoon spot only with the property set, read without another class", afk.contains("if (Boolean.getBoolean(\"bots.fish.ladder\")) { Spot w44 = sp(\"" + W44Fish.KARA_NAME + "\", " + W44Fish.KARA_X + ", " + W44Fish.KARA_Y + "); SPOTS.put(Task.CAGE, new Spot[]{CATH_FISH, w44}); SPOTS.put(Task.HARPOON, new Spot[]{CATH_FISH, w44}); }")
                && count(afk, "W44Fish.ON") == 1 && afk.indexOf("bots.fish.ladder") > afk.indexOf("SPOTS.put(Task.HARPOON, new Spot[]{CATH_FISH});"));

        // ---------------------------------------------------------------- purse
        check("P1 2009 shop prices: lobster pot 20, every other tool 5; never under the guide price", W44Fish.toolPrice(4, 3) == 20 && W44Fish.toolPrice(0, 1) == 5 && W44Fish.toolPrice(3, 3) == 5 && W44Fish.toolPrice(3, 45) == 45
                && W44Fish.toolPriceOf(301, 0) == 20 && W44Fish.toolPriceOf(311, 3) == 5 && W44Fish.toolPriceOf(309, 0) == 5 && W44Fish.toolPriceOf(9999, 7) == 7);
        check("P2 a trip's cost: tool when not owned, missing bait at the guide price, both sea legs", W44Fish.cost(4, false, 3, 0, 0, 210) == 230 && W44Fish.cost(4, true, 3, 0, 0, 0) == 0
                && W44Fish.cost(2, false, 4, 0, 6, 0) == 5 + 80 * 6 && W44Fish.cost(2, true, 4, 50, 6, 0) == 30 * 6 && W44Fish.cost(1, true, 4, 200, 3, 0) == 0);
        check("P4 review 2: the sea legs are the boat out and the return at the teleport price (never under the boat); no boat, no fare", W44Fish.seaFares(true, 30, 180) == 210 && W44Fish.seaFares(true, 30, 100) == 130
                && W44Fish.seaFares(true, 30, 0) == 60 && W44Fish.seaFares(false, 30, 180) == 0 && W44Fish.seaFares(true, 30, 900) == 930);
        long kara = W44Fish.cost(4, false, 3, 0, 0, W44Fish.seaFares(true, 30, 180)); // pot 20 + boat 30 + teleport back 180
        check("P5 review 2: the Karamja rung is refused unless the purse covers tool + both legs + reserve (" + kara + " + 200)", kara == 230 && W44Fish.affords(430, kara, 200) && !W44Fish.affords(429, kara, 200)
                && W44Fish.affords(290, 80, 200) && !W44Fish.affords(290, kara, 200) && !W44Fish.affords(400 + 30, W44Fish.cost(4, false, 3, 0, 0, W44Fish.seaFares(true, 30, 400)), 200));
        check("P6 review 2: the turn budgets the return at payTeleport0's own price", sa.contains("W44Fish.seaFares(how == W44Fish.BOAT, AfkTasks.Runner.BOAT_FARE, Math.max(100, Ledger.price(563) + 3L * Ledger.price(556)))")
                && read(dir, "Ledger.java").contains("final long lawP = price(563), airP = price(556);") && read(dir, "Ledger.java").contains("long cost = Math.max(100, lawP + 3L * airP);"));
        int rl0 = afk.indexOf("        void relocate() {"), rl1 = afk.indexOf("if (best == null && !p.isArtificial() && questSpots == null && !questHold) best = foundSpot();");
        String rel = rl0 >= 0 && rl1 > rl0 ? afk.substring(rl0, rl1) : "";
        check("X1 review 1: relocate never picks a fishing spot across the sea (flag on only; inside the spot loop, before the distance is compared)", count(afk, "W44Fish.ON && task.kind == Kind.FISH && acrossSea(p.getLocation(), s2.at)) continue;") == 1
                && rel.indexOf("if (W44Fish.ON && task.kind == Kind.FISH && acrossSea(p.getLocation(), s2.at)) continue;") > rel.indexOf("for (Spot s2 : list) {") && rel.indexOf("acrossSea(p.getLocation(), s2.at)) continue;") < rel.indexOf("if (dist < d) { d = dist; best = s2; }")
                && afk.contains("static boolean acrossSea(Location from, Location to) {"));
        boolean afkStatic = false; for (String line : afk.split("\n")) { String t2 = line.trim(); if (t2.startsWith("static ") && t2.contains("W44Fish")) afkStatic = true; }
        check("X2 review 1: with one spot left on this side the old path runs (wait for respawns or end the trip); no static W44 field in AfkTasks", !afkStatic && rel.contains("if (triedSpots.contains(s2) || s2.at.getDistance(spot) < 12) continue;"));
        check("P3 the purse keeps the reserve", W44Fish.affords(280, 80, 200) && !W44Fish.affords(279, 80, 200) && W44Fish.affords(200, 0, 200));

        // ---------------------------------------------------------------- turns and volume
        int due = 0; for (int n = 1; n <= 100; n++) if (W44Fish.turnDue(n, 5, 3)) due++;
        check("T1 one choice in five is a turn (" + due + " of 100); every choice with every=1; never choice 0", due == 20 && W44Fish.turnDue(1, 1, 0) && W44Fish.turnDue(7, 1, 0) && !W44Fish.turnDue(0, 5, 0));
        int[] off = new int[5]; for (int b = 0; b < 200; b++) off[W44Fish.offset("Bot" + b, 5)]++;
        check("T2 the name offset spreads the fleet (" + java.util.Arrays.toString(off) + ") and is not the w42 offset for every bot", off[0] > 15 && off[1] > 15 && off[2] > 15 && off[3] > 15 && off[4] > 15 && W44Fish.offset(null, 5) == 0 && W44Fish.offset("x", 1) == 0);
        check("T3 the share cap: under 15% lifts, at 15% or with no starts yet it does not", W44Fish.under(14, 100, 15) && !W44Fish.under(15, 100, 15) && !W44Fish.under(0, 0, 15) && W44Fish.under(0, 1, 15));
        check("T4 a lifted trip is one pack; a bigger want is kept", W44Fish.trip(true, true, 0, 28) == 28 && W44Fish.trip(true, true, 40, 28) == 40 && W44Fish.trip(true, false, 0, 28) == 0);
        int fish = 0, starts = 0; // V: 60 bots x 20 choices, every 5th a turn while fishing is under 15%, 8% fishing by themselves
        for (int c = 1; c <= 20; c++) for (int b = 0; b < 60; b++) { starts++; boolean lifted = W44Fish.turnDue(c, 5, W44Fish.offset("Bot" + b, 5)) && W44Fish.under(fish, starts - 1, 15); if (lifted || (b * 31 + c * 7) % 25 < 2) fish++; }
        check("T5 fleet walk-through: " + fish + " fishing jobs of " + starts + " starts (at most 16%)", fish * 100 <= starts * 16 && fish * 100 >= starts * 10);

        // ---------------------------------------------------------------- economy: read from the source
        int t0 = sa.indexOf("Job w44Turn(boolean broke, long nowMs) {"), a0 = sa.indexOf("void w44Tool(Player p, Job job) {"), a1 = sa.indexOf("        boolean w42Pending; int w42Count;");
        String turn = t0 >= 0 && a0 > t0 ? sa.substring(t0, a0) : "", tool = a0 >= 0 && a1 > a0 ? sa.substring(a0, a1) : "";
        check("E1 a tool enters only after Ledger.consume == 1 or Wallet.pay succeeded, once", tool.contains("MarketBrain.stockOf(id) > 5 && Ledger.consume(p, id, 1, \"tool\") == 1) from = ") && tool.contains("else if (Ledger.Wallet.pay(p, W44Fish.toolPriceOf(id, MarketBrain.value(id)))) from = ")
                && tool.contains("if (from == null) { W44Fish.toolPoor++; return; }") && count(tool, "packOrBank(p, new Item(id))") == 1 && tool.indexOf("packOrBank(p, new Item(id))") > tool.indexOf("if (from == null)"));
        check("E2 no coins made, no ledger supply, nothing removed or created in the turn or the tool path", !(turn + tool).contains("Wallet.add") && !(turn + tool).contains("Wallet.give") && !(turn + tool).contains("Ledger.supply") && !(turn + tool).contains("new Item(995")
                && !(turn + tool).contains(".remove(") && !turn.contains("new Item(") && !turn.contains("Wallet.pay") && !turn.contains("Ledger.consume"));
        StringBuilder code = new StringBuilder(); for (String line : w.split("\n")) { String t = line.trim(); if (t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue; int c = line.indexOf(" // "); code.append(c >= 0 ? line.substring(0, c) : line).append('\n'); }
        String wc = code.toString();
        check("E3 the rules class has no RNG, no engine import and no item or coin call (comments aside)", !wc.contains("Random") && !wc.contains("RNG") && !wc.contains("import core.") && !wc.contains("Ledger.") && !wc.contains("getBank") && wc.contains("static int pickRung("));
        check("E4 the catch takes the base path: the only runner switch is no cooking stop from Karamja", count(sa, "W44Fish.ON && r.") == 1 && !sa.contains("W44Fish.ON) r.") && !sa.contains("W44Fish.ON) { r.")
                && sa.contains("if (W44Fish.ON && r.cookHaul && errandFor == null && AfkTasks.Runner.karamja(spotAt)) r.cookHaul = false;"));

        // ---------------------------------------------------------------- wiring: every hook behind the flag
        boolean gated = true;
        for (String line : sa.split("\n")) {
            String t = line.trim();
            if (!t.contains("W44Fish.") && !t.contains("w44Turn(") && !t.contains("w44Tool(") && !t.contains("w44Is(")) continue;
            if (t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue;
            int here = sa.indexOf(t);
            if (here >= sa.indexOf("boolean w44Is(Job job) {") && here < a1) continue; // the helper bodies (called only from gated hooks)
            if (!(t.startsWith("if (W44Fish.ON") || t.startsWith("Job w44J = null; if (W44Fish.ON) {"))) { gated = false; System.out.println("[TestW44Fish] ungated: " + t.substring(0, Math.min(140, t.length()))); }
        }
        check("W1 every W44 statement in SmartAdventurers starts behind W44Fish.ON", gated);
        check("W2 seven hooks: turn, lift, tool, trip, cook, start line (+ the hourly line in MarketBrain)", count(sa, "if (W44Fish.ON") == 6 && count(sa, "if (W44Fish.ON) { w44Want = null; w44J = w44Turn(broke, nowMs); w44Want = w44J; }") == 1 && count(mb, "if (W44Fish.ON) TIMER.schedule(") == 1);
        int lift = sa.indexOf("if (W44Fish.ON && w44J != null && j == w44J) weight = W44Fish.weight(true, weight, true);"), skip = sa.indexOf("if (weight <= 0 && !(broke && coinJob)"), rng = sa.indexOf("double score = weight / (1 + dist / 150.0) * (0.8 + RNG.nextDouble() * 0.4);");
        check("W3 the lift sits after the w42 lift, before the zero-weight skip and the score's RNG draw", lift > sa.indexOf("weight = W42Wc.weight(true, weight, true);") && lift < skip && skip < rng);
        check("W4 the turn: refused for a broke bot, a crew, an order; no RNG; cap, seats, blacklist, reach, purse and gate read", turn.contains("if (broke || crew != null || errandFor != null || deliverTo != null) return null;") && !turn.contains("RNG")
                && turn.contains("W44Fish.under(W44Fish.fishPicks, W44Fish.picks, W44Fish.WANT_PCT)") && turn.contains("(W5aSkills.SHARK ? crowdJob(row) : crowd(row.task)) + 1 > capacity(row)") && turn.contains("blacklist.getOrDefault(row.label(), 0L) > nowMs")
                && turn.contains("Gates.canEnter(bot, x.at)") && turn.contains("W44Fish.reach(") && turn.contains("if (!W44Fish.affords(coins, cost, W44Fish.RESERVE)) continue;") && turn.contains("SeedFire.has(bot, W44Fish.FLAG) ? 1 : W44Fish.EVERY")
                && turn.contains("if (shark && !W5aSkills.SHARK || guildPoor && i >= W44Fish.RUNG_FAR) continue;"));
        check("W5 the turn is spent only when the ladder job starts (no loop: a refused turn leaves the normal choice)", count(sa, "w44Pending = false;") == 1 && sa.contains("if (fish44 && errandFor == null && w44Is(job)) { w44Pending = false; w44Alt++;") && sa.contains("} w44Want = null; } // w44-fish"));
        check("W6 the tool hook: fishing jobs without their tool, never an order, exceptions caught, before the old purchase line", sa.contains("if (W44Fish.ON && job.hunt == null && job.task.kind == AfkTasks.Kind.FISH && job.task.tools != null && errandFor == null && !AfkTasks.hasAny(p, job.task.tools)) try { w44Tool(p, job); } catch (Throwable t)")
                && sa.indexOf("try { w44Tool(p, job); }") < sa.indexOf("if (job.task.tools != null && job.task.tools != AfkTasks.AXES && job.task.tools != AfkTasks.PICKAXES && !AfkTasks.hasAny(p, job.task.tools)) {"));
        int b0 = sa.indexOf(" class Brain"), cj = sa.indexOf("Job chooseJob() { boolean f = false;");
        boolean noStatic = true; for (String line : sa.split("\n")) { String t = line.trim(); if ((t.startsWith("static ") || t.startsWith("private static ") || t.startsWith("final static ")) && (t.contains("W44") || t.contains("w44"))) noStatic = false; }
        check("I1 class init: no static W44 field or block in SmartAdventurers or MarketBrain (the task table is a local of w44Turn); the fields are instance fields of Brain",
                noStatic && b0 > 0 && cj > b0 && sa.contains("        boolean w44Pending; int w44Count, w44Alt, w44Rung = -1; Job w44Want;") && !mb.contains("static final boolean W44") && count(mb, "W44Fish.") == 2);

        // ---------------------------------------------------------------- the log lines and the fire regexes
        Pattern fire = Pattern.compile("^\\[W44\\] ladder .+ fishes (shrimp|bait|fly|tuna|lobster|swordfish|shark) at .+ \\(Fishing \\d+, fish picks \\d+/\\d+\\)");
        Pattern toolRe = Pattern.compile("^\\[W44\\] tool .+ buys a .+ for \\d+ gp at (the Exchange|a shop) \\(Fishing \\d+\\)");
        Pattern hour = Pattern.compile("^\\[W44\\] on=.*\\bstarts=(\\d+)");
        boolean names = true; for (String n : W44Fish.RUNG_NAME) if (!fire.matcher("[W44] ladder A b fishes " + n + " at the Musa Point fishing dock (Fishing 55, fish picks 3/41)").find()) names = false;
        check("R1 the fire regex matches the start line the source prints, for every rung name", names
                && sa.contains("System.out.println(\"[W44] ladder \" + p.getUsername() + \" fishes \" + (w44Rung >= 0 ? W44Fish.RUNG_NAME[w44Rung] : job.task.key) + \" at \" + spotName + \" (Fishing \" + p.getSkills().getStaticLevel(Skills.FISHING) + \", fish picks \" + W44Fish.fishPicks + \"/\" + W44Fish.picks + \")\");"));
        check("R2 the tool regex matches the purchase line", toolRe.matcher("[W44] tool Jizt buys a lobster pot for 20 gp at a shop (Fishing 55)").find()
                && sa.contains("\"[W44] tool \" + p.getUsername() + \" buys a \" + MarketBrain.name(id).toLowerCase(Locale.ROOT) + \" for \" + paid + \" gp at \" + from + \" (Fishing \" + lvl + \")\""));
        W44Fish.picked(false); W44Fish.picked(true); W44Fish.started(4, true, false); W44Fish.started(6, false, true); W44Fish.bought(20);
        String ln = W44Fish.line(); java.util.regex.Matcher hm = hour.matcher(ln);
        check("R3 the hourly counter line: " + ln, hm.find() && Integer.parseInt(hm.group(1)) == 2 && ln.contains("byRung=shrimp:0,bait:0,fly:0,tuna:0,lobster:1,swordfish:0,shark:1") && ln.contains(" kara=1 far=1 tools=1 toolSpent=20 toolPoor=0") && ln.contains(" picks=2 fishPicks=1 "));

        // ---------------------------------------------------------------- the seed (farm worlds only)
        int FISHING = core.game.node.entity.skill.Skills.FISHING;
        SeedFire.Recipe r = SeedFire.find("fish.ladder");
        check("S1 SeedFire knows bots.fish.ladder (short name too)", r != null && r == SeedFire.find("bots.fish.ladder") && r.name.equals(W44Fish.FLAG));
        Fake f = new Fake(); f.coins = 37; String got = r == null ? "" : SeedFire.give(f, r);
        check("S2 the seeded state: Fishing 55, 3,000 gp, no tool, Draynor bank (" + got.trim() + ")", f.lv[FISHING] == 55 && f.coins == 3_000 && f.bank(301) == 0 && f.bank(311) == 0 && f.at != null && f.at[0] == 3093 && f.at[1] == 3243);
        // From Draynor bank (3093,3243): Musa Point dock 181 tiles straight, across the sea, the Port Sarim seamen (3028,3220) 69 tiles; Draynor net/bait 16; the Lumbridge river (3239,3244) 146.
        double dock = Math.hypot(3093 - W44Fish.KARA_X, 3243 - W44Fish.KARA_Y), seamen = Math.hypot(3093 - 3028, 3243 - 3220), lum = Math.hypot(3239 - 3093, 3244 - 3243);
        boolean[] ok = new boolean[7];
        ok[0] = W44Fish.reach(16, W44Fish.REACH, false, 0, 120, f.coins, W44Fish.FAR_COINS, 0) != W44Fish.NO && W44Fish.affords(f.coins, W44Fish.cost(0, false, 1, 0, 0, 0), W44Fish.RESERVE);
        ok[1] = W44Fish.reach(16, W44Fish.REACH, false, 0, 120, f.coins, W44Fish.FAR_COINS, 1) != W44Fish.NO && W44Fish.affords(f.coins, W44Fish.cost(1, false, 5, 0, 4, 0), W44Fish.RESERVE);
        ok[2] = W44Fish.reach(lum, W44Fish.REACH, false, 0, 120, f.coins, W44Fish.FAR_COINS, 2) != W44Fish.NO && W44Fish.affords(f.coins, W44Fish.cost(2, false, 5, 0, 10, 0), W44Fish.RESERVE);
        for (int i = 3; i <= 5; i++) { int how = W44Fish.reach(dock, W44Fish.REACH, true, seamen, 120, f.coins, W44Fish.FAR_COINS, i); ok[i] = how == W44Fish.BOAT && W44Fish.affords(f.coins, W44Fish.cost(i, false, 3, 0, 0, W44Fish.seaFares(true, 30, 400)), W44Fish.RESERVE); }
        check("S3 proven to trigger: the seeded bot is not broke, every choice is a turn, the share is open, and from Draynor bank it reaches Musa Point by boat (dock " + (int) dock + ", seamen " + (int) seamen + " tiles) and pays pot, harpoon, the boat and a 400 gp teleport back: swordfish, then lobster",
                f.coins >= 400 && W44Fish.turnDue(1, 1, 0) && W44Fish.under(0, 1, W44Fish.WANT_PCT) && ok[3] && ok[4] && ok[5] && W44Fish.pickRung(true, f.lv[FISHING], ok, false) == 5 && W44Fish.pickRung(true, f.lv[FISHING], ok, true) == 4);
        boolean[] full = ok.clone(); full[3] = false; full[4] = false; full[5] = false;
        check("S4 with the dock's seats taken the seeded bot steps down to fly at the Lumbridge river (" + (int) lum + " tiles), then bait and net at Draynor", ok[0] && ok[1] && ok[2] && W44Fish.pickRung(true, 55, full, false) == 2
                && W44Fish.pickRung(true, 55, new boolean[]{true, true, false, false, false, false, false}, false) == 1);
        SeedFire.Recipe[] act = {r};
        int in = 0; for (int b = 0; b < 75; b++) if (SeedFire.hasFor("Bot" + b, W44Fish.FLAG, act, 20)) in++;
        check("S5 20% of a 75-bot world is picked by name hash (" + in + "), nobody for another switch or an empty list", in >= 8 && in <= 24 && !SeedFire.hasFor("Bot1", "bots.wc.ladder", act, 100) && !SeedFire.hasFor("Bot1", W44Fish.FLAG, new SeedFire.Recipe[0], 100) && SeedFire.hasFor("Bot1", W44Fish.FLAG, act, 100));
        boolean asked = System.getProperty("smartbots.seed.fire") != null;
        boolean mine = false; for (SeedFire.Recipe x : SeedFire.ACTIVE) if (x.name.equals(W44Fish.FLAG)) mine = true;
        check("S6 refused off the farm: has(null) false; the recipe is active only when asked for on a farm world (asked " + asked + ", farm " + Seed.ALLOWED + ", active " + mine + ")",
                !SeedFire.has(null, W44Fish.FLAG) && SeedFire.ON == (asked && Seed.ALLOWED) && (!mine || SeedFire.ON) && (SeedFire.ON || SeedFire.ACTIVE.length == 0));

        System.out.println("[TestW44Fish] " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
