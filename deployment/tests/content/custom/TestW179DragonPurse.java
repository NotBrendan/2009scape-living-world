package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * w179 bots.prayer.dragonPurse (the test notes), default off. Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW179DragonPurse <addons-src>/content/custom
 * Run bare, with -Dbots.prayer.dragonPurse=true, and with that plus -Dbots.prayer.ladder=true (lever effective).
 */
public final class TestW179DragonPurse {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW179DragonPurse] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static boolean is(int[] a, int... want) { return a != null && java.util.Arrays.equals(a, want); }

    // BUY rows: dragon, baby dragon, big. The farm Exchange: dragon bones at 1 gp (ab102/ab133 soak logs), 282 live.
    static final int[] CEIL = {3_900, 1_350, 600};

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String w = read(dir, "W48Prayer.java"), hk = read(dir, "W48Hooks.java"), me = read(dir, "W179DragonPurse.java").replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); // code only
        boolean flag = Boolean.getBoolean("bots.prayer.dragonPurse"), on = flag && Boolean.getBoolean("bots.prayer.ladder");
        System.out.println("[TestW179DragonPurse] flags: dragonPurse=" + flag + " ladder=" + W48Prayer.ON + " effective=" + W179DragonPurse.ON);

        check("F1 ON follows its property and needs the ladder (default off)", W179DragonPurse.ON == on && "bots.prayer.dragonPurse".equals(W179DragonPurse.FLAG));
        check("F2 default keep 1,000 gp after a rich-rung run", System.getProperty("bots.prayer.dragonPurse.keep") != null || W179DragonPurse.KEEP == 1_000L);

        check("A1 affords: the purse less the cost keeps the reserve (5,000 - 4,000 >= 1,000 yes; 4,001 no; nothing to pay no)",
                W179DragonPurse.affords(5_000, 4_000, 1_000) && !W179DragonPurse.affords(5_000, 4_001, 1_000) && !W179DragonPurse.affords(5_000, 0, 1_000) && W179DragonPurse.affords(1_027, 27, 1_000));

        check("R1 budget reserve: OFF a 3,000 gp bot gets 0 (purse under RESERVE 5,000), ON 750 (25% of the purse, keeps 1,000); 1,500 gp ON 375, 1,000 gp ON 0; 30,000 gp 5,000 both ways",
                W48Prayer.budget(3_000, 30, 20_000) == (W179DragonPurse.ON ? 750 : 0) && W48Prayer.budget(1_500, 30, 20_000) == (W179DragonPurse.ON ? 375 : 0)
                        && W48Prayer.budget(1_000, 30, 20_000) == 0 && W48Prayer.budget(30_000, 30, 20_000) == 5_000 && W179DragonPurse.reserve(5_000) == (W179DragonPurse.ON ? 1_000 : 5_000));
        int[] small = W48Prayer.bought(3_000, W48Prayer.budget(3_000, 30, 20_000), new int[]{300, 300, 300}, new int[]{1, 1, 1}, CEIL, 120, 28, false);
        check("R2 the live purse (3,000 gp, 1-gp bones, scenStock 300 each): OFF nothing, ON 27 dragon bones for 27 gp - got " + java.util.Arrays.toString(small),
                W179DragonPurse.ON ? is(small, W48Prayer.DRAGON, 27, 27) : small == null);
        check("T1 tag: a rich rung under the purse = dragon; a purse the lever lifts (reserve-bound: <= RESERVE, 5,001-6,666 at 25%) = budget; else none (W48's own rules)",
                "dragon".equals(W179DragonPurse.tag(W48Prayer.DRAGON, false, 3_000, 30, 5_000)) && "dragon".equals(W179DragonPurse.tag(W48Prayer.BABY, false, 50_000, 30, 5_000))
                        && "budget".equals(W179DragonPurse.tag(W48Prayer.BIG, false, 3_000, 30, 5_000)) && "budget".equals(W179DragonPurse.tag(W48Prayer.BIG, false, 5_001, 30, 5_000))
                        && "budget".equals(W179DragonPurse.tag(W48Prayer.BIG, false, 6_000, 30, 5_000)) && W179DragonPurse.tag(W48Prayer.BIG, false, 6_700, 30, 5_000) == null
                        && W179DragonPurse.tag(W48Prayer.BIG, false, 5_600, 50, 5_000) == null
                        && W179DragonPurse.tag(W48Prayer.DRAGON, true, 200_000, 30, 5_000) == null);

        // an 8,000 gp bot, budget 2,000 (25% of the purse), dragon and big bones at 1 gp
        int[] cheap = W48Prayer.bought(8_000, 2_000, new int[]{282, 0, 118}, new int[]{1, 1, 1}, CEIL, 120, 28, false);
        check("B1 an 8,000 gp bot with 1-gp bones: OFF big bones (27), ON dragon bones (27 for 27 gp) - got " + java.util.Arrays.toString(cheap),
                W179DragonPurse.ON ? is(cheap, W48Prayer.DRAGON, 27, 27) : is(cheap, W48Prayer.BIG, 27, 27));
        int r0 = W179DragonPurse.refused;
        int[] tight = W48Prayer.bought(3_000, 2_600, new int[]{60, 0, 0}, new int[]{2_600, 900, 400}, CEIL, 120, 28, true);
        int[] fits = W48Prayer.bought(3_700, 2_600, new int[]{60, 0, 0}, new int[]{2_600, 900, 400}, CEIL, 120, 28, false);
        check("B2 affordability: 3,000 gp cannot pay a 2,600 gp dragon bone and keep 1,000 (none, refused counted when ON); 3,700 can when ON",
                tight == null && W179DragonPurse.refused == r0 + (W179DragonPurse.ON ? 1 : 0) && (W179DragonPurse.ON ? is(fits, W48Prayer.DRAGON, 1, 2_600) : fits == null));
        check("B3 rich bots and the big-bones rung unchanged both ways (100,000 gp: baby 20 for 18,000; 30,000 gp no rich stock: big 12 for 4,800)",
                is(W48Prayer.bought(100_000, 20_000, new int[]{60, 40, 400}, new int[]{2_600, 900, 400}, CEIL, 120, 28, false), W48Prayer.BABY, 20, 18_000)
                        && is(W48Prayer.bought(30_000, 5_000, new int[]{0, 0, 400}, new int[]{2_600, 900, 400}, CEIL, 120, 28, false), W48Prayer.BIG, 12, 4_800));
        check("B4 KEEP_STOCK and the ceiling still bind the rich rungs (stock 20 / price over ceiling: big bones instead)",
                is(W48Prayer.bought(8_000, 2_000, new int[]{20, 20, 118}, new int[]{1, 1, 1}, CEIL, 120, 28, false), W48Prayer.BIG, 27, 27)
                        && is(W48Prayer.bought(8_000, 2_000, new int[]{282, 0, 118}, new int[]{4_000, 1, 1}, CEIL, 120, 28, false), W48Prayer.BIG, 27, 27));

        String l = W179DragonPurse.bought("dragon", "Bot7", 5L, W48Prayer.DRAGON, 27, 27, 7_973);
        Matcher m = Pattern.compile("^\\[W179\\] (dragon|budget) (\\S+) buys (\\d+) x (.+?) for (\\d+) gp \\(purse (\\d+), hour (\\d+) buys (\\d+) gp, total (\\d+) buys (\\d+) gp\\)$").matcher(l);
        check("L1 the buy line format (" + l + ")", m.find() && m.group(1).equals("dragon") && m.group(2).equals("Bot7") && m.group(3).equals("27") && m.group(4).equals("dragon bones") && m.group(5).equals("27") && m.group(6).equals("7973"));
        String l2 = W179DragonPurse.bought("budget", "Bot8", 5L, W48Prayer.BIG, 10, 10, 2_990), l3 = W179DragonPurse.bought("dragon", "Bot9", 6L, W48Prayer.BABY, 3, 3, 6_000);
        check("L2 hour and total counters (hour 2 buys 37 gp, then a new hour 1 buys 3 gp; total 3 buys 40 gp) - " + W179DragonPurse.state(),
                l2.startsWith("[W179] budget Bot8 buys 10 x big bones for 10 gp") && l2.contains("hour 2 buys 37 gp, total 2 buys 37 gp") && l3.contains("hour 1 buys 3 gp, total 3 buys 40 gp")
                        && W179DragonPurse.dragon == 1 && W179DragonPurse.baby == 1 && W179DragonPurse.budget == 1 && W179DragonPurse.units == 40);

        // fix2: the hour gp cap (GP_CAP 6,000) on W179-enabled buys - budget-path purses (<= RESERVE) and rich rungs under the purse.
        final boolean on2 = W179DragonPurse.ON; final long hr = W179DragonPurse.hourNow();
        int[] onePrice = {1, 1, 1}, dstock = {300, 0, 300};
        W179DragonPurse.roll(hr + 1); W179DragonPurse.roll(hr); // a fresh hour
        check("C0 default cap 6,000 gp an hour", System.getProperty("bots.prayer.dragonPurse.gpCap") != null || W179DragonPurse.GP_CAP == 6_000L);
        check("C1 under the cap: a 3,000 gp purse still gets 750, the dragon rung passes (ON); OFF the hour is W48's own (700 stays 700, 3,000 gp gets 0)",
                on2 ? W179DragonPurse.gpLeft(hr) == W179DragonPurse.GP_CAP && W48Prayer.budget(3_000, 30, 20_000) == 750 && W179DragonPurse.gate(8_000, 27) == 0 && is(W48Prayer.bought(8_000, 2_000, dstock, onePrice, CEIL, 120, 28, false), W48Prayer.DRAGON, 27, 27)
                    : W179DragonPurse.hourLeft(3_000, 30, 5_000, 700) == 700 && W48Prayer.budget(3_000, 30, 20_000) == 0);
        W179DragonPurse.bought("budget", "CapBot", hr, W48Prayer.BIG, 27, W179DragonPurse.GP_CAP - 10, 2_000);
        boolean nearCap = !on2 || W48Prayer.budget(3_000, 30, 20_000) == 10 && W179DragonPurse.gate(8_000, 11) == 2 && W179DragonPurse.gate(8_000, 10) == 0;
        W179DragonPurse.bought("budget", "CapBot", hr, W48Prayer.BIG, 10, 10, 2_000);
        int cap0 = W179DragonPurse.capped;
        boolean atCap = on2 ? W48Prayer.budget(3_000, 30, 20_000) == 0 && W179DragonPurse.gate(8_000, 27) == 2
                && is(W48Prayer.bought(8_000, 2_000, dstock, onePrice, CEIL, 120, 28, true), W48Prayer.BIG, 27, 27) && W179DragonPurse.capped == cap0 + 2
                && W48Prayer.budget(6_000, 30, 20_000) == 0 && W48Prayer.budget(6_700, 30, 20_000) == 1_675 // F1: the 5,001-6,666 band is capped too; 6,700 is W48's own
                && W48Prayer.budget(30_000, 30, 20_000) == 5_000 && is(W48Prayer.bought(100_000, 20_000, new int[]{60, 40, 400}, new int[]{2_600, 900, 400}, CEIL, 120, 28, false), W48Prayer.BABY, 20, 18_000)
                : W179DragonPurse.hourLeft(3_000, 30, 5_000, 700) == 700 && W48Prayer.budget(3_000, 30, 20_000) == 0 && W48Prayer.budget(6_000, 30, 20_000) == 1_000;
        check("C2 at the cap (6,000 gp spent this hour; spend counted on each buy): 5,990 leaves a 10 gp budget and a 10 gp dragon run; at 6,000 a 3,000 gp purse gets 0, the dragon rung is capped (big bones instead, capped counted); 30,000 gp / rich bots unchanged - " + W179DragonPurse.state(),
                nearCap && atCap);
        check("C3 a new clock hour resets the cap (gpLeft back to 6,000, the 3,000 gp purse gets 750 again); the hour line names the ended hour - " + W179DragonPurse.hourLine(),
                W179DragonPurse.hourLine().contains("gp=" + W179DragonPurse.GP_CAP + "/" + W179DragonPurse.GP_CAP) && W179DragonPurse.gpLeft(hr + 1) == W179DragonPurse.GP_CAP && W179DragonPurse.hourGp == 0
                        && (!on2 || W179DragonPurse.hourLeft(3_000, 30, 5_000, 20_000) == W179DragonPurse.GP_CAP || W179DragonPurse.hourNow() != hr + 1));
        W179DragonPurse.roll(hr);

        check("W1 wiring: the budget reserve + hour cap and two guarded lines in W48Prayer, one hook after the purchase in W48Hooks, no new coin path",
                w.contains("Math.min(coins - W179DragonPurse.reserve(RESERVE), W179DragonPurse.hourLeft(coins, prayer, RESERVE, hourLeft))")
                        && w.contains("if (j < RICH && !rich(coins) && !W179DragonPurse.ON) continue;") && w.contains("if (j < RICH && !rich(coins) && !W179DragonPurse.pass(coins, cost, count)) continue;")
                        && count(w, "W179DragonPurse.") == 4 && count(hk, "W179DragonPurse.") == 3
                        && hk.contains("if (W179DragonPurse.ON) { String w179 = W179DragonPurse.tag(kind, W48Prayer.rich(coins), coins, lvl, W48Prayer.RESERVE);")
                        && hk.indexOf("W48Prayer.buy(hour, got, paid, slot);") < hk.indexOf("W179DragonPurse.ON")
                        && !me.contains("Ledger") && !me.contains("Random") && !me.contains("Wallet"));

        System.out.println("[TestW179DragonPurse] " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
