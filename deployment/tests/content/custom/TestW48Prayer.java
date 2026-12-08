package content.custom;

import content.global.skill.prayer.Bones;
import core.game.node.entity.player.link.prayer.PrayerType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w48-prayer (the test notes): -Dbots.prayer.ladder, default off. Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW48Prayer <addons-src>/content/custom
 * Run it bare (flag off), with -Dbots.prayer.ladder=true, with the farm markers plus -Dsmartbots.seed.fire=prayer.ladder
 * (seeded), and with the seed flag but no farm markers (refused). The pure rules (W48Prayer, SeedFire) and the engine's
 * own Bones and PrayerType tables are called; the wiring is read from the source (SmartAdventurers cannot class-init
 * outside a world), including that each hook sits behind the flag.
 */
public final class TestW48Prayer {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW48Prayer] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    /** The source without its comments. */
    static String code(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    static boolean knob(String k) { return System.getProperty("bots.prayer.ladder." + k) != null; }

    /** A fake bot for SeedFire.give. */
    static final class Fake implements SeedFire.Target {
        final int[] lv = new int[30]; final java.util.Map<Integer, Integer> bank = new java.util.HashMap<>(); long coins; int[] at;
        public int level(int s) { return lv[s]; } public void raise(int s, int l) { lv[s] = l; }
        public int bank(int id) { return bank.getOrDefault(id, 0); } public void bankAdd(int id, int n) { bank.merge(id, n, Integer::sum); }
        public long coins() { return coins; } public void setCoins(long n) { coins = n; } public void addCoins(long n) { coins += n; }
        public void quest(String q) { } public void at(int x, int y, int z) { at = new int[]{x, y, z}; }
    }

    // BUY rows: dragon, baby dragon, big
    static final int[] STOCK = {60, 40, 400}, PRICE = {2_600, 900, 400}, CEIL = {3_900, 1_350, 600};
    static boolean is(int[] a, int... want) { return a != null && java.util.Arrays.equals(a, want); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sa = read(dir, "SmartAdventurers.java"), mb = read(dir, "MarketBrain.java"), w = read(dir, "W48Prayer.java"), hk = read(dir, "W48Hooks.java"), wf = read(dir, "W6Fight.java"),
                at = read(dir, "AfkTasks.java"), sf = read(dir, "SeedFire.java"), wd = read(dir, "Watchdog.java");
        boolean on = Boolean.getBoolean("bots.prayer.ladder");
        boolean defaults = true; for (String k : new String[]{"every", "everyHigh", "gapMin", "goal", "reserve", "pursePct", "pursePctHigh", "runCap", "richRunCap", "dragonPurse", "hourCap", "hourBones", "hourRuns", "keepStock", "tripReach", "tripMinXp", "lowKeep"}) if (knob(k)) defaults = false;
        // w179 (-Dbots.prayer.dragonPurse with the ladder): the budget keeps KEEP not RESERVE, and the rich rungs go by affordability.
        // Flag off: dp false, SK == STOCK, RES == RESERVE - every row below is exactly as before.
        final boolean dp = W179DragonPurse.ON; final long RES = dp ? W179DragonPurse.KEEP : W48Prayer.RESERVE;
        final int[] SK = dp ? new int[]{0, 0, STOCK[2]} : STOCK; // with the lever, the ordinary-purse rows test the big-bones rung alone
        System.out.println("[TestW48Prayer] flags: prayerLadder=" + on + " dragonPurse=" + dp + " seedFire=" + SeedFire.ON + " (asked " + SeedFire.ASKED + ", farm " + Seed.ALLOWED + ") defaults=" + defaults);

        // ---------------------------------------------------------------- flag
        check("F1 the constant follows its property (default off)", W48Prayer.ON == on && "bots.prayer.ladder".equals(W48Prayer.FLAG));
        check("F2 defaults: every 2nd trip end under Prayer 43 and every 4th after, 20 min between runs, goal 70, 5,000 gp reserve, 25% / 10% of the purse, 5,000 gp a run (20,000 for a 100,000 gp purse), "
                        + "20,000 gp, 120 bones and 6 bought runs a world hour, 20 left on the Exchange, Exchange only",
                !defaults || W48Prayer.EVERY == 2 && W48Prayer.EVERY_HIGH == 4 && W48Prayer.GAP_MIN == 20 && W48Prayer.GOAL == 70 && W48Prayer.RESERVE == 5_000 && W48Prayer.PURSE_PCT == 25 && W48Prayer.PURSE_PCT_HIGH == 10
                        && W48Prayer.RUN_CAP == 5_000 && W48Prayer.RICH_RUN_CAP == 20_000 && W48Prayer.DRAGON_PURSE == 100_000 && W48Prayer.HOUR_CAP == 20_000 && W48Prayer.HOUR_BONES == 120 && W48Prayer.HOUR_RUNS == 6
                        && W48Prayer.KEEP_STOCK == 20 && W48Prayer.TRIP_REACH == 300 && W48Prayer.PACK == 27 && W48Prayer.LOW_KEEP == 3 && W48Prayer.ANY_BANK == Boolean.getBoolean("bots.prayer.ladder.anyBank")
                        && W48Prayer.GOAL == PrayerRun.MAX_PRAYER && W48Prayer.PACK == PrayerRun.MAX_N && W48Prayer.HOUR_BONES <= PrayerRun.FLEET_CAP);

        check("F3 review fix 2: the low prayers are off unless -Dbots.prayer.ladder.lowPrayers=true (now " + W48Prayer.LOW_PRAYERS + ")", W48Prayer.LOW_PRAYERS == Boolean.getBoolean("bots.prayer.ladder.lowPrayers")
                && w.contains("static final boolean LOW_PRAYERS = Boolean.getBoolean(FLAG + \".lowPrayers\");") && (W48Prayer.LOW_PRAYERS || W48Prayer.lowPrayers(0, 10).length == 0 && W48Prayer.lowPrayers(1, 10).length == 0 && W48Prayer.lowPrayers(2, 10).length == 0));

        // ---------------------------------------------------------------- the turn
        int due2 = 0, due4 = 0; for (int n = 1; n <= 40; n++) { if (W48Prayer.turnDue(n, 2, W48Prayer.offset("Some Bot", 2))) due2++; if (W48Prayer.turnDue(n, 4, W48Prayer.offset("Some Bot", 4))) due4++; }
        check("T1 every 2nd trip end is a turn (20 of 40), every 4th from Prayer 43 (10 of 40), spread by name; a seeded bot (every 1) turns at each",
                due2 == 20 && due4 == 10 && W48Prayer.turnDue(1, 1, 0) && W48Prayer.turnDue(7, 1, 0) && !W48Prayer.turnDue(0, 2, 0) && W48Prayer.offset(null, 4) == 0 && W48Prayer.offset("x", 1) == 0
                        && W48Prayer.offset("a", 4) >= 0 && W48Prayer.offset("a", 4) < 4 && (!defaults || W48Prayer.every(1) == 2 && W48Prayer.every(42) == 2 && W48Prayer.every(43) == 4 && W48Prayer.every(69) == 4));

        // ---------------------------------------------------------------- the bones (the engine's own table)
        boolean eng = true; String bad = "";
        String[] names = {"DRAGON_BONES", "BABY_DRAGON_BONES", "BIG_BONES", "BAT_BONES", "WOLF_BONES", "BONES"};
        for (int i = 0; i < names.length; i++) { Bones b = Bones.valueOf(names[i]); if (b.getItemId() != W48Prayer.ID[i] || Math.abs(b.getExperience() - W48Prayer.XP[i]) > 1e-9) { eng = false; bad += names[i] + " "; } }
        check("E1 ids and XP are the engine's Bones table (dragon 72, baby dragon 30, big 15, bat 5.3, wolf 4.5, ordinary 4.5) " + bad, eng && W48Prayer.ID.length == 6 && W48Prayer.KIND.length == 6
                && W48Prayer.kindOf(532) == W48Prayer.BIG && W48Prayer.kindOf(536) == W48Prayer.DRAGON && W48Prayer.kindOf(995) == -1 && W48Prayer.ID[W48Prayer.NORMAL] == PrayerRun.BONES && W48Prayer.ID[W48Prayer.BIG] == PrayerRun.BIG_BONES);
        boolean sorted = true; for (int i = 1; i < W48Prayer.XP.length; i++) if (W48Prayer.XP[i] > W48Prayer.XP[i - 1]) sorted = false;
        check("E2 best bone first; the ladder buys dragon, baby dragon and big bones only (never ordinary bones), the first two for the dragon purse", sorted && is(W48Prayer.BUY, 0, 1, 2) && W48Prayer.RICH == 2);
        boolean types = true; for (String n : W48Prayer.LOW_ALL) try { PrayerType.valueOf(n); } catch (Throwable t) { types = false; }
        check("E3 the low prayers are engine PrayerTypes", types && W48Prayer.LOW_ALL.length == 4);

        // ---------------------------------------------------------------- the purse
        if (defaults) {
            check("B1 budget: a quarter of the purse under 43, a tenth from 43, capped at 5,000 gp, never into the 5,000 gp reserve, never more than the hour has",
                    W48Prayer.budget(12_000, 20, 1_000_000) == 3_000 && W48Prayer.budget(12_000, 50, 1_000_000) == 1_200 && W48Prayer.budget(60_000, 20, 1_000_000) == 5_000 && W48Prayer.budget(6_000, 20, 1_000_000) == (dp ? 1_500 : 1_000)
                            && W48Prayer.budget(5_000, 20, 1_000_000) == (dp ? 1_250 : 0) && (!dp || W48Prayer.budget(1_000, 20, 1_000_000) == 0 && W48Prayer.budget(3_000, 20, 1_000_000) == 750) && W48Prayer.budget(400, 20, 1_000_000) == 0 && W48Prayer.budget(-5, 20, 1_000_000) == 0 && W48Prayer.budget(60_000, 20, 700) == 700 && W48Prayer.budget(60_000, 20, 0) == 0);
            check("B2 a dragon purse (100,000 gp) may spend 20,000 gp a run; 99,999 gp may not", W48Prayer.budget(100_000, 20, 1_000_000) == 20_000 && W48Prayer.budget(99_999, 20, 1_000_000) == 5_000 && W48Prayer.budget(150_000, 60, 1_000_000) == 15_000
                    && W48Prayer.rich(100_000) && !W48Prayer.rich(99_999));
        }
        boolean never = true;
        for (long c = -100; c <= 400_000 && never; c += 733) for (int p : new int[]{1, 42, 43, 69}) for (long h : new long[]{0, 1, 4_999, 20_000}) { long b = W48Prayer.budget(c, p, h); if (b < 0 || b > Math.max(0, c) || b > h || c - b < Math.min(c, RES) && b > 0) never = false; }
        check("B3 sweep: a budget is never negative, never more than the purse or the hour, and never cuts into the reserve", never);

        // ---------------------------------------------------------------- banked bones first
        check("K1 banked: the kind worth the most XP as a pack (27 ordinary = 121.5 xp beats 3 big = 45; 9 big = 135 beats 27 ordinary; 2 dragon = 144 beats both)",
                is(W48Prayer.banked(new int[]{0, 0, 3, 0, 0, 40}, 28), W48Prayer.NORMAL, 27) && is(W48Prayer.banked(new int[]{0, 0, 9, 0, 0, 40}, 28), W48Prayer.BIG, 9) && is(W48Prayer.banked(new int[]{2, 0, 9, 0, 0, 40}, 28), W48Prayer.DRAGON, 2));
        check("K2 a pack must be worth five ordinary bones: 4 ordinary bones or 4 bat bones are left, 5 ordinary, 2 big or 1 dragon bone are buried; bat and wolf bones count",
                W48Prayer.banked(new int[]{0, 0, 0, 0, 0, 4}, 28) == null && W48Prayer.banked(new int[]{0, 0, 0, 4, 0, 0}, 28) == null && is(W48Prayer.banked(new int[]{0, 0, 0, 0, 0, 5}, 28), W48Prayer.NORMAL, 5)
                        && is(W48Prayer.banked(new int[]{0, 0, 2, 0, 0, 0}, 28), W48Prayer.BIG, 2) && is(W48Prayer.banked(new int[]{1, 0, 0, 0, 0, 0}, 28), W48Prayer.DRAGON, 1) && is(W48Prayer.banked(new int[]{0, 0, 0, 0, 6, 0}, 28), W48Prayer.WOLF, 6)
                        && is(W48Prayer.banked(new int[]{0, 1, 0, 0, 0, 0}, 28), W48Prayer.BABY, 1));
        check("K3 never more than a pack, the free slots or the bank; nothing banked, no free slot or a null bank = no pick", is(W48Prayer.banked(new int[]{0, 0, 80, 0, 0, 0}, 28), W48Prayer.BIG, 27) && is(W48Prayer.banked(new int[]{0, 0, 80, 0, 0, 0}, 6), W48Prayer.BIG, 6)
                && W48Prayer.banked(new int[6], 28) == null && W48Prayer.banked(new int[]{0, 0, 80, 0, 0, 0}, 0) == null && W48Prayer.banked(null, 28) == null);

        // ---------------------------------------------------------------- bought bones
        if (defaults) {
            check("M1 an ordinary purse buys big bones only: 5,000 gp at 400 = 12; 3,000 gp = 7; dragon bones are not offered under 100,000 gp",
                    is(W48Prayer.bought(30_000, 5_000, SK, PRICE, CEIL, 120, 28, false), W48Prayer.BIG, 12, 4_800) && is(W48Prayer.bought(12_000, 3_000, SK, PRICE, CEIL, 120, 28, false), W48Prayer.BIG, 7, 2_800));
            if (dp) check("M1b w179: with the lever an ordinary purse takes a rich rung it can afford (30,000 gp, 5,000 budget: 12 big = 180 xp still beat 5 baby = 150; big over its ceiling: 5 baby for 4,500; 3,000 gp cannot pay a 2,600 dragon bone and keep 1,000, 3,700 can)",
                    is(W48Prayer.bought(30_000, 5_000, STOCK, PRICE, CEIL, 120, 28, false), W48Prayer.BIG, 12, 4_800) && is(W48Prayer.bought(30_000, 5_000, STOCK, new int[]{2_600, 900, 601}, CEIL, 120, 28, false), W48Prayer.BABY, 5, 4_500)
                            && W48Prayer.bought(3_000, 2_600, new int[]{60, 0, 0}, PRICE, CEIL, 120, 28, false) == null && is(W48Prayer.bought(3_700, 2_600, new int[]{60, 0, 0}, PRICE, CEIL, 120, 28, false), W48Prayer.DRAGON, 1, 2_600));
            check("M2 a dragon purse buys what gives the most XP for 20,000 gp: 27 big (405 xp) < 7 dragon (504 xp) < 20 baby dragon (600 xp, 20 kept on the Exchange); without baby dragon bones on sale, dragon; without either, big",
                    is(W48Prayer.bought(100_000, 20_000, STOCK, PRICE, CEIL, 120, 28, false), W48Prayer.BABY, 20, 18_000)
                            && is(W48Prayer.bought(100_000, 20_000, new int[]{60, 0, 400}, PRICE, CEIL, 120, 28, false), W48Prayer.DRAGON, 7, 18_200)
                            && is(W48Prayer.bought(100_000, 20_000, new int[]{0, 0, 400}, PRICE, CEIL, 120, 28, false), W48Prayer.BIG, 27, 10_800));
            check("M3 stock: 20 stay on the Exchange for players (25 in stock = 5 bought, 21 = 1 big bone = too few, 20 = none)", is(W48Prayer.bought(30_000, 5_000, new int[]{0, 0, 25}, PRICE, CEIL, 120, 28, false), W48Prayer.BIG, 5, 2_000)
                    && W48Prayer.bought(30_000, 5_000, new int[]{0, 0, 21}, PRICE, CEIL, 120, 28, false) == null && W48Prayer.bought(30_000, 5_000, new int[]{0, 0, 20}, PRICE, CEIL, 120, 28, false) == null);
            int c0 = W48Prayer.overCeil;
            boolean m4 = W48Prayer.bought(30_000, 5_000, SK, new int[]{2_600, 900, 601}, CEIL, 120, 28, true) == null && W48Prayer.overCeil == c0 + 1 && W48Prayer.bought(30_000, 5_000, SK, new int[]{2_600, 900, 601}, CEIL, 120, 28, false) == null && W48Prayer.overCeil == c0 + 1
                    && is(W48Prayer.bought(30_000, 5_000, SK, new int[]{2_600, 900, 600}, CEIL, 120, 28, false), W48Prayer.BIG, 8, 4_800) && W48Prayer.bought(30_000, 5_000, SK, new int[]{0, 0, 0}, CEIL, 120, 28, false) == null;
            W48Prayer.overCeil = c0;
            check("M4 price: nothing above the ceiling (counted once, only when asked), nothing without a price", m4);
            check("M5 the hour's bones and the free slots bound a run; no budget, no bones left or no slot = none", is(W48Prayer.bought(30_000, 5_000, SK, PRICE, CEIL, 4, 28, false), W48Prayer.BIG, 4, 1_600)
                    && is(W48Prayer.bought(30_000, 5_000, SK, PRICE, CEIL, 120, 3, false), W48Prayer.BIG, 3, 1_200) && W48Prayer.bought(30_000, 5_000, SK, PRICE, CEIL, 1, 28, false) == null
                    && W48Prayer.bought(30_000, 0, SK, PRICE, CEIL, 120, 28, false) == null && W48Prayer.bought(30_000, 5_000, SK, PRICE, CEIL, 0, 28, false) == null && W48Prayer.bought(30_000, 5_000, SK, PRICE, CEIL, 120, 0, false) == null
                    && W48Prayer.bought(30_000, 5_000, null, PRICE, CEIL, 120, 28, false) == null && W48Prayer.bought(30_000, 399, SK, PRICE, CEIL, 120, 28, false) == null);
        }
        boolean fits = true; int plans = 0;
        for (long coins = 0; coins <= 300_000 && fits; coins += 3_571) for (int p : new int[]{5, 50}) for (int bigP : new int[]{90, 400, 599}) for (int st : new int[]{0, 21, 26, 300}) for (int hb : new int[]{0, 3, 120}) for (int free : new int[]{0, 2, 28}) {
            long budget = W48Prayer.budget(coins, p, 20_000);
            int[] pr = {2_600, 900, bigP}, sk = {st / 4, st / 3, st};
            int[] b = W48Prayer.bought(coins, budget, sk, pr, CEIL, hb, free, false);
            if (b == null) continue;
            plans++;
            int j = b[0] == W48Prayer.DRAGON ? 0 : b[0] == W48Prayer.BABY ? 1 : 2;
            if (b[1] < 1 || b[1] > W48Prayer.PACK || b[1] > free || b[1] > hb || b[1] > sk[j] - W48Prayer.KEEP_STOCK || b[2] != b[1] * pr[j] || b[2] > budget || b[2] > coins || coins - b[2] < RES
                    || j < W48Prayer.RICH && !W48Prayer.rich(coins) && !(dp && coins - b[2] >= W179DragonPurse.KEEP) || b[1] * W48Prayer.XP[b[0]] < W48Prayer.MIN_XP) fits = false;
        }
        check("M6 sweep (" + plans + " plans): a plan never costs more than its budget or the purse, never cuts the reserve, never takes the Exchange under its floor, never passes the pack, the slots or the hour", fits && plans > 100);

        // ---------------------------------------------------------------- the hour
        if (defaults) {
            long h = 777_001;
            boolean h1 = W48Prayer.hourGpLeft(h, false) == 20_000 && W48Prayer.hourBonesLeft(h, false) == 120;
            long s0 = W48Prayer.spent, b0 = W48Prayer.bought; int r0 = W48Prayer.boughtRuns;
            W48Prayer.buy(h, 27, 10_800, false);
            boolean h2 = W48Prayer.hourGpLeft(h, false) == 9_200 && W48Prayer.hourBonesLeft(h, false) == 93;
            W48Prayer.buy(h, 27, 9_200, false);
            boolean h3 = W48Prayer.hourGpLeft(h, false) == 0 && W48Prayer.hourBonesLeft(h, false) == 66 && W48Prayer.budget(60_000, 20, W48Prayer.hourGpLeft(h, false)) == 0;
            boolean h4 = W48Prayer.hourGpLeft(h + 1, false) == 20_000 && W48Prayer.hourBonesLeft(h + 1, false) == 120;
            for (int i = 0; i < 6; i++) W48Prayer.buy(h + 1, 5, 100, false);
            boolean h5 = W48Prayer.hourGpLeft(h + 1, false) == 0 && W48Prayer.hourBonesLeft(h + 1, false) == 0 && W48Prayer.hourGpLeft(h + 2, false) == 20_000;
            for (int i = 0; i < 5; i++) W48Prayer.buy(h + 3, 27, 10, false);
            boolean h6 = W48Prayer.hourBonesLeft(h + 3, false) == 0 && W48Prayer.bought(30_000, 5_000, STOCK, PRICE, CEIL, W48Prayer.hourBonesLeft(h + 3, false), 28, false) == null;
            long g = h + 10; boolean t1 = true; for (int i = 0; i < 6; i++) t1 &= W48Prayer.tripSlot(g);
            boolean h7 = t1 && !W48Prayer.tripSlot(g) && W48Prayer.hourGpLeft(g, false) == 0 && W48Prayer.hourBonesLeft(g, false) == 0 && W48Prayer.hourGpLeft(g, true) == 20_000 && W48Prayer.hourBonesLeft(g, true) == 120;
            for (int i = 0; i < 6; i++) W48Prayer.buy(g, 12, 3_000, true); // the six walkers arrive and buy: no seventh run opens, and the coin cap shuts the sixth
            boolean h8 = !W48Prayer.tripSlot(g) && W48Prayer.hourGpLeft(g, true) == 2_000 && W48Prayer.hourBonesLeft(g, true) == 48 && W48Prayer.hourGpLeft(g, false) == 0;
            W48Prayer.buy(g + 1, 120, 10, false); boolean h9 = !W48Prayer.tripSlot(g + 1); W48Prayer.buy(g + 2, 1, 20_000, false); h9 &= !W48Prayer.tripSlot(g + 2) && W48Prayer.tripSlot(g + 3);
            check("H3 a walk to the Exchange takes one of the hour's 6 runs when it sets off (a seventh bot does not walk), its purchase on arrival is not shut out by the run count and is still inside the coin and bone caps; no walk into an hour whose bones or coins are spent", h7 && h8 && h9);
            long q = h + 20; boolean f1 = true; for (int i = 0; i < 6; i++) f1 &= W48Prayer.tripSlot(q); // six walks set off in hour q and all arrive in hour q + 1
            boolean late = W48Prayer.slotHeld(true, q, q + 1); int ok = 0;
            for (int i = 0; i < 6; i++) if (W48Prayer.hourBonesLeft(q + 1, late) > 0 && W48Prayer.hourGpLeft(q + 1, late) > 0) { W48Prayer.buy(q + 1, 5, 500, late); ok++; }
            boolean f2 = !late && ok == 6 && W48Prayer.hourBonesLeft(q + 1, false) == 0 && W48Prayer.hourGpLeft(q + 1, false) == 0 && !W48Prayer.tripSlot(q + 1); // they filled hour q + 1: a seventh run there is refused
            boolean seventh = W48Prayer.hourBonesLeft(q + 1, W48Prayer.slotHeld(true, q, q + 1)) > 0;
            check("H5 review fix 1: a walk that arrives in a later hour holds no slot there: its purchase is checked against and counted in the new hour, so six late arrivals fill it (6 runs, not 12) and a seventh late arrival buys nothing; in its own hour the slot holds",
                    f1 && f2 && !seventh && W48Prayer.slotHeld(true, q, q) && !W48Prayer.slotHeld(false, q, q) && !W48Prayer.slotHeld(true, q - 1, q) && !W48Prayer.slotHeld(false, -1, q)
                            && hk.contains("final boolean slot = W48Prayer.slotHeld(!mayTrip, tripHour, hour);") && hk.contains("!run(b, bot, now, false, (until - walk) / 3_600_000L)") && hk.contains("return run(b, bot, now, true, -1);")
                            && hk.contains("b.shopDeadline = now + (SmartAdventurers.FAST ? 180_000 : 480_000);") && hk.contains("b.w48Trip = b.shopDeadline;") && hk.contains("walk = SmartAdventurers.FAST ? 180_000 : 480_000;"));
            check("H4 a walk needs a purchase worth 120 xp: 8 big bones or 2 dragon bones, not 7 big bones", W48Prayer.tripWorth(new int[]{W48Prayer.BIG, 8, 3_200}) && !W48Prayer.tripWorth(new int[]{W48Prayer.BIG, 7, 2_800}) && W48Prayer.tripWorth(new int[]{W48Prayer.DRAGON, 2, 5_200}) && !W48Prayer.tripWorth(null) && W48Prayer.TRIP_MIN_XP == 120);
            W48Prayer.spent = s0; W48Prayer.bought = b0; W48Prayer.boughtRuns = r0;
            check("H1 the world hour: 20,000 gp, 120 bones and 6 bought runs, each shuts the hour for buying; a new hour starts fresh " + h1 + h2 + h3 + h4 + h5 + h6, h1 && h2 && h3 && h4 && h5 && h6);
        }
        check("H2 the ladder's purchases also count against the bone run's own 300 an hour (PrayerRun.bought) and are read against it first", hk.contains("Math.min(W48Prayer.hourBonesLeft(hour, slot), PrayerRun.hourLeft(now))") && hk.contains("PrayerRun.bought(now, got); W48Prayer.buy(hour, got, paid, slot);") && hk.contains("W48Prayer.buy(hour, got, paid, slot);"));

        // ---------------------------------------------------------------- the low prayers
        check("L1 melee: Burst of Strength at 4, Clarity of Thought too at 7; ranged: Sharp Eye at 8; magic: Mystic Will at 9; nothing under 4 or from 13 (bots.prayer.stat's levels)",
                !W48Prayer.LOW_PRAYERS || W48Prayer.lowPrayers(0, 3).length == 0 && is2(W48Prayer.lowPrayers(0, 4), "BURST_OF_STRENGTH") && is2(W48Prayer.lowPrayers(0, 6), "BURST_OF_STRENGTH") && is2(W48Prayer.lowPrayers(0, 7), "BURST_OF_STRENGTH", "CLARITY_OF_THOUGHT")
                        && is2(W48Prayer.lowPrayers(0, 12), "BURST_OF_STRENGTH", "CLARITY_OF_THOUGHT") && W48Prayer.lowPrayers(0, 13).length == 0 && W48Prayer.lowPrayers(1, 7).length == 0 && is2(W48Prayer.lowPrayers(1, 8), "SHARP_EYE")
                        && W48Prayer.lowPrayers(2, 8).length == 0 && is2(W48Prayer.lowPrayers(2, 9), "MYSTIC_WILL") && W48Prayer.lowPrayers(1, 13).length == 0 && W48Prayer.LOW_END == W6Combat.STAT_MIN && W6Combat.statPrayers(0, 12).length == 0);
        check("L2 review fix 2: only in a fight and only above the 3 kept points: on from 6, off under 4, so a Prayer 4-5 bot never uses one and a bot reaches 13 with the 3 points bots.prayer.stat needs to start (and so to be counted for the altar leg)",
                W48Prayer.lowNow(true, true, 4, 3) && !W48Prayer.lowNow(true, true, 3.9, 3) && !W48Prayer.lowNow(false, true, 5.9, 3) && W48Prayer.lowNow(false, true, 6, 3) && !W48Prayer.lowNow(true, false, 10, 3) && !W48Prayer.lowNow(false, false, 10, 3)
                        && !W48Prayer.lowNow(false, true, 5, 3) && !W48Prayer.lowNow(false, true, 4, 3) && W48Prayer.lowNow(false, true, 3, 0) && W48Prayer.lowNow(true, true, 1, 0)
                        && W6Combat.prayNow(false, true, 3, 13, false) && !W6Combat.prayNow(false, true, 2.9, 13, false)
                        && hk.contains("W48Prayer.lowNow(s.on, fight || now - s.lastFight <= W6Combat.LINGER, pts, W48Prayer.LOW_KEEP)"));
        check("L3 the fight hook is one line above the level gate, behind the flag; the low prayers go off with the stat prayers; the pinned gate is untouched",
                wf.contains("            if (W48Prayer.ON && lvl < W6Combat.STAT_MIN) { W48Hooks.lowPray(r, lvl); return; }") && wf.indexOf("if (W48Prayer.ON && lvl < W6Combat.STAT_MIN)") < wf.indexOf("            if (lvl < W6Combat.STAT_MIN) return;")
                        && count(wf, "            if (lvl < W6Combat.STAT_MIN) return;") == 1 && wf.contains("            if (W48Prayer.ON) W48Hooks.lowOff(r.p);") && count(wf, "W48") == 4 // two code lines, each with its comment tag
                        && at.contains("if (W6Combat.PRAYER_STAT && p.isArtificial() && task.kind == Kind.FIGHT) W6Fight.prayTick(this);") && count(at, "W48") == 0);

        // ---------------------------------------------------------------- wiring (read from the source)
        String h1 = "                if (W48Prayer.ON && W48Hooks.plan(this, bot, now)) return;", h2 = "            if (W48Prayer.ON && w48Trip != 0 && W48Hooks.atExchange(this, bot, System.currentTimeMillis())) return;",
                h3 = "            if (W48Prayer.ON && w48At != 0 && w48At == boneStart) W48Hooks.done(this, bot, buried, xp, gaveUp);";
        int code = 0; boolean gated = true;
        for (String ln : sa.split("\n")) { int c = ln.indexOf("//"); String body = c < 0 ? ln : ln.substring(0, c); if (!body.contains("W48") && !body.contains("w48")) continue; code++;
            if (!body.trim().startsWith("if (W48Prayer.ON &&") && !body.trim().startsWith("boolean w48Pending; int w48Count; long w48Next, w48Trip, w48At;")) { gated = false; System.out.println("ungated: " + ln.trim()); } }
        check("W1 SmartAdventurers: three hooks, each starting with the flag, and one line of Brain instance fields (" + code + " code lines)", gated && code == 4 && count(sa, h1) == 1 && count(sa, h2) == 1 && count(sa, h3) == 1
                && sa.contains("        boolean w48Pending; int w48Count; long w48Next, w48Trip, w48At;") && !sa.contains("static boolean w48") && !sa.contains("static int w48") && !sa.contains("static long w48"));
        int tripEnd = sa.indexOf(h1), old = sa.indexOf("                if (PrayerRun.ON && planBoneRun(now)) return;"), farm = sa.indexOf("                if (Farming.ON && planFarmRun(now)) return;");
        check("W2 the turn sits one line above the bone run's roll, after the farm run (the roll's draw is where it was when the turn does nothing)", tripEnd > farm && farm > 0 && old > tripEnd && sa.substring(tripEnd, old).split("\n").length == 1);
        int fs = sa.indexOf("        void finishShop() {"), w46 = sa.indexOf("if (W46Con.ON && w46Trip != 0"), mine = sa.indexOf(h2), ex = sa.indexOf("            if (exchangeTrip) {", fs);
        check("W3 the walk's arrival is finishShop's third step, after the two older walks and before the Exchange shopping", fs > 0 && w46 > fs && mine > w46 && ex > mine);
        int eb = sa.indexOf("        void endBone(boolean gaveUp) {"), dn = sa.indexOf(h3), z = sa.indexOf("            bone = 0; BotChat.clearActivity(bot);", eb);
        check("W4 the fire line is endBone's, after the [Prayer] line and before bone = 0; it needs the run's own start stamp, so the old roll's runs never print it", eb > 0 && dn > eb && z > dn && sa.substring(dn, z).split("\n").length == 1
                && hk.contains("b.bone = 1; b.boneStart = now;") && hk.contains("b.w48At = now;") && hk.contains("        b.w48At = 0;"));
        check("W5 the ladder's run is the bone run: the dispatch, the time limit, the combat stop, the logout and the rescue are the old lines",
                sa.contains("            if (bone != 0) { boneTick(now); return; }") && sa.contains("if (now - boneStart > (FAST ? 120_000 : 5 * 60_000)) { endBone(true); return; }") && sa.contains("attacked, stops burying\"); endBone(true); return; }")
                        && sa.contains("else if (++boneStall > 15) { endBone(true); return; }") && wd.contains("if (PrayerRun.ON && p.isArtificial()) try { SmartAdventurers.Brain sb = SmartAdventurers.brainOf(p); if (sb != null) sb.boneRescued(); }")
                        && hk.contains("if (!PrayerRun.ON) { W48Prayer.needsRun++; return false; }") && count(sa, "bone = 1;") == 1);
        check("W6 the hourly line is scheduled only with the flag on", count(mb, "W48") == 1 + 1 && mb.contains("        if (W48Prayer.ON) TIMER.schedule(new TimerTask() { @Override public void run() { try { System.out.println(W48Prayer.line()); }"));
        check("W7 economy: bones come out of bot stock through Ledger.consume or out of the bot's own bank; no coin is given, no stock is made, no shop",
                count(hk, "Ledger.consume(bot, id, buy[1], \"prayer\")") == 1 && count(hk, "Ledger.consume(") == 1 && !hk.contains("Wallet.give") && !hk.contains("Wallet.add") && !hk.contains("Wallet.pay") && !hk.contains("Ledger.supply") && !hk.contains("995")
                        && !code(w).contains("Wallet") && !code(w).contains("Ledger") && count(hk, "getInventory().add(") == 2 && count(hk, "getBank().add(") == 2 && hk.contains("if (!bot.getBank().remove(it))") && hk.contains("new Item(id, got)") && !hk.contains("rechargePrayerPoints"));
        check("W8 no random draw and no engine class in the rules; the rules class is the only one with fields", !code(w).contains("Random") && !code(w).contains("RNG") && !code(hk).contains("Random") && !code(hk).contains("RNG") && !code(w).contains("import ")
                && !Pattern.compile("^    (private )?static (final )?(volatile )?(int|long|boolean|double|String)(\\[\\])* [A-Za-z_]+( =|;|,)", Pattern.MULTILINE).matcher(hk).find());
        check("W9 no stuck loop: a turn that cannot run waits a third of the gap, a run or a failed purchase the whole gap, a walk needs the surface, 300 tiles and a deadline, and the arrival never walks again",
                count(hk, "b.w48Next = now + gap() / 3;") == 3 && count(hk, "b.w48Next = now + gap();") >= 4 && hk.contains("getDistance(SmartAdventurers.GRAND_EXCHANGE) > W48Prayer.TRIP_REACH) return false;")
                        && hk.contains("b.w48Trip = b.shopDeadline;") && hk.contains("if (bot.inCombat() || !run(b, bot, now, false, (until - walk) / 3_600_000L)) BotChat.clearActivity(bot);") && hk.contains("|| b.w48Trip > now) return false;")
                        && hk.contains("else if (buy != null && mayTrip && geTrip(b, bot, now, lvl, coins, buy[0])) return true;") && hk.contains("if (buy != null && mayTrip && !W48Prayer.tripWorth(buy)) W48Prayer.tripSmall++;")
                        && hk.contains("if (!W48Prayer.tripSlot(now / 3_600_000L)) { W48Prayer.capped++; return false; }"));
        String line = W48Prayer.line();
        check("W10 the hourly line: " + line, line.startsWith("[W48] on=[prayerLadder] turns=") && line.contains(" byBone=dragon:") && line.contains(",ordinary:") && line.contains(" bought=") && line.contains(" spent=") && line.contains(" lowFights=") && line.contains(" needsPrayerRun="));
        Pattern fire = Pattern.compile("^\\[W48\\] ladder .+ buried \\d+ x (dragon bones|baby dragon bones|big bones|bat bones|wolf bones|bones) \\(\\+\\d+\\.\\d xp, Prayer \\d+ -> \\d+, bought \\d+ for \\d+ gp\\)");
        String sample = "[W48] ladder Stop Mules buried 12 x big bones" + String.format(java.util.Locale.ROOT, " (+%.1f xp, Prayer %d -> %d, bought %d for %d gp)", 180.0, 10, 10, 0, 0L);
        check("W11 the fire line matches the registry's regex (the test notes) and is built by the format in W48Hooks.done", fire.matcher(sample).find() && fire.matcher(sample + ", cut short").find()
                && hk.contains("\"[W48] ladder \" + bot.getUsername() + \" buried \" + buried + \" x \"") && hk.contains("\" (+%.1f xp, Prayer %d -> %d, bought %d for %d gp)\"") && hk.contains("if (buried <= 0) return;"));

        // ---------------------------------------------------------------- the seed (farm worlds only)
        boolean asked = SeedFire.ASKED;
        SeedFire.Recipe r = SeedFire.find("prayer.ladder");
        check("X1 SeedFire knows bots.prayer.ladder (short name too), one row", r != null && r == SeedFire.find("bots.prayer.ladder") && r.name.equals(W48Prayer.FLAG) && count(sf, "new Recipe(\"bots.prayer.ladder\"") == 1);
        Fake f = new Fake(); f.coins = 37; String got = r == null ? "" : SeedFire.give(f, r);
        check("X2 the recipe: Prayer 10, 12 big bones banked, 30,000 gp, the Grand Exchange; no dragon bones, no prayer points (" + got.trim() + ")", r != null && f.lv[5] == 10 && f.bank(532) == 12 && f.bank.size() == 1 && f.coins == 30_000 && f.at != null && f.at[0] == 3165 && f.at[1] == 3487);
        int[] first = W48Prayer.banked(new int[]{0, 0, f.bank(532), 0, 0, 0}, 28);
        check("X3 by rule the seeded bot's first turn buries its 12 banked big bones (180 xp): a fire line with nothing bought", is(first, W48Prayer.BIG, 12) && f.lv[5] < W48Prayer.GOAL && W48Prayer.turnDue(1, 1, 0) && 12 * W48Prayer.XP[W48Prayer.BIG] == 180.0);
        if (defaults) {
            long bud = W48Prayer.budget(f.coins, f.lv[5], W48Prayer.HOUR_CAP);
            int[] second = W48Prayer.bought(f.coins, bud, SK, PRICE, CEIL, W48Prayer.HOUR_BONES, 28, false);
            int[] noBig = W48Prayer.bought(f.coins, bud, new int[]{60, 40, 0}, PRICE, CEIL, 120, 28, false);
            check("X4 its next turn buys: budget 5,000 gp -> 12 big bones at 400 gp (25 at 200 gp, 8 at the 600 gp ceiling); with no big bones on the Exchange nothing is bought and nothing is paid (w179 on: 5 baby dragon bones for 4,500)",
                    bud == 5_000 && is(second, W48Prayer.BIG, 12, 4_800) && W48Prayer.tripWorth(second) && is(W48Prayer.bought(f.coins, bud, SK, new int[]{2_600, 900, 200}, CEIL, 120, 28, false), W48Prayer.BIG, 25, 5_000)
                            && is(W48Prayer.bought(f.coins, bud, SK, new int[]{2_600, 900, 600}, CEIL, 120, 28, false), W48Prayer.BIG, 8, 4_800) && (dp ? is(noBig, W48Prayer.BABY, 5, 4_500) : noBig == null));
        }
        check("X5 a seeded Prayer 10 bot uses the low prayers of its style only when they are asked for", !W48Prayer.LOW_PRAYERS || W48Prayer.lowPrayers(0, 10).length == 2 && W48Prayer.lowPrayers(1, 10).length == 1 && W48Prayer.lowPrayers(2, 10).length == 1);
        SeedFire.Recipe[] act = {r};
        int in = 0; for (int b = 0; b < 75; b++) if (SeedFire.hasFor("Bot" + b, W48Prayer.FLAG, act, 20)) in++;
        check("X6 20% of a 75-bot world is picked by name hash (" + in + "), nobody for another switch or an empty list", in >= 8 && in <= 24 && !SeedFire.hasFor("Bot1", "bots.fish.ladder", act, 100) && !SeedFire.hasFor("Bot1", W48Prayer.FLAG, new SeedFire.Recipe[0], 100) && SeedFire.hasFor("Bot1", W48Prayer.FLAG, act, 100));
        boolean mineOn = false; for (SeedFire.Recipe x : SeedFire.ACTIVE) if (x.name.equals(W48Prayer.FLAG)) mineOn = true;
        check("X7 the seed is live only when asked for on a farm world (asked " + asked + ", farm " + Seed.ALLOWED + ", active " + mineOn + "); refused anywhere else",
                !SeedFire.has(null, W48Prayer.FLAG) && SeedFire.ON == (asked && Seed.ALLOWED) && (!mineOn || SeedFire.ON) && (SeedFire.ON || SeedFire.ACTIVE.length == 0)
                        && (!asked || !Seed.ALLOWED || mineOn || !String.valueOf(SeedFire.RAW).toLowerCase(java.util.Locale.ROOT).contains("prayer.ladder")) && hk.contains("int every = SeedFire.has(bot, W48Prayer.FLAG) ? 1 : W48Prayer.every(lvl);"));

        System.out.println("[TestW48Prayer] " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }

    static boolean is2(String[] a, String... want) { return java.util.Arrays.equals(a, want); }
}
