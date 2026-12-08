package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w42-wc (the test notes): -Dbots.wc.ladder, default off. Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW42Wc <addons-src>/content/custom
 * Run it bare (flag off), with -Dbots.wc.ladder=true, with the farm markers plus -Dsmartbots.seed.fire=wc.ladder (seeded),
 * and with the seed flag but no farm markers (refused). The pure rules (W42Wc, SeedFire) are called; the wiring is read
 * from the source (SmartAdventurers cannot class-init outside a world), including that each hook sits behind the flag.
 */
public final class TestW42Wc {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW42Wc] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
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
        String sa = read(dir, "SmartAdventurers.java"), mb = read(dir, "MarketBrain.java"), w = read(dir, "W42Wc.java");
        boolean on = Boolean.getBoolean("bots.wc.ladder");
        System.out.println("[TestW42Wc] flags: wcLadder=" + on + " seedFire=" + SeedFire.ON + " (asked " + SeedFire.ASKED + ", farm " + Seed.ALLOWED + ")");

        // ---------------------------------------------------------------- flag
        check("F1 the constant follows its property (default off)", W42Wc.ON == on && "bots.wc.ladder".equals(W42Wc.FLAG));
        check("F2 defaults: every 5th choice, 10% of starts, 150 tiles, 28 logs, 400 gp reserve", System.getProperty("bots.wc.ladder.every") != null || W42Wc.EVERY == 5 && W42Wc.WANT_PCT == 10 && W42Wc.REACH == 150 && W42Wc.TRIP == 28 && W42Wc.RESERVE == 400);

        // ---------------------------------------------------------------- off: every rule is the identity
        check("O1 off: the weight is untouched", W42Wc.weight(false, 0.0, true) == 0.0 && W42Wc.weight(false, 0.3, true) == 0.3);
        check("O2 off: no tier, no axe, the base trip", W42Wc.pickTier(false, 99, new boolean[]{true, true, true, true, true}) == -1
                && W42Wc.axeToBuy(false, 0, 99, 1_000_000, new int[6], 0) == -1 && W42Wc.trip(false, true, 0, 28) == 0);

        // ---------------------------------------------------------------- the tree ladder
        boolean[] all = {true, true, true, true, true};
        check("L1 tree by level: normal 1-14, oak 15, willow 30, maple 45, yew 60+", W42Wc.pickTier(true, 1, all) == 0 && W42Wc.pickTier(true, 14, all) == 0 && W42Wc.pickTier(true, 15, all) == 1
                && W42Wc.pickTier(true, 29, all) == 1 && W42Wc.pickTier(true, 30, all) == 2 && W42Wc.pickTier(true, 44, all) == 2 && W42Wc.pickTier(true, 45, all) == 3
                && W42Wc.pickTier(true, 59, all) == 3 && W42Wc.pickTier(true, 60, all) == 4 && W42Wc.pickTier(true, 99, all) == 4);
        check("L2 the task names and levels match the job rows (treeLevel)", String.join(",", W42Wc.TIER_TASK).equals("TREE,OAK,WILLOW,MAPLE,YEW")
                && sa.contains("case OAK: return 15; case WILLOW: return 30; case MAPLE: return 45; case YEW: return 60;")
                && sa.contains("final AfkTasks.Task[] W42_TASKS = {AfkTasks.Task.TREE, AfkTasks.Task.OAK, AfkTasks.Task.WILLOW, AfkTasks.Task.MAPLE, AfkTasks.Task.YEW};"));
        check("L3 no maple or yew in reach: a level 61 bot steps down to willow", W42Wc.pickTier(true, 61, new boolean[]{true, true, true, false, false}) == 2);
        check("L4 a tier above the level is never taken, whatever is in reach", W42Wc.pickTier(true, 20, new boolean[]{false, false, true, true, true}) == -1);
        check("L5 nothing in reach: no tier (refused, the turn waits)", W42Wc.pickTier(true, 99, new boolean[5]) == -1 && W42Wc.pickTier(true, 99, null) == -1);
        check("L6 the lift only raises: a ladder row gets LIFT, a better weight and other rows are untouched",
                W42Wc.weight(true, 0.0, true) == W42Wc.LIFT && W42Wc.weight(true, 99.0, true) == 99.0 && W42Wc.weight(true, 0.0, false) == 0.0 && W42Wc.LIFT > 10);

        // ---------------------------------------------------------------- turns and volume
        int due = 0; for (int n = 1; n <= 100; n++) if (W42Wc.turnDue(n, 5, 3)) due++;
        check("V1 one choice in five is a wood turn, by counter", due == 20 && W42Wc.turnDue(2, 5, 3) && !W42Wc.turnDue(3, 5, 3) && !W42Wc.turnDue(0, 5, 0));
        int o = W42Wc.offset("Lady2022", 5);
        check("V2 the offset is the bot's own, stable, inside 0..every-1, and case-blind", o >= 0 && o < 5 && o == W42Wc.offset("lady2022", 5) && W42Wc.offset("x", 1) == 0 && W42Wc.offset(null, 5) == 0);
        check("V3 a seeded bot (every 1) turns at every choice", W42Wc.turnDue(1, 1, 0) && W42Wc.turnDue(2, 1, 0) && W42Wc.turnDue(77, 1, 0));
        check("V4 the share cap: under 10% of starts lifts, at 10% it does not; nothing at boot", W42Wc.under(9, 100, 10) && !W42Wc.under(10, 100, 10) && !W42Wc.under(0, 0, 10) && W42Wc.under(0, 1, 10));
        check("V5 a lifted trip is a pack (28) when the market wants less, the market's figure when it wants more", W42Wc.trip(true, true, 0, 28) == 28 && W42Wc.trip(true, true, 40, 28) == 40 && W42Wc.trip(true, false, 0, 28) == 0);
        // a fleet walk-through: 60 bots, 20 choices each, cap 10%
        int picks = 0, tree = 0;
        for (int round = 1; round <= 20; round++) for (int b = 0; b < 60; b++) {
            boolean lift = W42Wc.turnDue(round, 5, W42Wc.offset("bot" + b, 5)) && W42Wc.under(tree, picks, 10);
            picks++; if (lift) tree++;
        }
        check("V6 60 bots x 20 choices: log jobs land at 9-10% of starts (" + tree + "/" + picks + ")", tree * 100 >= picks * 9 && tree * 100 <= picks * 10 + 100);

        // ---------------------------------------------------------------- axes
        int[] g0 = new int[6];
        check("A1 axe tiers: bronze..rune 0..5, black as steel, dragon above rune, others none", W42Wc.axeTier(1351) == 0 && W42Wc.axeTier(1349) == 1 && W42Wc.axeTier(1353) == 2 && W42Wc.axeTier(1355) == 3
                && W42Wc.axeTier(1357) == 4 && W42Wc.axeTier(1359) == 5 && W42Wc.axeTier(1361) == 2 && W42Wc.axeTier(6739) == 6 && W42Wc.axeTier(1265) == -1);
        check("A2 axe by level: iron 1, steel 6, mithril 21, adamant 31, rune 41", W42Wc.bestUsable(1) == 1 && W42Wc.bestUsable(5) == 1 && W42Wc.bestUsable(6) == 2 && W42Wc.bestUsable(20) == 2 && W42Wc.bestUsable(21) == 3
                && W42Wc.bestUsable(31) == 4 && W42Wc.bestUsable(40) == 4 && W42Wc.bestUsable(41) == 5 && W42Wc.bestUsable(99) == 5);
        check("A3 the 2009 shop prices; never under the guide price", W42Wc.price(0, 0) == 16 && W42Wc.price(1, 0) == 56 && W42Wc.price(2, 0) == 200 && W42Wc.price(3, 0) == 520 && W42Wc.price(4, 0) == 1280
                && W42Wc.price(5, 0) == 12800 && W42Wc.price(5, 20000) == 20000 && W42Wc.price(2, 150) == 200);
        check("A4 level 61 with 20,000 gp and a bronze axe buys the rune axe", W42Wc.axeToBuy(true, 0, 61, 20_000, g0, 400) == 5);
        check("A5 the purse decides: 13,199 gp buys adamant, 13,200 rune; 1,679 mithril; 599 iron; 455 nothing", W42Wc.axeToBuy(true, 0, 61, 13_199, g0, 400) == 4 && W42Wc.axeToBuy(true, 0, 61, 13_200, g0, 400) == 5
                && W42Wc.axeToBuy(true, 0, 61, 1_679, g0, 400) == 3 && W42Wc.axeToBuy(true, 0, 61, 599, g0, 400) == 1 && W42Wc.axeToBuy(true, 0, 61, 455, g0, 400) == -1);
        check("A6 the level decides: Woodcutting 20 with a full purse stops at steel, 30 at mithril", W42Wc.axeToBuy(true, 0, 20, 1_000_000, g0, 400) == 2 && W42Wc.axeToBuy(true, 0, 30, 1_000_000, g0, 400) == 3);
        check("A7 refused: best axe owned (rune, dragon), black owned and only steel usable, no axe at all", W42Wc.axeToBuy(true, 5, 99, 1_000_000, g0, 400) == -1 && W42Wc.axeToBuy(true, 6, 99, 1_000_000, g0, 400) == -1
                && W42Wc.axeToBuy(true, 2, 20, 1_000_000, g0, 400) == -1 && W42Wc.axeToBuy(true, -1, 99, 1_000_000, g0, 400) == -1);
        check("A8 a dear guide price is what is paid and checked (rune at 15,000 needs 15,400)", W42Wc.axeToBuy(true, 4, 61, 15_399, new int[]{0, 0, 0, 0, 0, 15_000}, 400) == -1 && W42Wc.axeToBuy(true, 4, 61, 15_400, new int[]{0, 0, 0, 0, 0, 15_000}, 400) == 5);
        check("A9 never an upgrade to the same or a lower tier (no buy loop)", W42Wc.axeToBuy(true, 3, 25, 1_000_000, g0, 400) == -1 && W42Wc.axeToBuy(true, 4, 25, 1_000_000, g0, 400) == -1);

        check("A10 the Exchange branch keeps the reserve at the ledger price: 13,199 gp does not pay 12,800 + 400, 13,200 does", !W42Wc.keeps(13_199, 12_800, 400) && W42Wc.keeps(13_200, 12_800, 400) && !W42Wc.keeps(400, 0, 400));
        int br0 = sa.indexOf("static final class Brain extends Script {"), statics = 0; String brain = br0 >= 0 ? sa.substring(br0) : "";
        for (String line : brain.split("\n")) { String x = line.trim(); if (x.startsWith("static ") && x.contains("w42") || x.startsWith("static ") && x.contains("W42")) statics++; }
        check("I1 static-init fix: no static W42 field or block in SmartAdventurers (Brain's class init is train-81's; the task table is a local of w42Turn)", statics == 0 && !sa.contains("static final AfkTasks.Task[] W42_TASKS") && count(sa, "W42_TASKS = {") == 1);
        // ---------------------------------------------------------------- economy: read from the source
        int a0 = sa.indexOf("void w42Axe(Player p) {"), a1 = sa.indexOf("Job chooseJob() { boolean f = false;");
        String axe = a0 >= 0 && a1 > a0 ? sa.substring(a0, a1) : "";
        check("E1 an axe enters only after Ledger.consume == 1 or Wallet.pay succeeded", axe.contains("&& W42Wc.keeps(coins, Ledger.price(id), W42Wc.RESERVE) && Ledger.consume(p, id, 1, \"tool\") == 1) from = ") && axe.contains("MarketBrain.stockOf(id) > 5 &&") && axe.contains("else if (Ledger.Wallet.pay(p, W42Wc.price(t, guide[t]))) from = ")
                && axe.contains("if (from != null) {") && count(axe, "packOrBank(p, new Item(id))") == 1 && axe.indexOf("packOrBank(p, new Item(id))") > axe.indexOf("if (from != null) {"));
        check("E2 no coins made, no ledger supply, nothing deleted without a matching add", !axe.contains("Wallet.add") && !axe.contains("Ledger.supply") && !axe.contains("new Item(995") && !axe.contains("addCoins")
                && count(axe, ".remove(") == 2 && axe.contains("p.getBank().remove(new Item(W42Wc.AXE[inBank], 1))) { if (p.getInventory().add(new Item(W42Wc.AXE[inBank], 1)))") && axe.contains("else p.getBank().add(new Item(W42Wc.AXE[inBank], 1));")
                && axe.contains("if (n > 0 && p.getBank().add(new Item(W42Wc.AXE[i], n))) p.getInventory().remove(new Item(W42Wc.AXE[i], n));"));
        StringBuilder code = new StringBuilder(); for (String line : w.split("\n")) { String t = line.trim(); if (t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue; int c = line.indexOf(" // "); code.append(c >= 0 ? line.substring(0, c) : line).append('\n'); }
        String wc = code.toString();
        check("E3 the rules class has no RNG, no engine import and no item or coin call (comments aside)", !wc.contains("Random") && !wc.contains("RNG") && !wc.contains("import core.") && !wc.contains("Ledger.") && !wc.contains("getBank") && wc.contains("static int axeToBuy("));
        check("E4 the logs take the base path (no sell/vanish/drop switch on a ladder trip)", !sa.contains("W42Wc.ON) r.") && !sa.contains("W42Wc.ON) { r.") && count(sa, "w42") > 10);

        // ---------------------------------------------------------------- wiring: every hook behind the flag
        boolean gated = true;
        for (String line : sa.split("\n")) {
            String t = line.trim();
            if (!t.contains("W42Wc.") && !t.contains("w42Turn(") && !t.contains("w42Axe(")) continue;
            if (t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue;
            int b0 = sa.indexOf("AfkTasks.Task w42Turn(boolean broke, long nowMs) {"), here = sa.indexOf(t);
            if (here >= b0 && here < a1) continue; // the two helper bodies (called only from gated hooks)
            if (!(t.startsWith("if (W42Wc.ON") || t.startsWith("AfkTasks.Task w42T = null; if (W42Wc.ON) {"))) { gated = false; System.out.println("[TestW42Wc] ungated: " + t.substring(0, Math.min(140, t.length()))); }
        }
        check("W1 every W42 statement in SmartAdventurers starts behind W42Wc.ON", gated);
        check("W2 six hooks: turn, lift, axe, trip, start line (+ the hourly line in MarketBrain)", count(sa, "if (W42Wc.ON") == 5 && count(sa, "if (W42Wc.ON) { w42Want = null; w42T = w42Turn(broke, nowMs);") == 1 && count(mb, "if (W42Wc.ON) TIMER.schedule(") == 1);
        int lift = sa.indexOf("if (W42Wc.ON && w42T != null && j.hunt == null && j.task == w42T) weight = W42Wc.weight(true, weight, true);"), skip = sa.indexOf("if (weight <= 0 && !(broke && coinJob)"), rng = sa.indexOf("double score = weight / (1 + dist / 150.0) * (0.8 + RNG.nextDouble() * 0.4);");
        check("W3 the lift sits after the w36 floor, before the zero-weight skip and the score's RNG draw", lift > sa.indexOf("weight = w36Weight(j, weight, nowMs);") && lift < skip && skip < rng);
        int t0 = sa.indexOf("AfkTasks.Task w42Turn(boolean broke, long nowMs) {"); String turn = t0 >= 0 && a0 > t0 ? sa.substring(t0, a0) : "";
        check("W4 the turn: refused for a broke bot, a crew, an order; no RNG; cap, seats, blacklist, reach and gate read", turn.contains("if (broke || crew != null || errandFor != null || deliverTo != null) return null;") && !turn.contains("RNG")
                && turn.contains("W42Wc.under(W42Wc.treePicks, W42Wc.picks, W42Wc.WANT_PCT)") && turn.contains("crowd(W42_TASKS[i]) + 1 > capacity(row)") && turn.contains("blacklist.getOrDefault(row.label(), 0L) > nowMs")
                && turn.contains("<= W42Wc.REACH && Gates.canEnter(bot, x.at)") && turn.contains("SeedFire.has(bot, W42Wc.FLAG) ? 1 : W42Wc.EVERY"));
        check("W5 the turn is spent only when the ladder job starts (no loop: a refused turn leaves the normal choice)", count(sa, "w42Pending = false;") == 1 && sa.contains("if (tree42 && w42Want == job.task && errandFor == null) { w42Pending = false; W42Wc.started(job.task.name());")
                && sa.contains("} w42Want = null; } // w42-wc"));
        check("W6 the axe hook: tree jobs only, never an order, exceptions caught", sa.contains("if (W42Wc.ON && job.hunt == null && job.task.tools == AfkTasks.AXES && errandFor == null) try { w42Axe(p); } catch (Throwable t)"));

        // ---------------------------------------------------------------- the log lines and the fire regexes
        Pattern fire = Pattern.compile("^\\[W42\\] ladder .+ cuts (tree|oak|willow|maple|yew) at .+ \\(Woodcutting \\d+, log picks \\d+/\\d+\\)");
        Pattern axeRe = Pattern.compile("^\\[W42\\] axe .+ buys an? .+ axe for \\d+ gp at (the Exchange|a shop) \\(Woodcutting \\d+");
        Pattern hour = Pattern.compile("^\\[W42\\] on=.*\\bstarts=(\\d+)");
        check("R1 the fire regex matches the start line the source prints", fire.matcher("[W42] ladder Iron Lungsta cuts yew at the Lumbridge yews (Woodcutting 61, log picks 3/41)").find()
                && sa.contains("System.out.println(\"[W42] ladder \" + p.getUsername() + \" cuts \" + job.task.key + \" at \" + spotName + \" (Woodcutting \" + p.getSkills().getStaticLevel(Skills.WOODCUTTING) + \", log picks \" + W42Wc.treePicks + \"/\" + W42Wc.picks + \")\");"));
        check("R2 the axe regex matches the purchase line", axeRe.matcher("[W42] axe Jizt buys a rune axe for 12800 gp at a shop (Woodcutting 61, had tier 0)").find()
                && sa.contains("\"[W42] axe \" + p.getUsername() + \" buys a \" + MarketBrain.name(id).toLowerCase(Locale.ROOT) + \" for \" + paid + \" gp at \" + from + \" (Woodcutting \""));
        W42Wc.picked(false); W42Wc.picked(true); W42Wc.started("YEW"); W42Wc.started("WILLOW"); W42Wc.bought(12800);
        String ln = W42Wc.line(); java.util.regex.Matcher hm = hour.matcher(ln);
        check("R3 the hourly counter line: " + ln, hm.find() && Integer.parseInt(hm.group(1)) == 2 && ln.contains("byTier=tree:0,oak:0,willow:1,maple:0,yew:1") && ln.contains(" axes=1 axeSpent=12800") && ln.contains(" picks=2 treePicks=1 "));

        // ---------------------------------------------------------------- the seed (farm worlds only)
        SeedFire.Recipe r = SeedFire.find("wc.ladder");
        check("S1 SeedFire knows bots.wc.ladder (short name too)", r != null && r == SeedFire.find("bots.wc.ladder") && r.name.equals(W42Wc.FLAG));
        Fake f = new Fake(); f.coins = 37; String got = r == null ? "" : SeedFire.give(f, r);
        check("S2 the seeded state: Woodcutting 61, a bronze axe, 20,000 gp, Draynor bank (" + got.trim() + ")", f.lv[core.game.node.entity.skill.Skills.WOODCUTTING] == 61 && f.bank(1351) == 1 && f.coins == 20_000 && f.at != null && f.at[0] == 3093 && f.at[1] == 3243);
        boolean broke = f.coins < 400;
        boolean[] draynor = {true, true, true, false, false}; // trees, oaks, willows within 150 tiles of Draynor bank; maple (Seers) is not; yews depend on trees2
        int tier = W42Wc.pickTier(true, f.lv[core.game.node.entity.skill.Skills.WOODCUTTING], draynor);
        check("S3 proven to trigger: the seeded bot is not broke, every choice is a turn, its tier at Draynor is willow or better, and it buys the rune axe",
                !broke && W42Wc.turnDue(1, 1, 0) && tier >= 2 && W42Wc.under(0, 1, W42Wc.WANT_PCT) && W42Wc.axeToBuy(true, W42Wc.axeTier(1351), 61, f.coins, g0, W42Wc.RESERVE) == 5);
        SeedFire.Recipe[] act = {r};
        int in = 0; for (int b = 0; b < 75; b++) if (SeedFire.hasFor("Bot" + b, W42Wc.FLAG, act, 20)) in++;
        check("S4 20% of a 75-bot world is picked by name hash (" + in + "), nobody for another switch or an empty list", in >= 8 && in <= 24 && !SeedFire.hasFor("Bot1", "bots.wc.power", act, 100) && !SeedFire.hasFor("Bot1", W42Wc.FLAG, new SeedFire.Recipe[0], 100) && SeedFire.hasFor("Bot1", W42Wc.FLAG, act, 100));
        boolean asked = System.getProperty("smartbots.seed.fire") != null;
        boolean mine = false; for (SeedFire.Recipe x : SeedFire.ACTIVE) if (x.name.equals(W42Wc.FLAG)) mine = true;
        check("S5 refused off the farm: has(null) false; the recipe is active only when asked for on a farm world (asked " + asked + ", farm " + Seed.ALLOWED + ", active " + mine + ")",
                !SeedFire.has(null, W42Wc.FLAG) && SeedFire.ON == (asked && Seed.ALLOWED) && (!mine || SeedFire.ON) && (SeedFire.ON || SeedFire.ACTIVE.length == 0));

        System.out.println("[TestW42Wc] " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
