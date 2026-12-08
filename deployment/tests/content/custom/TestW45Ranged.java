package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import java.util.regex.Pattern;

/**
 * w45-ranged (the test notes): -Dbots.ranged.ladder, default off. Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW45Ranged <addons-src>/content/custom
 * Run it bare (flag off), with -Dbots.ranged.ladder=true, with the farm markers plus -Dsmartbots.seed.fire=ranged.ladder
 * (seeded), and with the seed flag but no farm markers (refused). The pure rules (W45Ranged, SeedFire) are called; the
 * wiring is read from the source (SmartAdventurers cannot class-init outside a world), including that each hook sits
 * behind the flag.
 */
public final class TestW45Ranged {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW45Ranged] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    /** A fake bot for SeedFire.give. */
    static final class Fake implements SeedFire.Target {
        final int[] lv = new int[30]; final Map<Integer, Integer> bank = new HashMap<>(); long coins; int[] at;
        public int level(int s) { return lv[s]; } public void raise(int s, int l) { lv[s] = l; }
        public int bank(int id) { return bank.getOrDefault(id, 0); } public void bankAdd(int id, int n) { bank.merge(id, n, Integer::sum); }
        public long coins() { return coins; } public void setCoins(long n) { coins = n; } public void addCoins(long n) { coins += n; }
        public void quest(String q) { } public void at(int x, int y, int z) { at = new int[]{x, y, z}; }
    }

    /** A fake ranger for W45Ranged.plan: what it owns, what it wears, its coins; buy() does what w45Buy does. */
    static final class Bot {
        final Map<Integer, Integer> own = new HashMap<>(), wornAt = new HashMap<>(); int weapon; long coins; int ranged, defence; boolean kit2 = true, world; long paidTotal; final Map<Integer, Integer> stock = new HashMap<>(); int minCoins = Integer.MAX_VALUE;
        final IntUnaryOperator held = id -> own.getOrDefault(id, 0), worn = slot -> wornAt.getOrDefault(slot, 0), price = id -> (int) W45Ranged.unit(id, 1);
        final IntPredicate known = id -> W45Ranged.bowRung(id) >= 0 && (kit2 || id != 861) || W45Ranged.arrowRung(id) >= 0 && (kit2 || id != 892), metal = id -> id >= 1100 && id < 1128 || id == 1075;
        /** world: this world's sellers (no shop sells the yew or magic shortbow, green vambraces, blue hide; rune arrows are stock only); stock = bot stock at the Exchange it stands at. */
        final IntUnaryOperator avail = id -> !world ? Integer.MAX_VALUE : NO_SHOP.contains(id) ? stock.getOrDefault(id, 0) : Integer.MAX_VALUE;
        List<int[]> plan(boolean on) { return W45Ranged.plan(on, ranged, defence, coins, weapon, held, worn, price, known, metal, avail); }
        void apply(List<int[]> plan) {
            for (int[] b : plan) {
                long cost = (long) b[2] * b[1]; coins -= cost; paidTotal += cost; minCoins = (int) Math.min(minCoins, coins);
                if (b[3] != W45Ranged.K_WEAR) own.merge(b[0], b[1], Integer::sum);
                if (b[3] == W45Ranged.K_BOW || b[3] == W45Ranged.K_WEAR && W45Ranged.bowRung(b[0]) >= 0) weapon = b[0];
                else if (b[3] != W45Ranged.K_ARROWS) for (int[] a : W45Ranged.ARMOUR) if (a[0] == b[0]) wornAt.put(a[1], b[0]);
            }
        }
    }
    static final java.util.Set<Integer> NO_SHOP = new java.util.HashSet<>(java.util.Arrays.asList(857, 861, 1065, 2499, 2493, 2487, 892));
    static Bot world(int ranged, int defence, long coins) { Bot b = bot(ranged, defence, coins); b.world = true; return b; }
    static Bot bot(int ranged, int defence, long coins) { Bot b = new Bot(); b.ranged = ranged; b.defence = defence; b.coins = coins; return b; }
    static int[] row(List<int[]> plan, int kind) { for (int[] b : plan) if (b[3] == kind) return b; return null; }
    static int item(List<int[]> plan, int kind) { int[] r = row(plan, kind); return r == null ? -1 : r[0]; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sa = read(dir, "SmartAdventurers.java"), mb = read(dir, "MarketBrain.java"), w = read(dir, "W45Ranged.java"), sf = read(dir, "SeedFire.java"), afk = read(dir, "AfkTasks.java");
        boolean on = Boolean.getBoolean("bots.ranged.ladder");
        System.out.println("[TestW45Ranged] flags: rangedLadder=" + on + " seedFire=" + SeedFire.ON + " (asked " + SeedFire.ASKED + ", farm " + Seed.ALLOWED + ")");
        boolean knobs = System.getProperty("bots.ranged.ladder.reserve") == null && System.getProperty("bots.ranged.ladder.low") == null && System.getProperty("bots.ranged.ladder.full") == null;

        // ---------------------------------------------------------------- flag
        check("F1 the constant follows its property (default off)", W45Ranged.ON == on && "bots.ranged.ladder".equals(W45Ranged.FLAG));
        check("F2 defaults: 300 gp reserve, restock under 50 up to 150, arrows half and armour 60% of the purse over the reserve, 150,000 gp an hour for the fleet",
                !knobs || W45Ranged.RESERVE == 300 && W45Ranged.LOW == 50 && W45Ranged.FULL == 150 && W45Ranged.ARROW_PCT == 50 && W45Ranged.KIT_PCT == 60 && W45Ranged.HOUR_CAP == 18_000L && W45Ranged.TRIP_MIN == 40);

        // ---------------------------------------------------------------- off: nothing planned
        Bot rich = bot(99, 99, 1_000_000);
        check("O1 off: the plan is empty whatever the bot", rich.plan(false).isEmpty() && bot(1, 1, 0).plan(false).isEmpty());

        // ---------------------------------------------------------------- the ladder tables
        IntPredicate all = id -> true, base = id -> id != 861 && id != 892;
        check("L1 bows by level: shortbow 1, oak 5, willow 20, maple 30, yew 40, magic 50", W45Ranged.topBow(1, all) == 0 && W45Ranged.topBow(4, all) == 0 && W45Ranged.topBow(5, all) == 1 && W45Ranged.topBow(19, all) == 1
                && W45Ranged.topBow(20, all) == 2 && W45Ranged.topBow(30, all) == 3 && W45Ranged.topBow(39, all) == 3 && W45Ranged.topBow(40, all) == 4 && W45Ranged.topBow(49, all) == 4 && W45Ranged.topBow(50, all) == 5 && W45Ranged.topBow(99, all) == 5
                && java.util.Arrays.equals(W45Ranged.BOW, new int[]{841, 843, 849, 853, 857, 861}));
        check("L2 arrows by level and bow: bronze, iron 1, steel 5 (oak), mithril 20 (willow), adamant 30 (maple), rune 40 (yew); never past the bow", W45Ranged.topArrow(1, 0, all) == 1 && W45Ranged.topArrow(5, 1, all) == 2
                && W45Ranged.topArrow(20, 2, all) == 3 && W45Ranged.topArrow(30, 3, all) == 4 && W45Ranged.topArrow(40, 4, all) == 5 && W45Ranged.topArrow(99, 5, all) == 5 && W45Ranged.topArrow(99, 0, all) == 1 && W45Ranged.topArrow(99, 2, all) == 3
                && W45Ranged.topArrow(4, 5, all) == 1 && java.util.Arrays.equals(W45Ranged.ARROW, new int[]{882, 884, 886, 888, 890, 892}));
        check("L3 the tables are the fight code's own (bots.ranged.kit2 rows): same items, levels and bow rule", sa.contains("new int[]{841, 843, 849, 853, 857}") && sa.contains("new int[]{1, 5, 20, 30, 40}") && sa.contains("new int[]{882, 884, 886, 888, 890}")
                && sa.contains("new int[]{1, 1, 5, 20, 30}") && sa.contains("new int[]{0, 0, 1, 2, 3}") && read(dir, "W6Combat.java").contains("BOWS2 = {841, 843, 849, 853, 857, MAGIC_SHORTBOW}, BOW_LEVEL2 = {1, 5, 20, 30, 40, 50}")
                && read(dir, "W6Combat.java").contains("ARROWS2 = {882, 884, 886, 888, 890, RUNE_ARROW}, ARROW_LEVEL2 = {1, 1, 5, 20, 30, 40}, ARROW_MAX_BOW2 = {0, 0, 1, 2, 3, 4}"));
        check("L4 without bots.ranged.kit2 the fight tables do not know the magic shortbow or rune arrows: the ladder stops at yew and adamant", W45Ranged.topBow(99, base) == 4 && W45Ranged.topArrow(99, 4, base) == 4);
        boolean lv = true; int[][] want = {{1167, 1, 1}, {1169, 20, 1}, {1129, 1, 1}, {1133, 20, 20}, {1135, 40, 40}, {2499, 50, 40}, {1095, 1, 1}, {1097, 20, 1}, {1099, 40, 1}, {2493, 50, 1}, {1063, 1, 1}, {1065, 40, 1}, {2487, 50, 1}};
        for (int i = 0; i < want.length; i++) if (W45Ranged.ARMOUR[i][0] != want[i][0] || W45Ranged.ARMOUR[i][2] != want[i][1] || W45Ranged.ARMOUR[i][3] != want[i][2]) lv = false;
        check("L5 armour: leather 1, studded 20 (body Defence 20), green 40, blue 50 (bodies Defence 40), cowl 1, coif 20; the ids are the old kit's and kit2's", lv && W45Ranged.ARMOUR.length == want.length
                && sa.contains("kit.add(new int[]{0, r >= 20 ? 1169 : 1167});") && sa.contains(": 1135) : 1129})") && sa.contains(": 1099) : 1095})") && sa.contains(": 1065) : 1063})") && read(dir, "W6Combat.java").contains("{2499, 2493, 2487}"));
        check("L6 ranks: leather 0 < studded 1 < green 2 < blue 3 < red, black (kept); metal and anything else is not ranger armour", W45Ranged.rank(1129) == 0 && W45Ranged.rank(1131) == 0 && W45Ranged.rank(1133) == 1 && W45Ranged.rank(1135) == 2
                && W45Ranged.rank(2499) == 3 && W45Ranged.rank(2501) == 4 && W45Ranged.rank(2503) == 5 && W45Ranged.rank(1127) == -1 && W45Ranged.rank(0) == -1);

        // ---------------------------------------------------------------- prices
        check("P1 2009 shop prices; a shop is paid the higher of that and the guide, never under 1", W45Ranged.shopPrice(841) == 50 && W45Ranged.shopPrice(861) == 1600 && W45Ranged.shopPrice(882) == 7 && W45Ranged.shopPrice(892) == 510 && W45Ranged.shopPrice(2493) == 4_320
                && W45Ranged.shopPrice(1133) == 850 && W45Ranged.shopPrice(1135) == 7_800 && W45Ranged.shopPrice(2499) == 9_360 && W45Ranged.shopPrice(1065) == 2_500 && W45Ranged.shopPrice(4151) == 0
                && W45Ranged.unit(884, 3) == 20 && W45Ranged.unit(890, 104) == 172 && W45Ranged.unit(857, 2_000) == 2_000 && W45Ranged.unit(4151, 0) == 1);
        check("P2 the budget is a share of the purse over the reserve, never negative", W45Ranged.budget(1_300, 300, 50) == 500 && W45Ranged.budget(300, 300, 60) == 0 && W45Ranged.budget(12, 300, 60) == 0);

        // ---------------------------------------------------------------- the plan (flag-independent: plan(true, ..))
        Bot fresh = bot(1, 1, 5_000); List<int[]> p1 = fresh.plan(true);
        check("B1 a new ranger with 5,000 gp: shortbow, then iron arrows (the best a shortbow fires), then one leather piece", knobs && p1.size() == 3 && p1.get(0)[0] == 841 && p1.get(0)[3] == W45Ranged.K_BOW && p1.get(1)[0] == 884 && p1.get(1)[1] == 116
                && p1.get(1)[2] == 20 && p1.get(2)[0] == 1063 && p1.get(2)[3] == W45Ranged.K_ARMOUR);
        Bot poor = bot(40, 40, 349);
        check("B2 the bow only has to leave the reserve: 349 gp buys nothing, 350 the shortbow and no arrows (nothing under the reserve)", knobs && poor.plan(true).isEmpty() && bot(40, 40, 350).plan(true).size() == 1 && bot(40, 40, 350).plan(true).get(0)[0] == 841);
        Bot mid = bot(40, 40, 1_500); List<int[]> p2 = mid.plan(true);
        check("B3 a dear bow never leaves a ranger without arrows: 1,500 gp at Ranged 40 with an empty quiver is the maple (400), not the yew (800), then " + (p2.size() > 1 ? p2.get(1)[1] + " x " + p2.get(1)[0] : "none") + " and leather vambraces; with 150 arrows held it is the yew",
                knobs && p2.size() == 3 && p2.get(0)[0] == 853 && p2.get(1)[0] == 882 && p2.get(1)[1] == 57 && p2.get(2)[0] == 1063 && yewWithArrows() && W45Ranged.arrowFloor(0, 40, id -> 0, id -> 7, id -> true) == 0 && W45Ranged.arrowFloor(4, 40, id -> 0, id -> 7, id -> true) == 560);
        Bot own = bot(40, 40, 600); own.own.put(853, 1); own.weapon = 853;
        check("B4 a worn maple is kept when the yew does not leave the reserve; a better bow in the bank is put on, nothing paid", item(own.plan(true), W45Ranged.K_BOW) == -1 && wearOnly(bot(40, 40, 0), 857, 853));
        Bot stocked = bot(40, 40, 50_000); stocked.own.put(857, 1); stocked.weapon = 857; stocked.own.put(888, 50);
        check("R1 not low: 50 mithril arrows held is no restock, though rune arrows are in reach", knobs && item(stocked.plan(true), W45Ranged.K_ARROWS) == -1);
        stocked.own.put(888, 49); int[] rs = row(stocked.plan(true), W45Ranged.K_ARROWS);
        check("R2 low (49): the best kind is restocked up to 150 when half the purse over the reserve pays it (rune arrows, " + (rs == null ? 0 : rs[1]) + ")", knobs && rs != null && rs[0] == 892 && rs[1] == (int) Math.min(150, (50_000 - 300) / 2 / 510));
        Bot top = bot(40, 40, 50_000); top.own.put(857, 1); top.weapon = 857; top.own.put(892, 30); int[] rt = row(top.plan(true), W45Ranged.K_ARROWS);
        check("R3 a restock fills what it holds: 30 rune arrows held, " + (rt == null ? 0 : rt[1]) + " bought (never past 150)", knobs && rt != null && rt[0] == 892 && rt[1] == Math.min(120, 24_850 / 510));
        Bot thin = bot(40, 40, 2_000); thin.own.put(857, 1); thin.weapon = 857; int[] rn = row(thin.plan(true), W45Ranged.K_ARROWS);
        check("R4 stepped down: 2,000 gp cannot pay 40 rune, adamant, mithril or steel arrows from half its purse, so it buys iron (" + (rn == null ? "none" : rn[1] + " x " + rn[0]) + ")", knobs && rn != null && rn[0] == 884 && rn[1] == 42);
        Bot broke = bot(40, 40, 500); broke.own.put(857, 1); broke.weapon = 857;
        check("R5 too poor for 40 of anything (100 gp budget = 14 bronze): no restock (the old last-chance restock or the melee fallback takes the trip)", knobs && item(broke.plan(true), W45Ranged.K_ARROWS) == -1);
        check("R6 kit2 off: no rune arrows and no magic shortbow are planned", noKit2());
        Bot dressed = bot(55, 45, 100_000); dressed.own.put(861, 1); dressed.weapon = 861; dressed.own.put(892, 150); dressed.wornAt.put(4, 1129); dressed.wornAt.put(7, 1127); dressed.wornAt.put(0, 4089);
        List<int[]> pa = dressed.plan(true);
        check("A1 one armour piece a trip, an empty or metal slot first (hands, then legs): blue vambraces before the leather body is upgraded", pa.size() == 1 && pa.get(0)[0] == 2487 && pa.get(0)[3] == W45Ranged.K_ARMOUR);
        dressed.apply(pa); List<int[]> pb = dressed.plan(true); dressed.apply(pb); List<int[]> pc = dressed.plan(true); dressed.apply(pc); List<int[]> pd = dressed.plan(true);
        check("A2 next trips: the metal legs give way to blue chaps, then the leather body to the blue body; a helm that is not ranger armour stays on; then nothing", pb.size() == 1 && pb.get(0)[0] == 2493 && pc.size() == 1 && pc.get(0)[0] == 2499 && pd.isEmpty());
        Bot lowDef = bot(50, 19, 100_000); lowDef.own.put(861, 1); lowDef.weapon = 861; lowDef.own.put(892, 150); lowDef.wornAt.put(9, 2487); lowDef.wornAt.put(7, 2493); lowDef.wornAt.put(0, 1169);
        check("A3 levels: Defence 19 gets the leather body (studded needs Defence 20, dragonhide bodies 40); Ranged 39 gets studded, not green", item(lowDef.plan(true), W45Ranged.K_ARMOUR) == 1129 && armourAt(39, 40, 4) == 1133 && armourAt(40, 39, 4) == 1133 && armourAt(40, 40, 4) == 1135
                && armourAt(50, 40, 4) == 2499 && armourAt(19, 1, 0) == 1167 && armourAt(20, 1, 0) == 1169 && armourAt(20, 1, 7) == 1097 && armourAt(40, 1, 9) == 1065);
        Bot tight = bot(40, 40, 5_000); tight.own.put(857, 1); tight.weapon = 857; tight.own.put(890, 150); tight.wornAt.put(9, 1065); tight.wornAt.put(7, 1097); tight.wornAt.put(0, 1169);
        check("A4 the purse rule steps armour down: 5,000 gp (60% of 4,700 = 2,820) cannot pay a green body (7,800), so the empty body slot gets studded (850); legs wait for 3,900", item(tight.plan(true), W45Ranged.K_ARMOUR) == 1133);
        Bot red = bot(70, 70, 100_000); red.own.put(861, 1); red.weapon = 861; red.own.put(892, 150); red.wornAt.put(4, 2501); red.wornAt.put(7, 2497); red.wornAt.put(9, 2489); red.wornAt.put(0, 1169);
        Bot stash = bot(40, 40, 100_000); stash.own.put(857, 1); stash.weapon = 857; stash.own.put(890, 150); stash.wornAt.put(0, -1); stash.wornAt.put(4, 1135); stash.wornAt.put(7, 1099); stash.wornAt.put(9, 1065);
        check("A5 red or black dragonhide is never swapped for blue; a slot marked 'leave alone' is skipped", red.plan(true).isEmpty() && stash.plan(true).isEmpty());
        Bot spare = bot(40, 40, 100_000); spare.own.put(857, 1); spare.weapon = 857; spare.own.put(890, 150); spare.own.put(1135, 1); spare.wornAt.put(7, 1099); spare.wornAt.put(9, 1065); spare.wornAt.put(0, 1169);
        List<int[]> ps = spare.plan(true);
        check("A6 a piece it owns is put on, not bought again", ps.size() == 1 && ps.get(0)[0] == 1135 && ps.get(0)[3] == W45Ranged.K_WEAR && ps.get(0)[2] == 0);

        // ---------------------------------------------------------------- review 1, 2: a rung needs a seller
        Bot n1 = world(50, 40, 100_000); List<int[]> pn = n1.plan(true); n1.apply(pn); List<int[]> pn2 = n1.plan(true);
        check("N1 review 1: no shop sells the yew or magic shortbow, green vambraces or blue hide, so a rich Ranged 50 bot away from the Exchange stays on the best rung on sale: maple shortbow, adamant arrows, leather vambraces, then green chaps",
                knobs && pn.size() == 3 && pn.get(0)[0] == 853 && pn.get(1)[0] == 890 && pn.get(1)[1] == 150 && pn.get(2)[0] == 1063 && pn2.size() == 1 && pn2.get(0)[0] == 1099);
        boolean none = true;
        for (int s = 0; s < 300; s++) { Bot b = world(1 + s % 70, 1 + (s * 7) % 60, 500L * s); for (int t = 0; t < 8; t++) { List<int[]> pl = b.plan(true); for (int[] x : pl) if (x[3] != W45Ranged.K_WEAR && NO_SHOP.contains(x[0])) none = false; b.apply(pl); b.coins += 2_000; } }
        check("N2 review 1: over 300 rangers x 8 trips with no bot stock, no row is ever an item without a seller", none);
        Bot n3 = world(50, 40, 100_000); n3.stock.put(861, 1); n3.stock.put(2487, 2); n3.stock.put(892, 30); List<int[]> pg = n3.plan(true);
        check("N3 at the Exchange with bot stock: the magic shortbow and blue vambraces are bought there; 30 rune arrows on sale is under a quiver of 40, so adamant", knobs && pg.size() == 3 && pg.get(0)[0] == 861 && pg.get(1)[0] == 890 && pg.get(2)[0] == 2487);
        Bot n4 = world(50, 40, 200_000); n4.own.put(857, 1); n4.weapon = 857; n4.stock.put(892, W6Combat.takeCap(892, W6Combat.TOP_CAP, 400)); int[] rr = row(n4.plan(true), W45Ranged.K_ARROWS);
        Bot n5 = world(50, 40, 200_000); n5.own.put(857, 1); n5.weapon = 857; n5.stock.put(892, W6Combat.takeCap(892, W6Combat.TOP_CAP, 80)); int[] rq = row(n5.plan(true), W45Ranged.K_ARROWS);
        check("N4 review 2: rune arrows follow kit2: bot stock only, 100 a trip (" + (rr == null ? 0 : rr[1]) + " of a stock of 400), the floor of 50 kept (a stock of 80 leaves 30 to take: adamant instead)",
                knobs && W6Combat.TOP_CAP == 100 && W6Combat.TOP_FLOOR == 50 && rr != null && rr[0] == 892 && rr[1] == 100 && rq != null && rq[0] == 890 && W6Combat.takeCap(892, 100, 49) == 0);
        check("N5 review 1, 2 in the source: the shop branch pays only for an item a listed shop sells, never rune arrows; availability is a shop, else stock at the Exchange, rune arrows through takeCap",
                sa.contains("boolean w45Shop(int id) { if (id == W6Combat.RUNE_ARROW) return false; for (Object[] shop : BotChat.WorldData.shops) for (int sid : (int[]) shop[3]) if (sid == id) return true; return false; }")
                && sa.contains("int w45Avail(int id) { if (w45Shop(id)) return Integer.MAX_VALUE; if (!nearGE(bot)) return 0; int st = Math.max(0, MarketBrain.stockOf(id)); return id == W6Combat.RUNE_ARROW ? W6Combat.takeCap(id, W6Combat.TOP_CAP, st) : st; }")
                && sa.contains("if (got <= 0 && w45Shop(id) && Ledger.Wallet.pay(bot, cost)) got = n;") && sa.contains("id -> metal(new Item(id)), this::w45Avail);"));

        // ---------------------------------------------------------------- economy: a walk-through and the source
        boolean safe = true; long paidAll = 0; int buys = 0;
        for (int s = 0; s < 400 && knobs; s++) {
            Bot b = bot(1 + (s * 7) % 60, 1 + (s * 13) % 50, (s * 977L) % 30_000); b.kit2 = s % 2 == 0;
            for (int trip = 0; trip < 12; trip++) {
                long before = b.coins; List<int[]> pl = b.plan(true); b.apply(pl);
                long cost = 0; for (int[] r : pl) { cost += (long) r[2] * r[1]; if (r[3] != W45Ranged.K_WEAR) buys++; if (r[1] <= 0 || r[2] < 0) safe = false; }
                if (cost > 0 && b.coins < W45Ranged.RESERVE || b.coins < 0 || before - cost != b.coins) safe = false;
                for (int[] r : pl) if (r[3] == W45Ranged.K_ARROWS && b.held.applyAsInt(r[0]) > W45Ranged.FULL) safe = false;
                b.coins += 400; for (int a : W45Ranged.ARROW) b.own.computeIfPresent(a, (k, v) -> Math.max(0, v - 60)); // the trip's loot; arrows shot
            }
            paidAll += b.paidTotal;
        }
        check("E1 walk-through, 400 rangers x 12 trips (" + buys + " buys, " + paidAll + " gp): coins never negative, no buy leaves less than the reserve, every row is paid, no quiver past 150", !knobs || safe && buys > 1_000);
        int s0 = sa.indexOf("        void w45Step() {"), b0 = sa.indexOf("        void w45Buy(int[] b, int r) {"), b1 = sa.indexOf("        // ---- w41-magic (-Dbots.magic.ladder, default off");
        String step = s0 >= 0 && b0 > s0 ? sa.substring(s0, b0) : "", buy = b0 >= 0 && b1 > b0 ? sa.substring(b0, b1) : "";
        check("E2 an item enters only after Ledger.consume or Wallet.pay succeeded: the placement follows 'if (got <= 0) .. return;'", buy.contains("got = Ledger.consume(bot, id, n, \"ladder\"); stock = got > 0; }") && buy.contains("if (got <= 0 && w45Shop(id) && Ledger.Wallet.pay(bot, cost)) got = n;")
                && buy.contains("if (got <= 0) { W45Ranged.poor++; return; }") && buy.indexOf("bot.getBank().add(new Item(id, got))") > buy.indexOf("if (got <= 0) { W45Ranged.poor++; return; }")
                && buy.indexOf("wear(bot, id); }") > buy.indexOf("if (got <= 0) { W45Ranged.poor++; return; }") && count(buy, "new Item(id, got)") == 2 && count(buy, "Ledger.Wallet.pay(") == 1 && count(buy, "Ledger.consume(") == 1);
        check("E3 the purse and room are checked before paying; stock is used only at the Exchange, when it covers the buy and costs no more than planned; the kit2 floor of rune arrows is kept",
                buy.indexOf("if (coins - cost < W45Ranged.RESERVE) { W45Ranged.poor++; return; }") < buy.indexOf("Ledger.Wallet.pay(") && buy.indexOf("if (!w8Room(id, n)) { W45Ranged.noRoom++; return; }") < buy.indexOf("Ledger.consume(")
                && buy.contains("if (nearGE(bot) && MarketBrain.stockOf(id) >= n + floor && (long) MarketBrain.chargePrice(id) * n <= cost)") && buy.contains("int floor = W6Combat.KIT2 && id == W6Combat.RUNE_ARROW ? W6Combat.TOP_FLOOR : 0;"));
        check("E4 no coins made, no ledger supply, no coin item, nothing removed in the step or the buy", !(step + buy).contains("Wallet.add") && !(step + buy).contains("Wallet.give") && !(step + buy).contains("Ledger.supply") && !(step + buy).contains("new Item(995")
                && !(step + buy).contains(".remove(") && !(step + buy).contains("RNG") && !step.contains("Wallet.pay") && !step.contains("Ledger.consume"));
        StringBuilder code = new StringBuilder(); for (String line : w.split("\n")) { String t = line.trim(); if (t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue; int c = line.indexOf(" // "); code.append(c >= 0 ? line.substring(0, c) : line).append('\n'); }
        String wc = code.toString();
        check("E5 the rules class has no RNG, no engine import, no item or coin call and no static block or timer (comments aside)", !wc.contains("Random") && !wc.contains("RNG") && !wc.contains("import core.") && !wc.contains("Ledger.") && !wc.contains("getBank")
                && !wc.contains("Timer") && !wc.contains("static {") && !wc.contains("System.out") && wc.contains("static List<int[]> plan("));
        check("E6 the planned price is the dearest the bot can be charged where it stands (shop: 2009 or guide; at the Exchange also the stock price)", sa.contains("int w45Price(int id) { long u = W45Ranged.unit(id, MarketBrain.value(id)); if (nearGE(bot) && MarketBrain.stockOf(id) > 0) u = Math.max(u, MarketBrain.chargePrice(id));"));

        // ---------------------------------------------------------------- the fleet hour
        long h0 = W45Ranged.hourGp; int c0 = W45Ranged.capped; long now = System.currentTimeMillis();
        boolean a1 = W45Ranged.spend(now, 1_000), a2 = W45Ranged.spend(now, W45Ranged.HOUR_CAP), a3; W45Ranged.unspend(400); long h1 = W45Ranged.hourGp; W45Ranged.unspend(600); a3 = W45Ranged.hourGp == h0;
        check("C1 the fleet hour: a buy is booked, one over the cap is refused and counted, an unpaid part is given back", W45Ranged.hourRoom(0, 150_000, 150_000) && !W45Ranged.hourRoom(1, 150_000, 150_000) && !W45Ranged.hourRoom(0, -1, 10)
                && a1 && !a2 && W45Ranged.capped == c0 + 1 && h1 == h0 + 600 && a3 && buy.indexOf("if (!W45Ranged.spend(System.currentTimeMillis(), cost)) return;") < buy.indexOf("Ledger.consume(") && buy.contains("if (paid < cost) W45Ranged.unspend(cost - paid);"));

        // ---------------------------------------------------------------- wiring: every hook behind the flag
        boolean gated = true; int hooks = 0;
        for (String line : sa.split("\n")) {
            String t = line.trim();
            if (!t.contains("W45Ranged.") && !t.contains("w45Step(") && !t.contains("w45On(") && !t.contains("w45Buy(")) continue;
            if (t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue;
            int here = sa.indexOf(t);
            if (here >= sa.indexOf("        // ---- w45-ranged (-Dbots.ranged.ladder, default off") && here < b1) continue; // the helper bodies (called only from gated hooks)
            hooks++;
            if (!t.startsWith("if (W45Ranged.ON && ")) { gated = false; System.out.println("[TestW45Ranged] ungated: " + t.substring(0, Math.min(140, t.length()))); }
        }
        check("W1 every W45 statement in SmartAdventurers outside the helper block starts behind W45Ranged.ON (" + hooks + " hooks)", gated && hooks == 3);
        check("W2 the three hooks: the old ranger kit list and arrow list are empty for a ladder ranger, and the step runs once at a fight trip's start (before the Exchange and shop checks)",
                sa.contains("        List<int[]> styleKit(int st) {\n            if (W45Ranged.ON && st == RANGED && w45On()) return new ArrayList<>();")
                && sa.contains("return out; // W10 lane M (-Dbots.ranged.thrown): the darts/knives are the ammo\n            if (W45Ranged.ON && st == RANGED && w45On()) return out;")
                && sa.contains("            if (W45Ranged.ON && fightJob(job) && shopAt == null && !armourChecked && !exchangeChecked && w45On()) try { w45Step(); } catch (Throwable t) {")
                && sa.indexOf("try { w45Step(); }") < sa.indexOf("            if (fightJob(job) && shopAt == null && !armourChecked && !exchangeChecked) {\n                exchangeChecked = true;") && sa.indexOf("try { w45Step(); }") > sa.indexOf("try { w8RangedTrip(job.hunt); }"));
        check("W3 only rangers under train-5's rules, never one on darts or knives; the last-chance restock and the melee fallback are untouched", sa.contains("boolean w45On() { if (!style5() || styleOf(bot) != RANGED) return false; Item w = bot.getEquipment().get(3); return !W45Ranged.onThrown(W10Skills.THROWN && w != null && W10Skills.thrownIndex(w.getId()) >= 0, bot.getSkills().getStaticLevel(Skills.RANGE), W10Skills.THROWN_MAX); }") && count(sa, "THROWN && w10Thrown()") == 5 && count(sa, "w10Thrown()") == 6
                && W45Ranged.onThrown(true, 39, 40) && !W45Ranged.onThrown(true, 40, 40) && !W45Ranged.onThrown(false, 1, 40)
                && sa.contains("boolean w10Thrown() { Item w = bot.getEquipment().get(3); return w != null && W10Skills.thrownIndex(w.getId()) >= 0 && styleOf(bot) == RANGED && bot.getSkills().getStaticLevel(Skills.RANGE) < W10Skills.THROWN_MAX; }")
                && sa.contains("if (W3Skills.RESTOCK && style5()) try { if (w3Restock()) equipSupplies(); }") && sa.contains("if (style5()) try { styleFallback(); }"));
        boolean noStatic = true, noField = true;
        for (String line : sa.split("\n")) { String t = line.trim(); if ((t.startsWith("static ") || t.startsWith("private static ") || t.startsWith("final static ")) && (t.contains("W45") || t.contains("w45"))) noStatic = false; if (t.matches("^(int|long|boolean|int\\[\\]|Job) w45[A-Za-z0-9]* ?[;=,].*")) noField = false; }
        check("I1 class init: no static W45 field or block in SmartAdventurers, MarketBrain or AfkTasks, and no new Brain field; one timer line in MarketBrain, scheduled only when ON", noStatic && noField && !mb.contains("static final boolean W45") && count(mb, "W45Ranged.") == 2
                && mb.contains("if (W45Ranged.ON) TIMER.schedule(") && count(afk, "W45") == 0);
        check("I2 arrows off the ground after a kill already exist (train-5 F1 D, ownArrow) and are not touched", afk.contains("boolean ownArrow(GroundItem g) {") && afk.contains("if (d <= 1.5 && ownArrow(nearest)) {"));

        // ---------------------------------------------------------------- the log lines and the fire regex
        Pattern fire = Pattern.compile("^\\[W45\\] (ladder|restock) .+ buys .+ for \\d+ gp at (a shop|the Exchange) \\(Ranged \\d+, ");
        String l1 = W45Ranged.stepLine("Too Bad", 857, "yew shortbow", 800, false, 40), l2 = W45Ranged.stepLine("Flyern717", 1135, "green d'hide body", 7_800, true, 44), l3 = W45Ranged.restockLine("Jawaloso", 888, "mithril arrow", 71, 5_396, false, 40, 12);
        check("G1 the fire regex matches the step and restock lines: " + l1 + " | " + l3, fire.matcher(l1).find() && fire.matcher(l2).find() && fire.matcher(l3).find() && l1.endsWith("(Ranged 40, bow rung 5/6)") && l2.contains("buys a green d'hide body for 7800 gp at the Exchange")
                && l2.endsWith("armour rung 3/4)") && l3.equals("[W45] restock Jawaloso buys 71 x mithril arrow for 5396 gp at a shop (Ranged 40, had 12, arrow rung 4/6)") && W45Ranged.a("oak shortbow").equals("an oak shortbow")
                && buy.contains("System.out.println(kind == W45Ranged.K_ARROWS ? W45Ranged.restockLine(bot.getUsername(), id, name, got, paid, stock, r, had) : W45Ranged.stepLine(bot.getUsername(), id, name, paid, stock, r));"));
        int bw = W45Ranged.bows, rsn = W45Ranged.restocks, ar = W45Ranged.arrows, am = W45Ranged.armour; long sp = W45Ranged.spent;
        W45Ranged.bought(857, 1, W45Ranged.K_BOW, 800, false); W45Ranged.bought(888, 71, W45Ranged.K_ARROWS, 5_396, true); W45Ranged.bought(1065, 1, W45Ranged.K_ARMOUR, 2_500, false);
        String ln = W45Ranged.line();
        check("G2 the hourly counter line: " + ln, Pattern.compile("^\\[W45\\] on=\\[(rangedLadder)?\\] trips=\\d+ bows=\\d+ armour=\\d+ restocks=(\\d+) arrows=").matcher(ln).find() && W45Ranged.bows == bw + 1 && W45Ranged.restocks == rsn + 1 && W45Ranged.arrows == ar + 71
                && W45Ranged.armour == am + 1 && W45Ranged.spent == sp + 8_696 && ln.contains(" byBow=0,0,0,0,1,0 byArrow=0,0,0,71,0,0") && ln.contains("hourGp="));

        // ---------------------------------------------------------------- the seed (farm worlds only)
        int RANGE = core.game.node.entity.skill.Skills.RANGE, DEFENCE = core.game.node.entity.skill.Skills.DEFENCE;
        SeedFire.Recipe r = SeedFire.find("ranged.ladder");
        check("S1 SeedFire knows bots.ranged.ladder (short name too)", r != null && r == SeedFire.find("bots.ranged.ladder") && r.name.equals(W45Ranged.FLAG) && SeedFire.RANGER_SWITCH.equals(W45Ranged.FLAG));
        Fake f = new Fake(); f.coins = 37; f.lv[RANGE] = 3; String got = r == null ? "" : SeedFire.give(f, r);
        check("S2 the seeded state: Ranged 40, Defence 40, 12,000 gp, no bow, arrows or armour, no move (" + got.trim() + ")", f.lv[RANGE] == 40 && f.lv[DEFENCE] == 40 && f.coins == 12_000 && f.bank.isEmpty() && f.at == null);
        check("S3 rangers only: fed by ranger() at enlist from the bot's style, never by the share hash; the enlist line follows apply", SeedFire.rangerFed(W45Ranged.FLAG, 1, 20) && !SeedFire.rangerFed(W45Ranged.FLAG, 0, 100) && !SeedFire.rangerFed(W45Ranged.FLAG, 2, 100)
                && !SeedFire.rangerFed(W45Ranged.FLAG, 1, 0) && !SeedFire.rangerFed("bots.fish.ladder", 1, 100) && r != null && !SeedFire.chosen("Bot1", r, 100) && !SeedFire.chosen("Bot2", r, 100)
                && sa.contains("        SeedFire.apply(bot); // W8 lane I: test-only switch-fire seeding (-Dsmartbots.seed.fire, farm worlds only, off = no-op)\n        SeedFire.ranger(bot, fav); // w45-ranged")
                && sf.contains("if (!ON || p == null || !p.isArtificial()) return;\n        String name = p.getUsername();\n        for (Recipe r : ACTIVE) {\n            if (name == null || !rangerFed(r.name, SmartAdventurers.styleFor(name, fav), SHARE)")
                && sa.contains("static final int MELEE = 0, RANGED = 1, MAGIC = 2;"));
        int nat = 0, forced = 0; for (int b = 0; b < 1_000; b++) { int h = Math.floorMod(("bot" + b).hashCode() * 31 + 7, 100); if (h < 18) nat++; if (h < 18 || h >= 35) forced++; }
        check("S4 the name rule (styleFor, read from the source): " + nat / 10 + "% of fighters are rangers, " + forced / 10 + "% with -Dsmartbots.forceStyle=1; one new bot in five is a fighter", nat > 120 && nat < 240 && forced > 760
                && sa.contains("int h = Math.floorMod(name.toLowerCase(Locale.ROOT).hashCode() * 31 + 7, 100);") && sa.contains("if (force >= 0 && h >= 35) return force;") && sa.contains("return h < 18 ? RANGED : h < 35 ? MAGIC : MELEE;")
                && sa.contains("if (fav != -1 || name == null) return MELEE;") && sa.contains("int fav = miner ? Skills.MINING : R.nextInt(5) == 0 ? -1 : bestGatherSkill(bot);"));
        Bot seeded = world(f.lv[RANGE], f.lv[DEFENCE], f.coins); List<int[]> sp1 = seeded.plan(true); seeded.apply(sp1);
        Bot seededOld = world(40, 40, 12_000); seededOld.own.put(841, 1); seededOld.weapon = 841; seededOld.own.put(882, 200); seededOld.wornAt.put(4, 1129); List<int[]> sp2 = seededOld.plan(true);
        check("S5 proven to trigger with this world's sellers and no bot stock: the yew shortbow and green vambraces are refused (no seller); a seeded ranger with nothing buys the maple shortbow, " + (sp1.size() > 1 ? sp1.get(1)[1] : 0) + " mithril arrows and leather vambraces at its first fight trip (3 fire lines, " + (12_000 - seeded.coins) + " gp, " + seeded.coins + " left); one that already has a shortbow, 200 bronze arrows and a leather body still buys the maple and vambraces",
                !knobs || sp1.size() == 3 && sp1.get(0)[0] == 853 && sp1.get(1)[0] == 888 && sp1.get(1)[1] == 74 && sp1.get(2)[0] == 1063 && seeded.coins >= W45Ranged.RESERVE && sp2.size() == 2 && sp2.get(0)[0] == 853 && sp2.get(1)[0] == 1063
                && item(sp1, W45Ranged.K_BOW) != 857 && item(sp1, W45Ranged.K_ARMOUR) != 1065);
        List<int[]> sp3 = seeded.plan(true); seeded.coins += 3_000; List<int[]> sp4 = seeded.plan(true);
        check("S6 and it goes on: the next trip plans another piece when the purse allows (now " + (sp3.isEmpty() ? "nothing" : "item " + sp3.get(0)[0]) + ", after 3,000 gp of loot item " + (sp4.isEmpty() ? "none" : String.valueOf(sp4.get(0)[0])) + ")", !knobs || !sp4.isEmpty());
        boolean asked = System.getProperty("smartbots.seed.fire") != null;
        boolean mine = false; for (SeedFire.Recipe x : SeedFire.ACTIVE) if (x.name.equals(W45Ranged.FLAG)) mine = true;
        check("S7 refused off the farm: the recipe is active only when asked for on a farm world (asked " + asked + ", farm " + Seed.ALLOWED + ", active " + mine + "); ranger() returns at once otherwise",
                SeedFire.ON == (asked && Seed.ALLOWED) && (!mine || SeedFire.ON) && (SeedFire.ON || SeedFire.ACTIVE.length == 0) && sf.contains("static void ranger(Player p, int fav) {\n        if (!ON || p == null || !p.isArtificial()) return;"));

        System.out.println("[TestW45Ranged] " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }

    static boolean wearOnly(Bot b, int owned, int wornBow) { b.own.put(owned, 1); b.own.put(wornBow, 1); b.weapon = wornBow; List<int[]> p = b.plan(true); return !p.isEmpty() && p.get(0)[0] == owned && p.get(0)[3] == W45Ranged.K_WEAR && p.get(0)[2] == 0; }
    static boolean yewWithArrows() { Bot b = bot(40, 40, 1_500); b.own.put(884, 150); return b.plan(true).get(0)[0] == 857; }
    static boolean noKit2() { Bot b = bot(99, 99, 1_000_000); b.kit2 = false; List<int[]> p = b.plan(true); return item(p, W45Ranged.K_BOW) == 857 && item(p, W45Ranged.K_ARROWS) == 890; }
    static int armourAt(int ranged, int defence, int slot) {
        Bot b = bot(ranged, defence, 1_000_000); b.own.put(841, 1); b.weapon = 841; b.own.put(882, 150);
        for (int s : W45Ranged.SLOTS) if (s != slot) b.wornAt.put(s, -1);
        return item(b.plan(true), W45Ranged.K_ARMOUR);
    }
}
