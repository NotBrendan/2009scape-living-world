package content.custom;

import content.global.skill.slayer.Master;
import content.global.skill.slayer.Tasks;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w47-slayer (the test notes): -Dbots.slayer.ladder, default off. Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW47Slayer <addons-src>/content/custom
 * Run it bare (flag off), with -Dbots.slayer.ladder=true, with the farm markers plus -Dsmartbots.seed.fire=slayer.ladder
 * (seeded), and with the seed flag but no farm markers (refused). The pure rules (W47Slayer, SeedFire) and the engine's own
 * Master / Tasks tables are called; the wiring is read from the source (Slayer and SmartAdventurers cannot class-init outside a
 * world), including that every hook sits behind the flag.
 */
public final class TestW47Slayer {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW47Slayer] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static boolean all(String src, String... parts) { for (String p : parts) if (!src.contains(p)) { System.out.println("[TestW47Slayer] missing: " + p); return false; } return true; }
    static int intField(Object o, String f) throws Exception { Field x = o.getClass().getDeclaredField(f); x.setAccessible(true); return x.getInt(o); }

    static final class Fake implements SeedFire.Target {
        final int[] lv = new int[30]; final java.util.Map<Integer, Integer> bank = new java.util.HashMap<>(); long coins; int[] at; final java.util.List<String> quests = new java.util.ArrayList<>();
        public int level(int s) { return lv[s]; } public void raise(int s, int l) { lv[s] = l; }
        public int bank(int id) { return bank.getOrDefault(id, 0); } public void bankAdd(int id, int n) { bank.merge(id, n, Integer::sum); }
        public long coins() { return coins; } public void setCoins(long n) { coins = n; } public void addCoins(long n) { coins += n; }
        public void quest(String q) { quests.add(q); } public void at(int x, int y, int z) { at = new int[]{x, y, z}; }
    }

    /** Every line of src that names W47 (comments left out), each must start its statement with the flag test or be the St field line. */
    static boolean gated(String src, String... allowedOther) {
        boolean ok = true;
        for (String line : src.split("\n")) {
            int c = line.indexOf("W47");
            if (c < 0) continue;
            String code = line; int cm = code.indexOf("// w47-slayer"); if (cm >= 0) code = code.substring(0, cm);
            if (!code.contains("W47") && !code.contains("w47")) continue;
            boolean g = true; int i = 0;
            while ((i = code.indexOf("W47Hooks.", i)) >= 0) { // each W47Hooks call has "W47Slayer.ON" before it in the same statement
                int on = code.lastIndexOf("W47Slayer.ON", i);
                if (on < 0 || code.substring(on, i).contains(";")) g = false;
                i++;
            }
            boolean other = false; for (String a : allowedOther) if (line.contains(a)) other = true;
            if (!g && !other) { ok = false; System.out.println("[TestW47Slayer] ungated: " + line.trim().substring(0, Math.min(160, line.trim().length()))); }
        }
        return ok;
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sl = read(dir, "Slayer.java"), sa = read(dir, "SmartAdventurers.java"), mb = read(dir, "MarketBrain.java"), w = read(dir, "W47Slayer.java"), hk = read(dir, "W47Hooks.java"), sf = read(dir, "SeedFire.java");
        boolean on = Boolean.getBoolean("bots.slayer.ladder");
        System.out.println("[TestW47Slayer] flags: slayerLadder=" + on + " seedFire=" + SeedFire.ON + " (asked " + SeedFire.ASKED + ", farm " + Seed.ALLOWED + ")");
        final int T = W47Slayer.TURAEL, M = W47Slayer.MAZCHNA, V = W47Slayer.VANNAKA, C = W47Slayer.CHAELDAR, D = W47Slayer.DURADEL, N = W47Slayer.NONE;

        // ---------------------------------------------------------------- flag and knobs
        check("F1 the constant follows its property (default off)", W47Slayer.ON == on && "bots.slayer.ladder".equals(W47Slayer.FLAG));
        check("F2 defaults: 2 open tasks for a rung picked here, 60 min hold after a fruitless errand, 180 min poor hold, 5,000 gp reserve, 2,000 gp of kit a world hour",
                System.getProperty("bots.slayer.ladder.openMin") != null || W47Slayer.OPEN_MIN == 2 && W47Slayer.HOLD_MS == 3_600_000L && W47Slayer.POOR_HOLD_MS == 10_800_000L && W47Slayer.RESERVE == 5_000 && W47Slayer.KIT_HOUR_CAP == 2_000);
        check("F3 POOR is Slayer.MIN_COINS, the open check's own 5,000", W47Slayer.POOR == 5_000 && sl.contains("static final long MIN_COINS = 5_000;") && sl.contains("coins < 5_000) return \"far\""));

        // ---------------------------------------------------------------- engine tables
        boolean e1 = true;
        for (int i = 0; i < W47Slayer.RUNG.length; i++) { Master m = Master.valueOf(W47Slayer.RUNG[i]); if (intField(m, "required_combat") != W47Slayer.RUNG_COMBAT[i]) e1 = false; }
        check("E1 the rungs are the engine's masters with the engine's combat requirements (3, 20, 40, 70, 100)", e1 && W47Slayer.RUNG.length == 5);
        check("E2 the engine's Slayer levels: crawling hands 5, banshees 15", Tasks.valueOf("CRAWLING_HAND").levelReq == 5 && Tasks.valueOf("BANSHEE").levelReq == 15 && W47Slayer.ONLY.length == 2);
        boolean e3 = true;
        for (String mn : new String[]{"TURAEL", "MAZCHNA", "VANNAKA", "CHAELDAR"}) for (String tn : W47Slayer.ONLY) if (!W47Hooks.onList(Master.valueOf(mn), Tasks.valueOf(tn))) e3 = false;
        check("E3 Turael, Mazchna, Vannaka and Chaeldar hand out both tasks; Duradel neither (so nothing is added there)", e3 && !W47Hooks.onList(Master.DURADEL, Tasks.BANSHEE) && !W47Hooks.onList(Master.DURADEL, Tasks.CRAWLING_HAND) && !W47Hooks.onList(null, Tasks.BANSHEE));
        java.util.Set<Tasks> ma = W47Hooks.allow();
        check("E4 Mazchna's bot list: his Slayer level 1, no-quest tasks minus the deny list (" + ma.size() + ": " + ma + ")", ma.size() >= 12 && ma.contains(Tasks.GHOULS) && ma.contains(Tasks.HILL_GIANTS) && ma.contains(Tasks.WOLVES)
                && !ma.contains(Tasks.BANSHEE) && !ma.contains(Tasks.CRAWLING_HAND) && !ma.contains(Tasks.valueOf("ROCK_SLUGS")) && !ma.contains(Tasks.valueOf("COCKATRICES")) && !ma.contains(Tasks.valueOf("PYREFIENDS")));
        check("E5 Mazchna's npc is 8274 and W47Slayer holds his spawn tile 3514,3513", Master.MAZCHNA.getNpc() == 8274 && W47Slayer.MAZ_X == 3514 && W47Slayer.MAZ_Y == 3513 && W47Hooks.at().getX() == 3514 && W47Hooks.at().getY() == 3513 && W47Hooks.at().getZ() == 0);
        check("E6 the engine has the flag call the kit hook makes (a direct container add does not set it)", content.global.skill.slayer.SlayerEquipmentFlags.class.getMethod("updateFlags", core.game.node.entity.player.Player.class) != null
                && hk.contains("SlayerEquipmentFlags.updateFlags(p);") && hk.indexOf("Slayer.ensure(p);") < hk.indexOf("SlayerEquipmentFlags.updateFlags(p);"));

        // ---------------------------------------------------------------- the ladder (pure)
        check("L1 rung by combat: 2 none, 3 Turael, 19 Turael, 20 Mazchna, 39 Mazchna, 40 Vannaka, 69 Vannaka, 70 Chaeldar, 99 Chaeldar, 100 Duradel, 138 Duradel",
                W47Slayer.rung(2) == N && W47Slayer.rung(3) == T && W47Slayer.rung(19) == T && W47Slayer.rung(20) == M && W47Slayer.rung(39) == M && W47Slayer.rung(40) == V && W47Slayer.rung(69) == V
                        && W47Slayer.rung(70) == C && W47Slayer.rung(99) == C && W47Slayer.rung(100) == D && W47Slayer.rung(138) == D);
        check("L2 Chaeldar, Duradel and a Vannaka the old ladder granted are kept whatever else is usable", W47Slayer.choose(80, C, true, true, true) == C && W47Slayer.choose(110, D, true, true, false) == D && W47Slayer.choose(50, V, false, true, false) == V);
        check("L3 the live case: combat 78, the old ladder says Turael (under 2 tasks done); Vannaka usable -> Vannaka", W47Slayer.choose(78, T, true, false, false) == V && W47Slayer.choose(78, T, true, true, false) == V);
        check("L4 step down: Vannaka not usable, Mazchna usable -> Mazchna; neither -> the old answer", W47Slayer.choose(78, T, false, true, false) == M && W47Slayer.choose(78, T, false, false, false) == T && W47Slayer.choose(78, N, false, false, false) == N);
        check("L5 combat decides: 39 never gets Vannaka, 19 never gets Mazchna, 0 is left alone", W47Slayer.choose(39, T, true, true, false) == M && W47Slayer.choose(39, T, true, false, false) == T && W47Slayer.choose(19, T, true, true, false) == T && W47Slayer.choose(0, T, true, true, true) == T);
        check("L6 a bot with no master (combat 100+, no Duradel) still steps down to Vannaka or Mazchna when the hooks found one usable", W47Slayer.choose(105, N, true, false, false) == V && W47Slayer.choose(105, N, false, true, false) == M);
        check("L7 usable = gates and OPEN_MIN open tasks", !W47Slayer.usable(true, W47Slayer.OPEN_MIN - 1) && W47Slayer.usable(true, W47Slayer.OPEN_MIN) && !W47Slayer.usable(false, 9));
        long now = 1_000_000_000L;
        check("L8 no loop on a rung: a pick with no task after it holds that rung HOLD_MS; the rung is due again after it and never under its combat",
                W47Slayer.holdAfter(now) == now + W47Slayer.HOLD_MS && !W47Slayer.rungDue(V, 78, W47Slayer.holdAfter(now), now + W47Slayer.HOLD_MS - 1) && W47Slayer.rungDue(V, 78, W47Slayer.holdAfter(now), now + W47Slayer.HOLD_MS)
                        && W47Slayer.rungDue(M, 20, 0, now) && !W47Slayer.rungDue(M, 19, 0, now) && !W47Slayer.rungDue(N, 99, 0, now));
        check("L9 the hooks turn an unanswered pick into the hold, per rung, and an assignment by that master clears it",
                all(hk, "if (s.w47Pick != null) {", "if (s.w47Pick == Master.VANNAKA) s.w47HoldV = until; else s.w47HoldM = until;", "s.w47Pick = null; W47Slayer.fruitless.incrementAndGet();",
                        "if (r != bi && r >= 0) { s.w47Pick = m; s.w47PickAt = now;", "if (s.w47Pick != null && s.w47Pick == from) s.w47Pick = null;", "W47Slayer.rungDue(W47Slayer.VANNAKA, combat, s.w47HoldV, now)", "W47Slayer.rungDue(W47Slayer.MAZCHNA, combat, s.w47HoldM, now)"));
        check("L10 poor at Turael: nothing open, under 5,000 gp and the closed list says under5k -> held POOR_HOLD_MS; not for another master, a richer bot or another reason",
                W47Slayer.poorUntil(true, 480, "COWS(Cows=far378+under5k)", now) == now + W47Slayer.POOR_HOLD_MS && W47Slayer.poorUntil(false, 480, "x=far378+under5k", now) == 0
                        && W47Slayer.poorUntil(true, 5_000, "x=far378+under5k", now) == 0 && W47Slayer.poorUntil(true, 480, "WOLVES(Wolfs=level 88>71)", now) == 0 && W47Slayer.poorUntil(true, 480, null, now) == 0);
        check("L11 the poor hold ends with the time or with 5,000 gp, and only then stops the errand (Turael base, no rung usable)",
                W47Slayer.poorHeld(now + 5, 480, now) && !W47Slayer.poorHeld(now + 5, 5_000, now) && !W47Slayer.poorHeld(now, 480, now) && !W47Slayer.poorHeld(0, 0, now)
                        && W47Slayer.choose(78, T, false, false, true) == N && W47Slayer.choose(78, T, true, false, true) == V && W47Slayer.choose(78, T, false, true, true) == M && W47Slayer.choose(78, N, false, false, true) == N
                        && hk.contains("boolean poor = base == Master.TURAEL && W47Slayer.poorHeld(s.w47PoorUntil, coins, now);") && hk.contains("if (r < 0 && poor) { s.skipUntil = Math.max(s.skipUntil, s.w47PoorUntil);"));
        check("L12 Mazchna needs Priest in Peril and a way over the Salve (there already, or a fare the errand may pay)", W47Slayer.mazchnaWay(true, true, false) && W47Slayer.mazchnaWay(true, false, true) && !W47Slayer.mazchnaWay(true, false, false) && !W47Slayer.mazchnaWay(false, true, true));
        check("L13 west of the Salve the errand is one paid teleport or it ends at once (no walk at the river, no 8-minute stand)",
                all(hk, "if (here == null || Preflight.morytania(here)) return false;", "Slayer.fareOk(bot) && Slayer.capOk(s) && Ledger.Wallet.payTeleport(bot, \"Slayer.go\")", "if (s != null) s.start = 1;")
                        && sl.contains("if (now - s.start > (TRIAL ? 20 * 60_000L : WALK_GIVEUP_MS))"));
        check("L14 the hooks ask Slayer's own open check from the master's tile with the purse after the fare, Vannaka first, Mazchna only when Vannaka is not usable",
                all(hk, "Slayer.openSet(b, l, w, Slayer.stand(Master.VANNAKA), Slayer.afterFare(coins, pays, Preflight.fare()))", "Slayer.openSet(b, l, w, AT, Slayer.afterFare(coins, pays, Preflight.fare()))",
                        "if (!vOk && combat >= W47Slayer.RUNG_COMBAT[W47Slayer.MAZCHNA]) {", "else if (!Gates.canEnter(bot, AT)) mWhy = \"Priest in Peril\";", "else if (!Slayer.ladderFood(b, combat)) vWhy = \"food\";",
                        "if (r == W47Slayer.VANNAKA) { s.pre = vOpen; s.preWhy = vClosed; }", "if (r == W47Slayer.MAZCHNA) { s.pre = mOpen; s.preWhy = mClosed; }", "if (bi >= W47Slayer.VANNAKA) { W47Slayer.picked(bi); return base; }"));
        check("L15 ready() needs the live Slayer switches; every hook returns its input without them", hk.contains("static boolean ready() { return W47Slayer.ON && Slayer.ON && Slayer.VANNAKA && Slayer.FIX6 && Slayer.OPEN_CHECK; }")
                && count(hk, "if (!ready()") == 8 && hk.contains("if (!ready() || b == null || b.bot == null) return base;") && hk.contains("if (!ready() || b == null || b.bot == null || allow == null) return allow;"));

        // ---------------------------------------------------------------- Slayer-only tasks (pure)
        check("O1 crawling hands: Slayer 5, effective combat 60 (the Slayer Tower rule), 25 hitpoints, a hunt it may enter; no kit",
                W47Slayer.qualifies(0, 5, 5, 60, 25, true, false) && !W47Slayer.qualifies(0, 4, 5, 60, 25, true, true) && !W47Slayer.qualifies(0, 5, 5, 59, 25, true, true) && !W47Slayer.qualifies(0, 5, 5, 60, 24, true, true) && !W47Slayer.qualifies(0, 5, 5, 60, 25, false, true)
                        && sa.contains("n.contains(\"crawling hand\")) && combat < 60) return true;"));
        check("O2 banshees: Slayer 15, combat 40, and the earmuffs held; never without them", W47Slayer.qualifies(1, 15, 15, 40, 25, true, true) && !W47Slayer.qualifies(1, 15, 15, 40, 25, true, false) && !W47Slayer.qualifies(1, 14, 15, 99, 99, true, true)
                && !W47Slayer.qualifies(2, 99, 1, 99, 99, true, true) && !W47Slayer.qualifies(-1, 99, 1, 99, 99, true, true));
        check("O3 refusal reasons for the counters", W47Slayer.refusal(1, 15, 15, 40, 25, true, true) == null && "level".equals(W47Slayer.refusal(1, 14, 15, 40, 25, true, true)) && "gate".equals(W47Slayer.refusal(1, 15, 15, 40, 25, false, true)) && "kit".equals(W47Slayer.refusal(1, 15, 15, 40, 25, true, false)));
        check("O4 the kit table: earmuffs 4166 in the hat slot at the 2009 shop price 200 gp; the same item -Dbots.slayer.only1 and Brain.deadlyFor name",
                W47Slayer.ONLY_ITEM[1] == 4166 && W47Slayer.ONLY_SLOT[1] == 0 && W47Slayer.ONLY_PRICE[1] == 200 && W47Slayer.ONLY_ITEM[0] == 0 && SlayerOnly.EARMUFFS == 4166 && SlayerOnly.HAT_SLOT == 0 && sa.contains("getId() == 4166)) return true; // needs earmuffs"));
        check("O5 kitFor: a banshee hunt needs row 1, crawling hands and everything else none", W47Slayer.kitFor("Banshee") == 1 && W47Slayer.kitFor("banshee") == 1 && W47Slayer.kitFor("Crawling Hand") == -1 && W47Slayer.kitFor("Cow") == -1 && W47Slayer.kitFor(null) == -1
                && W47Slayer.onlyIndex("BANSHEE") == 1 && W47Slayer.onlyIndex("CRAWLING_HAND") == 0 && W47Slayer.onlyIndex("COWS") == -1);
        check("O6 the banshee danger rule accepts held earmuffs only through the flagged hook, one line above the rule it relaxes",
                sa.contains("            String n = h.name.toLowerCase(Locale.ROOT);\n            if (W47Slayer.ON && W47Hooks.kitHeld(bot, n)) n = \"w47: kit held\";") && !"w47: kit held".contains("banshee") && !"w47: kit held".contains("crawling hand")
                        && hk.contains("int i = W47Slayer.kitFor(huntNameLower);\n        return i >= 0 && held(p, i);"));

        // ---------------------------------------------------------------- review fixes (the test notes)
        check("K1 the kit at a job's start: worn only for a hunt that needs it, taken off at any other job, left alone otherwise",
                W47Slayer.kitStep(true, false) == W47Slayer.WEAR && W47Slayer.kitStep(true, true) == W47Slayer.KEEP && W47Slayer.kitStep(false, true) == W47Slayer.OFF && W47Slayer.kitStep(false, false) == W47Slayer.KEEP);
        check("K2 the hat that was taken off goes back on when the bot still holds it; nothing is made up", W47Slayer.hatBack(1163, true) == 1163 && W47Slayer.hatBack(1163, false) == 0 && W47Slayer.hatBack(0, true) == 0
                && all(hk, "if (s != null) s.w47Hat = worn != null ? worn.getId() : 0;", "int hat = W47Slayer.hatBack(s == null ? 0 : s.w47Hat, s != null && (p.getBank().getAmount(s.w47Hat) > 0 || p.getInventory().getAmount(s.w47Hat) > 0));",
                        "if (fromBank ? p.getBank().remove(new Item(hat, 1)) : p.getInventory().remove(new Item(hat, 1))) {", "if (s != null) s.w47Hat = 0;"));
        String kitBody = hk.substring(hk.indexOf("static void kit(SmartAdventurers.Brain b, Player p, HuntMap.Hunt h)"), hk.indexOf("static void wear(Slayer.St s"));
        check("K3 the engine flag follows what is worn: recomputed at every job start, kit or no kit, outside the swap's own try, for any bot that has a Slayer manager",
                kitBody.contains("int need = h == null ? -1 : W47Slayer.kitFor(h.name);") && kitBody.contains("int step = W47Slayer.kitStep(i == need, worn != null && worn.getId() == id);")
                        && kitBody.contains("        flag(p, need >= 0);\n    }") && hk.contains("try { if (ensure) Slayer.ensure(p); if (p.getAttribute(\"slayer-manager\", null) != null) SlayerEquipmentFlags.updateFlags(p); }")
                        && kitBody.indexOf("} catch (Throwable t) { System.out.println(\"[W47] kit \"") < kitBody.indexOf("flag(p, need >= 0);") && count(kitBody, "return;") == 1 && count(hk, "SlayerEquipmentFlags.updateFlags(p);") == 1);
        String offBody = hk.substring(hk.indexOf("static void takeOff(Slayer.St s"), hk.indexOf("// ---------------- the ladder"));
        check("K4 taking the kit off loses nothing: room is checked first, the kit goes to the bank or pack or stays on, the hat comes out of the bank or pack and goes back there if it cannot be worn; no coin, no new item kind",
                offBody.indexOf("hasSpaceFor(one)") < offBody.indexOf("p.getEquipment().remove(worn)") && offBody.contains("if (!p.getBank().add(worn) && !p.getInventory().add(worn)) { p.getEquipment().add(worn, -1, true, false); return; }")
                        && offBody.contains("if (!back && !p.getBank().add(new Item(hat, 1))) p.getInventory().add(new Item(hat, 1));") && !offBody.contains("Wallet") && !offBody.contains("Ledger"));
        check("K5 the crossing is paid once: a pending teleport ends the Mazchna step before any fare", hk.contains("static boolean go(Player bot, Slayer.St s) {\n        if (bot.getProperties().getTeleportLocation() != null) return true;")
                && hk.indexOf("if (bot.getProperties().getTeleportLocation() != null) return true;") < hk.indexOf("Ledger.Wallet.payTeleport(bot, \"Slayer.go\")"));
        check("K6 no cancel errand to Mazchna from west of the Salve without the fare; inside Morytania or with the fare it goes; the plan is kept (the hook returns before anything is set)",
                W47Slayer.cancelOff(false, false) && !W47Slayer.cancelOff(true, false) && !W47Slayer.cancelOff(false, true) && !W47Slayer.cancelOff(true, true)
                        && sl.contains("        if (W47Slayer.ON && to == Master.MAZCHNA && W47Hooks.cancelOff(bot)) return false; // w47-slayer: no cancel errand to Mazchna from west of the Salve without the fare (pending kept)\n        double d = masterDist(bot, to); // F2")
                        && hk.contains("return W47Slayer.cancelOff(Preflight.morytania(bot.getLocation()), !Slayer.WALK_ONLY && Slayer.fareOk(bot) && Ledger.Wallet.coins(bot) >= Slayer.MIN_COINS);"));
        check("K8 the flag is recomputed again after the only1 kit (it can put earmuffs on after kit() ran)",
                sa.contains("if (SlayerOnly.ONLY1 && job.hunt != null) SlayerOnly.kit(p, job.hunt); // W8 (-Dbots.slayer.only1): earmuffs worn for a banshee trip\n            if (W47Slayer.ON && SlayerOnly.ONLY1 && job.hunt != null) W47Hooks.flag(p, false);")
                        && hk.contains("static void flag(Player p, boolean ensure) {\n        if (!ready() || p == null) return;"));
        check("K7 the hourly line counts the kit coming off", W47Slayer.line(true, 0).contains(",worn:0,off:") || W47Slayer.line(true, 0).contains(",off:"));

        // ---------------------------------------------------------------- economy
        check("B1 a kit purchase keeps the reserve and fits the hour: 5,200 gp buys 200 gp earmuffs, 5,199 does not; nothing with the hour used up; nothing free",
                System.getProperty("bots.slayer.ladder.reserve") != null || W47Slayer.mayBuy(5_200, 200, 2_000) && !W47Slayer.mayBuy(5_199, 200, 2_000) && !W47Slayer.mayBuy(50_000, 200, 199) && !W47Slayer.mayBuy(50_000, 0, 2_000));
        long h = 77;
        long left0 = W47Slayer.hourLeft(h); W47Slayer.spend(h, 200); long left1 = W47Slayer.hourLeft(h); int n = 0;
        while (W47Slayer.mayBuy(1_000_000, 200, W47Slayer.hourLeft(h)) && n < 1000) { W47Slayer.spend(h, 200); n++; }
        check("B2 a world hour by rule: " + (n + 1) + " earmuffs, " + (left0 - W47Slayer.hourLeft(h)) + " gp, then nothing until the next hour (cap " + W47Slayer.KIT_HOUR_CAP + ")",
                left0 == W47Slayer.KIT_HOUR_CAP && left1 == left0 - 200 && (n + 1) * 200L <= W47Slayer.KIT_HOUR_CAP && W47Slayer.hourLeft(h) < 200 && W47Slayer.hourLeft(h + 1) == W47Slayer.KIT_HOUR_CAP && W47Slayer.hour(3_600_000L * 5 + 1) == 5);
        check("B3 coins only leave: no Wallet.add, no Ledger.supply, no coin item, no mint in either new class; the purchase is payFee, the fare payTeleport",
                !hk.contains("Wallet.add") && !w.contains("Wallet.add") && !hk.contains("Ledger.supply") && !hk.contains("995") && !w.contains("995") && !hk.contains("Wallet.give") && !hk.contains("credit(")
                        && count(hk, "Ledger.Wallet.payFee(") == 1 && count(hk, "Ledger.Wallet.payTeleport(") == 1 && count(hk, "Ledger.Wallet.pay(") == 0);
        check("B4 the purchase order: the cap and reserve, room for the item, then the fee, then the item (bank, else pack)",
                hk.indexOf("if (!W47Slayer.mayBuy(coins, price, W47Slayer.hourLeft(hour)))") > 0 && hk.indexOf("W47Slayer.mayBuy(coins, price") < hk.indexOf("hasSpaceFor(it)") && hk.indexOf("hasSpaceFor(it)") < hk.indexOf("Ledger.Wallet.payFee(p, price")
                        && hk.indexOf("Ledger.Wallet.payFee(p, price") < hk.indexOf("W47Slayer.spend(hour, price);") && hk.indexOf("W47Slayer.spend(hour, price);") < hk.indexOf("if (!p.getBank().add(it) && !p.getInventory().add(it))"));
        check("B5 items: the only item made is the one just paid for; the trip's kit comes out of the pack or bank and is never bought at the trip", count(hk, "Item it = new Item(id, 1);") == 1 && count(hk, "buyKit(") == 3
                && hk.indexOf("static void kit(SmartAdventurers.Brain b, Player p, HuntMap.Hunt h)") > hk.indexOf("static boolean buyKit(") && !hk.substring(hk.indexOf("static void kit(SmartAdventurers.Brain b, Player p, HuntMap.Hunt h)"), hk.indexOf("// ---------------- the ladder")).contains("pay"));
        check("B6 no RNG and no clock-free loop in the new classes", !w.contains("RNG.") && !hk.contains("RNG.") && !w.contains("Random") && !hk.contains("Random") && !w.contains("nextInt(") && !hk.contains("nextInt(") && !hk.contains("while (") && !w.contains("while ("));

        // ---------------------------------------------------------------- wiring
        check("W1 every W47Hooks call in Slayer, SmartAdventurers and MarketBrain is behind W47Slayer.ON in its own statement", gated(sl, "Master w47Pick;") && gated(sa) && gated(mb));
        check("W2 hook count: Slayer 13, SmartAdventurers 3, MarketBrain 1", count(sl, "W47Slayer.ON") == 13 && count(sa, "W47Slayer.ON") == 3 && count(mb, "W47Slayer.ON") == 1 && count(sl, "W47Hooks.") == 11);
        check("W3 chooseMaster: after the Duradel hook (the coin is drawn before, no draw added)", sl.contains("if (DURADEL) m = W13Duradel.choose(b, m, combat, eff, done); // w9 lane D: after the ladder's coin (no draw added), Chaeldar when the bot qualifies\n        if (W47Slayer.ON) m = W47Hooks.choose(b, m, combat, eff, done);")
                && sl.indexOf("SmartAdventurers.RNG.nextBoolean(), FIX6, FIX7);") < sl.indexOf("if (W47Slayer.ON) m = W47Hooks.choose("));
        check("W4 the master's list at the errand: after the only1 line, before the open check; the kit is only bought with no task held",
                sl.contains("allow = SlayerOnly.add(b, allow); // W8 (-Dbots.slayer.only1): crawling hands, banshees for a bot that qualifies\n            if (W47Slayer.ON) allow = W47Hooks.add(b, to, allow, !m.hasTask());")
                        && sl.indexOf("allow = W47Hooks.add(b, to, allow, !m.hasTask());") < sl.indexOf("allow = openSet(b, allow, closed);"));
        check("W5 Mazchna in Slayer's master helpers, each behind the flag and before the older masters", all(sl,
                "if (W47Slayer.ON && m == Master.MAZCHNA) return W47Hooks.dist(here);", "if (W47Slayer.ON && m == Master.MAZCHNA) return W47Hooks.at(); if (DURADEL && m == Master.DURADEL) return W13Duradel.out();",
                "return W47Slayer.ON && m == Master.MAZCHNA ? W47Hooks.at() : DURADEL && m == Master.DURADEL ? W13Duradel.AT : ", "return W47Slayer.ON && m == Master.MAZCHNA ? \"Canifis\" : DURADEL",
                "return W47Slayer.ON && m == Master.MAZCHNA ? W47Hooks.allow() : DURADEL && m == Master.DURADEL ? W13Duradel.allow() : ", "if (W47Slayer.ON && master == Master.MAZCHNA) return W47Hooks.served();",
                "if ((to == Master.VANNAKA || W47Slayer.ON && to == Master.MAZCHNA) && s.pre != null) {", "if (W47Slayer.ON && to == Master.MAZCHNA && bot.getLocation().getDistance(masterAt(to)) > 3 && W47Hooks.go(bot, s)) return;"));
        check("W6 the kit hook at every job start, one line above the only1 kit (so the hat is remembered here); the hourly line on its own timer", sa.contains("            if (W47Slayer.ON) W47Hooks.kit(this, p, job.hunt); //") && sa.indexOf("if (W47Slayer.ON) W47Hooks.kit(this, p, job.hunt);") < sa.indexOf("if (SlayerOnly.ONLY1 && job.hunt != null) SlayerOnly.kit(p, job.hunt);")
                && sa.indexOf("if (SlayerOnly.ONLY1 && job.hunt != null) SlayerOnly.kit(p, job.hunt);") - sa.indexOf("if (W47Slayer.ON) W47Hooks.kit(this, p, job.hunt);") < 400
                && mb.contains("if (W47Slayer.ON) TIMER.schedule(new TimerTask() { @Override public void run() { try { System.out.println(W47Hooks.line()); }"));
        check("W7 W47Slayer is world-free: no import of an engine or custom class, no Location, no enum of the engine", !w.contains("import content.") && !w.contains("import core.") && count(w, "import ") == 3 && count(w, "import java.util.") == 3 && !w.contains("Location.") && !w.contains("Master.") && !w.contains("Tasks.") && !w.contains("Ledger."));
        check("W8 Slayer.St gets instance fields only (no static)", sl.contains("        Master w47Pick; long w47PickAt, w47HoldV, w47HoldM, w47PoorUntil; int w47Hat;") && !sl.contains("static Master w47") && !sl.contains("static long w47") && count(sl, "w47Pick;") == 1 && !sa.contains("w47Pick") && !mb.contains("w47Pick"));
        check("W9 the older Slayer-only switch is untouched and still Turael-only; with it on the hook only adds the missing kit", all(sl, "if (SlayerOnly.ONLY1 && to == Master.TURAEL) allow = SlayerOnly.add(b, allow);")
                && hk.contains("if (allow.contains(t)) { if (buy && !held(p, i) && W47Slayer.qualifies(i, slayer, t.levelReq, combat, hp, SlayerOnly.huntOpen(p, t), true)) buyKit(p, i, m, slayer); continue; }"));

        // ---------------------------------------------------------------- lines
        String fire = W47Slayer.assignedLine("Bot_1", "BANSHEE", 52, M, 74, 20, C, true), fire2 = W47Slayer.assignedLine("Bot_1", "HILL_GIANTS", 80, V, 74, 20, C, false);
        Pattern re = Pattern.compile("^\\[W47\\] ladder \\S+ assigned [A-Z_]+ x\\d+ by (Turael|Mazchna|Vannaka|Chaeldar|Duradel) \\(combat \\d+, Slayer \\d+, rung (Turael|Mazchna|Vannaka|Chaeldar|Duradel)(, Slayer-only)?\\)");
        check("N1 the fire line matches the registry regex (" + fire + ")", re.matcher(fire).find() && re.matcher(fire2).find() && fire.endsWith("rung Chaeldar, Slayer-only)") && fire2.endsWith("rung Chaeldar)"));
        check("N2 the decision line", W47Slayer.ladderLine("Bot_1", 78, 78, C, T, "open 3/16", "-", V, 6200).equals("[W47] ladder Bot_1 combat 78/78 rung Chaeldar base Turael vannaka open 3/16 mazchna - -> Vannaka (6200 gp)")
                && W47Slayer.ladderLine("B", 78, 78, C, T, "held", "fare", N, 12).endsWith("-> none (12 gp)"));
        String hl = W47Slayer.line(true, 1800);
        check("N3 the hourly line (" + hl.substring(0, Math.min(60, hl.length())) + "...)", hl.startsWith("[W47] on=[" + (on ? "slayerLadder" : "") + "] ready=true looks=") && hl.contains(" picks=Turael:") && hl.contains(" assigned=Turael:") && hl.contains(" only=offered:") && hl.contains(",hourLeft:1800"));
        check("N4 names", "Mazchna".equals(W47Slayer.name(M)) && "none".equals(W47Slayer.name(N)) && W47Slayer.index("VANNAKA") == V && W47Slayer.index("SUMONA") == N && W47Slayer.index(null) == N);

        // ---------------------------------------------------------------- the seed
        SeedFire.Recipe r = SeedFire.find("slayer.ladder");
        check("X1 SeedFire knows bots.slayer.ladder (short name too), one row", r != null && r == SeedFire.find("bots.slayer.ladder") && r.name.equals(W47Slayer.FLAG) && count(sf, "new Recipe(\"bots.slayer.ladder\"") == 1);
        Fake f = new Fake(); f.coins = 300;
        String got = r == null ? "" : SeedFire.give(f, r);
        final int ATT = 0, DEF = 1, STR = 2, HP = 3, SLAY = 18;
        int combat = (int) (0.25 * (f.lv[DEF] + f.lv[HP]) + 0.325 * (f.lv[ATT] + f.lv[STR]));
        check("X2 the seeded state: 65 attack, strength, defence, hitpoints (combat " + combat + "), Slayer 20, 30 lobsters, 20,000 gp, Priest in Peril, the Canifis bank; no earmuffs, no task (" + got.trim() + ")",
                f.lv[ATT] == 65 && f.lv[STR] == 65 && f.lv[DEF] == 65 && f.lv[HP] == 65 && f.lv[SLAY] == 20 && f.bank(379) == 30 && f.coins == 20_000 && f.quests.contains("PRIEST_IN_PERIL") && f.at != null && f.at[0] == 3512 && f.at[1] == 3480
                        && f.bank(4166) == 0 && r.task == null && core.game.node.entity.skill.Skills.SLAYER == SLAY && core.game.node.entity.skill.Skills.HITPOINTS == HP);
        boolean inMory = f.at != null && f.at[0] >= 3400 && f.at[0] <= 3910 && f.at[1] >= 3150 && f.at[1] <= 3600;
        check("X3 proven to trigger, by rule: combat " + combat + " is the Chaeldar rung; the old ladder says Turael (0 tasks done, no Lost City); with 2 open Vannaka tasks the bot goes to Vannaka, else to Mazchna, who is "
                        + (int) Math.hypot(W47Slayer.MAZ_X - 3512, W47Slayer.MAZ_Y - 3480) + " tiles away inside Morytania (no fare); either assignment prints the fire line",
                combat >= 70 && combat < 100 && W47Slayer.rung(combat) == C && W47Slayer.choose(combat, T, true, false, false) == V && W47Slayer.choose(combat, T, false, true, false) == M && inMory && W47Slayer.mazchnaWay(true, inMory, false)
                        && re.matcher(W47Slayer.assignedLine("Seeded", "GHOULS", 55, M, combat, 20, W47Slayer.rung(combat), false)).find() && hk.contains("if (mi > W47Slayer.TURAEL || oi >= 0) {"));
        check("X4 the seeded bot qualifies for both Slayer-only tasks once it holds earmuffs, and may buy them (20,000 gp, 200 gp, reserve 5,000)",
                W47Slayer.qualifies(0, f.lv[SLAY], 5, Math.min(combat, f.lv[DEF] + 25), f.lv[HP], true, false) && W47Slayer.qualifies(1, f.lv[SLAY], 15, Math.min(combat, f.lv[DEF] + 25), f.lv[HP], true, true)
                        && (System.getProperty("bots.slayer.ladder.reserve") != null || W47Slayer.mayBuy(f.coins, 200, W47Slayer.KIT_HOUR_CAP)));
        SeedFire.Recipe[] act = r == null ? new SeedFire.Recipe[0] : new SeedFire.Recipe[]{r};
        int in = 0; for (int i = 0; i < 75; i++) if (SeedFire.hasFor("Bot" + i, W47Slayer.FLAG, act, 20)) in++;
        check("X5 20% of a 75-bot world is picked by name hash (" + in + "), nobody for another switch or an empty list", in >= 8 && in <= 24 && !SeedFire.hasFor("Bot1", "bots.fish.ladder", act, 100) && !SeedFire.hasFor("Bot1", W47Slayer.FLAG, new SeedFire.Recipe[0], 100) && SeedFire.hasFor("Bot1", W47Slayer.FLAG, act, 100));
        boolean asked = SeedFire.ASKED && SeedFire.RAW.toLowerCase(java.util.Locale.ROOT).contains("slayer.ladder"), mine = false;
        for (SeedFire.Recipe a : SeedFire.ACTIVE) if (a.name.equals(W47Slayer.FLAG)) mine = true;
        check("X6 refused off the farm: has(null) false; the recipe is active only when asked for on a farm world (asked " + asked + ", farm " + Seed.ALLOWED + ", active " + mine + ")",
                !SeedFire.has(null, W47Slayer.FLAG) && mine == (asked && Seed.ALLOWED));

        System.out.println("[TestW47Slayer] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
