package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/**
 * w60-alch-enchant-fire: the pure rules W60Fire's hooks use (alchOk, nFromPurse, alchPick, affordableTimes, skipDue), a money
 * model of one alch batch and one crafter batch (wallets + bot-stock value: what is bought is paid for, only the alch mints, and
 * the mint never passes the day cap), and the hook lines' shape. highAlch / buyInputs need a live Player and the Exchange, so
 * the decisions are tested as the pure methods the hooks call. Run with flags off and with
 * -Dbots.magic.alchAll=true -Dbots.magic.alchAll.fix1=true -Dbots.magic.enchant=true -Dbots.magic.enchant.fix1=true.
 */
public final class TestW60Fire {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW60Fire] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }

    // live-like numbers (phaseB-diag-A section 2): guide = high alch for every untraded bow; nature 156; fire 5
    static final int[] BOWS = {839, 841, 855};
    static final int[] ALCHV = {48, 72, 768};
    static final int NAT_P = 156, FIRE_P = 5;

    /** The old rule, as highAlch has it with the sub-flag off: alch must beat bow + nature. */
    static boolean oldProfit(int alch, int bowP) { return !(alch <= bowP + NAT_P); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        boolean on = Boolean.getBoolean("bots.magic.alchAll.fix1");
        check("F flags follow parent AND sub-flag: ALCH " + W60Fire.ALCH + " ENCH " + W60Fire.ENCH + " (fix1 " + on + ")",
                W60Fire.ALCH == (Boolean.getBoolean("bots.magic.alchAll") && on)
                        && W60Fire.ENCH == (Boolean.getBoolean("bots.magic.enchant") && Boolean.getBoolean("bots.magic.enchant.fix1"))
                        && W60Fire.ANY == (W60Fire.ALCH || W60Fire.ENCH));

        // 1 alchOk both ways; the old profit rule refuses every live bow
        boolean oldNever = true; for (int i = 0; i < BOWS.length; i++) oldNever &= !oldProfit(ALCHV[i], ALCHV[i]);
        check("1 alchOk: alch == guide ok, alch < guide refused, 0 refused; old rule refuses all 3 live bows",
                W60Fire.alchOk(768, 768) && W60Fire.alchOk(800, 768) && !W60Fire.alchOk(767, 768) && !W60Fire.alchOk(0, 0) && oldNever);

        // 2 n from the purse
        long cYew = W60Fire.castCost(768, NAT_P, FIRE_P, true), cYewNo = W60Fire.castCost(768, NAT_P, FIRE_P, false);
        check("2 nFromPurse: 114/309 gp -> 0, 3000 gp yew -> 2, 1e6 -> 10; cast cost with/without fire staff " + cYew + "/" + cYewNo,
                W60Fire.nFromPurse(114, 204) == 0 && W60Fire.nFromPurse(309, 204) == 0 && W60Fire.nFromPurse(3000, cYew) == 2
                        && W60Fire.nFromPurse(1_000_000, cYew) == 10 && cYew == 924 && cYewNo == 949 && W60Fire.nFromPurse(5000, 0) == 0);

        // 3 alchPick
        int[] tgt = {300, 227, 100};
        StringBuilder w = new StringBuilder();
        int[] p = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 3000, 150_000, w);
        boolean atTarget = p != null && p[0] == 0 && p[1] == W60Fire.ALCH_MAX; // w70: a full shelf may be alched down to target - ALCH_MAX
        StringBuilder wf0 = new StringBuilder();
        int[] pf = W60Fire.alchPick(BOWS, new int[]{290, 217, 90}, tgt, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, wf0);
        boolean atFloor = pf == null && wf0.toString().equals("no bow over its shelf floor (target - 10, never under half)");
        int[] lowT = {4, 9, 10};
        int[] pl = W60Fire.alchPick(BOWS, new int[]{3, 0, 0}, lowT, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, new StringBuilder());
        int[] pl0 = W60Fire.alchPick(BOWS, new int[]{0, 0, 0}, lowT, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, new StringBuilder());
        int[] pl1 = W60Fire.alchPick(BOWS, new int[]{0, 0, 1}, lowT, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, new StringBuilder());
        // w71 D5: targets 4, 9, 10 keep 2, 5, 5 (half, rounded up), so a small shelf is never emptied
        int[] plFull = W60Fire.alchPick(BOWS, new int[]{4, 9, 10}, lowT, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, new StringBuilder());
        boolean lowFloor = pl != null && pl[0] == 0 && pl[1] == 1 && pl0 == null && pl1 == null && plFull != null && plFull[0] == 2 && plFull[1] == 5
                && W60Fire.floor(0) == 0 && W60Fire.floor(1) == 1 && W60Fire.floor(4) == 2 && W60Fire.floor(9) == 5 && W60Fire.floor(10) == 5 && W60Fire.floor(19) == 10
                && W60Fire.floor(20) == 10 && W60Fire.floor(21) == 11 && W60Fire.floor(100) == 90 && W60Fire.floor(200) == 190;
        boolean never = true; // no target and stock leaves a shelf under half its target after the batch
        for (int t = 0; t <= 40; t++) for (int s = 0; s <= 60; s++) {
            int[] q = W60Fire.alchPick(new int[]{855}, new int[]{s}, new int[]{t}, new int[]{768}, new int[]{768}, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, new StringBuilder());
            if (q != null && (s - q[1] < (t + 1) / 2 || s - q[1] < t - W60Fire.ALCH_MAX || q[1] > W60Fire.ALCH_MAX)) never = false;
        }
        lowFloor &= never;
        StringBuilder wb = new StringBuilder();
        int[] pb = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 309, 150_000, wb);
        boolean fullBroke = pb == null && W60Fire.purseWhy(wb) && wb.toString().equals("coins 309 gp, one cast needs 204 + 300 kept") && !W60Fire.purseWhy(wf0);
        check("3a w70 floor: stock == target -> " + (p == null ? "-" : p[1] + " x bow " + p[0]) + ", stock == target - 10 refused (" + wf0 + "), w71 D5 target 10 or less -> half stays, full shelf at 309 gp (" + wb + ")",
                atTarget && atFloor && lowFloor && fullBroke);
        // 3b w71 D6: the best alch margin (alch - one cast's cost) wins, ties by the larger spare, then by order; the caps hold
        int[] cheapP = {40, 72, 700};
        int[] d1 = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, cheapP, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, new StringBuilder());
        int[] d2 = W60Fire.alchPick(BOWS, new int[]{300, 232, 100}, tgt, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, new StringBuilder());
        int[] d3 = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, cheapP, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 600, 150_000, new StringBuilder());
        int[] d4 = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, cheapP, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 1000, new StringBuilder());
        int[] d5 = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, cheapP, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 47, new StringBuilder());
        int[] d6 = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, new int[]{40, 72, 769}, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, new StringBuilder());
        check("3b w71 D6 best margin: yew (margin -88) beats longbow (-148) -> " + (d1 == null ? "-" : d1[1] + " x bow " + d1[0]) + "; equal margins -> the larger spare; a purse too thin for yew falls to the longbow; day cap still cuts n; guide over alch still out",
                d1 != null && d1[0] == 2 && d1[1] == 10 && d2 != null && d2[0] == 1 && d2[1] == 10 && d3 != null && d3[0] == 0 && d3[1] == 1
                        && d4 != null && d4[0] == 2 && d4[1] == 1 && d5 == null && d6 != null && d6[0] == 0 && d6[1] == 10);
        StringBuilder w2 = new StringBuilder();
        int[] p2 = W60Fire.alchPick(BOWS, new int[]{290, 217, 105}, tgt, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 3000, 150_000, w2);
        boolean yew = p2 != null && p2[0] == 2 && p2[1] == 2;
        StringBuilder w3 = new StringBuilder();
        int[] p3 = W60Fire.alchPick(BOWS, new int[]{290, 217, 105}, tgt, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 309, 150_000, w3);
        boolean broke = p3 == null && w3.toString().startsWith("coins 309 gp");
        StringBuilder w4 = new StringBuilder();
        int[] p4 = W60Fire.alchPick(BOWS, new int[]{290, 217, 105}, tgt, new int[]{48, 72, 800}, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 30000, 150_000, w4);
        boolean dear = p4 == null && w4.toString().startsWith("alch under guide");
        StringBuilder w5 = new StringBuilder();
        int[] p5 = W60Fire.alchPick(BOWS, new int[]{290, 217, 105}, tgt, ALCHV, ALCHV, 59, NAT_P, 2000, FIRE_P, true, 30000, 150_000, w5);
        StringBuilder w6 = new StringBuilder();
        int[] p6 = W60Fire.alchPick(BOWS, new int[]{290, 217, 105}, tgt, ALCHV, ALCHV, 400, NAT_P, 54, FIRE_P, false, 30000, 150_000, w6);
        StringBuilder w7 = new StringBuilder();
        int[] p7 = W60Fire.alchPick(BOWS, new int[]{290, 217, 93}, tgt, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, w7);
        check("3 alchPick: yew +5 over target with 3000 gp -> 2 casts, 309 gp refused (" + w3 + "), guide over alch (" + w4
                        + "), natures (" + w5 + "), fire runes (" + w6 + "), n capped by the spare over the floor " + (p7 == null ? "-" : "" + p7[1]),
                yew && broke && dear && p5 == null && w5.toString().startsWith("nature runes in stock 59")
                        && p6 == null && w6.toString().startsWith("fire runes") && p7 != null && p7[1] == 3);

        // 4 the day cap: batches booked on gross until the cap; never over it, then refused with "day cap"
        long cap = 150_000, booked = 0; int batches = 0; String last = "";
        for (int it = 0; it < 1000; it++) {
            StringBuilder wd = new StringBuilder();
            int[] pd = W60Fire.alchPick(BOWS, new int[]{290, 217, 10_000}, tgt, ALCHV, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, cap - booked, wd);
            if (pd == null) { last = wd.toString(); break; }
            booked += (long) ALCHV[pd[0]] * pd[1]; batches++;
            if (booked > cap) break;
        }
        check("4 day cap: " + batches + " batches minted " + booked + " of " + cap + " gp, then '" + last + "'", booked <= cap && booked > cap - 768 && last.startsWith("day cap"));

        // 5 money model of one batch: wallets + bot-stock value. Bought = paid (sum unchanged); only the alch mints alch x n.
        for (boolean flagOn : new boolean[]{false, true}) {
            long mage = 3000, fletcher = 1000, rc = 1000; int bowStock = 105, natStock = 400;
            long before = mage + fletcher + rc + (long) bowStock * 768 + (long) natStock * NAT_P;
            int n; int bi;
            if (flagOn) { int[] q = W60Fire.alchPick(BOWS, new int[]{290, 217, bowStock}, tgt, ALCHV, ALCHV, natStock, NAT_P, 2000, FIRE_P, true, mage, cap, new StringBuilder()); n = q == null ? 0 : q[1]; bi = q == null ? -1 : q[0]; }
            else { n = 0; bi = -1; for (int i = 0; i < BOWS.length; i++) if (oldProfit(ALCHV[i], ALCHV[i])) { n = 10; bi = i; break; } }
            long bowP = bi < 0 ? 0 : ALCHV[bi];
            // consume: the mage pays the guide, the seller is paid, the stock goes down
            mage -= (bowP + NAT_P) * n; fletcher += bowP * n; rc += (long) NAT_P * n; bowStock -= n; natStock -= n;
            long paid = mage + fletcher + rc + (long) bowStock * 768 + (long) natStock * NAT_P + (bowP + NAT_P) * n; // + the items in the mage's hands
            long minted = (long) (bi < 0 ? 0 : ALCHV[bi]) * n; mage += minted;
            long after = mage + fletcher + rc + (long) bowStock * 768 + (long) natStock * NAT_P;
            check("5 money (" + (flagOn ? "fix1 on" : "fix1 off") + "): n " + n + ", paid-for " + (paid == before) + ", minted " + minted + " (cap " + cap + "), mage net " + (mage - 3000)
                            + ", after - before = " + (after - before) + " = minted - destroyed " + ((bowP + NAT_P) * n),
                    paid == before && minted <= cap && after - before == minted - (bowP + NAT_P) * n && mage >= 0
                            && (flagOn ? n == 2 && minted == 1536 && mage - 3000 == -(long) NAT_P * 2 : n == 0 && minted == 0));
        }

        // 6 crafter batches: Atton208's emerald amulet (u) plan, 28 x (emerald 300 + gold bar 180) = 13,440 gp, purse 5,592
        int[] val = {300, 180}, amt = {1, 1};
        int t = W60Fire.affordableTimes(28, 5592, val, amt, new int[]{0, 0});
        int tBank = W60Fire.affordableTimes(28, 5592, val, amt, new int[]{4, 0});
        int tRich = W60Fire.affordableTimes(28, 20_000, val, amt, new int[]{0, 0});
        int tNone = W60Fire.affordableTimes(28, 400, val, amt, new int[]{0, 0});
        long crafter = 5592, sellers = 0, stockV = 100L * 480, held = 0; long cb = crafter + sellers + stockV + held;
        long cost = 480L * t; crafter -= cost; sellers += cost; stockV -= cost; held += cost; // inputs paid out of the purse, the gatherers paid
        check("6 affordableTimes: 28 -> " + t + " (5280 of 5592 gp), " + tBank + " with 4 emeralds banked, " + tRich + " rich, " + tNone + " at 400 gp; money conserved " + (crafter + sellers + stockV + held == cb),
                t == 11 && tBank == 14 && tRich == 28 && tNone == 0 && crafter >= 0 && crafter + sellers + stockV + held == cb
                        && W60Fire.affordableTimes(3, 960, new int[]{300, 180}, new int[]{2, 1}, new int[]{0, 0}) == 1);
        check("6b affordableTimes with the bank counted first: 4 banked emeralds cover 4 of 12", W60Fire.affordableTimes(12, 4 * 180 + 8 * 480, val, amt, new int[]{4, 0}) == 12
                && W60Fire.affordableTimes(12, 4 * 180 + 8 * 480 - 1, val, amt, new int[]{4, 0}) == 11);

        // 7 skip pacing: one line per key per 10 min
        check("7d dayUsed: yesterday's booked coins read 0 on a new day (review fix: the cap must not stick after a full day)",
                W60Fire.dayUsed("20261128", "20261127", 150_000) == 0 && W60Fire.dayUsed("20261127", "20261127", 149_000) == 149_000 && W60Fire.dayUsed("20261127", "", 5) == 0);
        Map<String, Long> at = new HashMap<>();
        check("7 skipDue: first yes, 9 min later no, 10 min later yes, other key yes",
                W60Fire.skipDue(at, "e:a", 0) && !W60Fire.skipDue(at, "e:a", 540_000) && W60Fire.skipDue(at, "e:b", 540_000) && W60Fire.skipDue(at, "e:a", 600_000));

        // 8 hook shape: whole lines, the old statements kept for the flags-off path (TestW6Magic's pins still match)
        String sa = read(dir, "SmartAdventurers.java"), ar = read(dir, "Artisans.java"), wf = read(dir, "W60Fire.java");
        check("8 wiring: highAlch plan hook, old rules behind w60 == null, gross day book, enchant skip lines, crafter shrink, Artisans flag read in Artisans",
                sa.contains("int[] w60 = W60Fire.ALCH ? W60Fire.alchPlan(bot, ALCH_BOWS) : null; if (W60Fire.ALCH && w60 == null) return false;")
                        && sa.contains("int bow = 0; if (w60 != null) bow = w60[0]; else for (int b : ALCH_BOWS) if (MarketBrain.isSurplus(b) && MarketBrain.stockOf(b) >= 20) { bow = b; break; }")
                        && sa.contains("if (w60 == null) if (alch <= cost) return false;") && sa.contains("int n = w60 != null ? w60[1] : 10;")
                        && sa.contains("if (w60 == null) if (!Ledger.CLERK_FIX2 && !Ledger.alchRoom((long) (alch - cost) * n)) return false;")
                        && sa.contains("if (!W52Coin.ALCH_CAP && w60 == null && !Ledger.alchRoom((long) (alch - cost) * n)) return false;")
                        && sa.contains("if (w60 != null && !W52Coin.ALCH_CAP && !W60Fire.dayBook(bot, (long) alch * n)) return false;")
                        && sa.contains("if (W60Fire.ENCH && row < 0) W60Fire.enchNoRow(bot, m, stock);")
                        && sa.contains("if (W60Fire.ENCH && n <= 0) W60Fire.enchNoQty(")
                        && ar.contains("if (W60_ENCH && \"CRAFTING\".equals(plan.r.trade)") && ar.contains("W60Fire.shrinkCrafting(plan, who);") // w147/w142 append clauses to this condition
                        && ar.contains("static final boolean W60_ENCH = Boolean.getBoolean(\"bots.magic.enchant\") && Boolean.getBoolean(\"bots.magic.enchant.fix1\");")
                        && !wf.contains("RNG.") && !wf.contains("new Random"));
        check("H hour line names the flags on: " + W60Fire.hourLine(), W60Fire.hourLine().startsWith("[W60] hour: alchPlans=") && W60Fire.hourLine().contains(" alchPurse=") == W60Fire.ALCH && W60Fire.hourLine().contains(" alchSkips=") && W60Fire.hourLine().contains(" alchDayBooked=") && W60Fire.hourLine().contains("flags=")); // w71: alchPurse only with alchAll.fix1 on (train-88's line with enchant.fix1 alone)

        // 9 w72 (bots.magic.alchAll.fix2): most casts first, the teleport reserve
        check("9F ALCH2 = ALCH && alchAll.fix2 (" + W60Fire.ALCH2 + "), save " + W60Fire.SAVE, W60Fire.ALCH2 == (W60Fire.ALCH && Boolean.getBoolean("bots.magic.alchAll.fix2")) && W60Fire.SAVE == Long.getLong("bots.magic.alchAll.fix2.save", 1000));
        int[] cheapQ = {40, 72, 700};
        int[] m13 = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, cheapQ, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1300, 150_000, new StringBuilder(), false);
        int[] c13 = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, cheapQ, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1300, 150_000, new StringBuilder(), true);
        int[] c7 = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, cheapQ, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 700, 150_000, new StringBuilder(), true);
        StringBuilder wy = new StringBuilder();
        int[] m7 = W60Fire.alchPick(new int[]{855}, new int[]{100}, new int[]{100}, new int[]{700}, new int[]{768}, 400, NAT_P, 2000, FIRE_P, true, 700, 150_000, wy, false);
        check("9a castsFirst at 1300 gp: " + (c13 == null ? "-" : c13[1] + " x " + BOWS[c13[0]]) + " where margin picks " + (m13 == null ? "-" : m13[1] + " x " + BOWS[m13[0]]) + "; at 700 gp castsFirst " + (c7 == null ? "-" : c7[1] + " x " + BOWS[c7[0]]) + ", yew alone at 700 gp: nothing (" + wy + ")",
                c13 != null && c13[0] == 0 && c13[1] == 5 && m13 != null && m13[0] == 2 && m13[1] == 1 && c7 != null && c7[0] == 0 && c7[1] == 2 && m7 == null && W60Fire.purseWhy(wy));
        int[] cr = W60Fire.alchPick(BOWS, new int[]{300, 227, 100}, tgt, cheapQ, ALCHV, 400, NAT_P, 2000, FIRE_P, true, 1_000_000, 150_000, new StringBuilder(), true);
        check("9b equal n (rich mage, 10 casts on every bow) falls back to the margin: yew", cr != null && cr[0] == 2 && cr[1] == 10);
        // 9c castsFirst=false == the old overload, and castsFirst never casts fewer than the margin pick, over a grid
        boolean same = true, more = true, eqN = true; int grid = 0;
        long[] purses = {0, 309, 504, 700, 900, 1300, 2000, 3000, 5000, 1_000_000};
        int[][] prices = {{48, 72, 768}, {40, 72, 700}, {60, 50, 768}, {48, 72, 800}};
        int[][] stocks = {{300, 227, 100}, {290, 217, 105}, {3, 0, 0}, {310, 230, 93}, {295, 237, 110}};
        long[] days = {150_000, 1000, 47};
        for (long c : purses) for (int[] bp : prices) for (int[] st : stocks) for (long dl : days) for (boolean fs : new boolean[]{true, false}) {
            grid++;
            StringBuilder a1 = new StringBuilder(), a2 = new StringBuilder(), a3 = new StringBuilder();
            int[] o = W60Fire.alchPick(BOWS, st, tgt, bp, ALCHV, 400, NAT_P, 2000, FIRE_P, fs, c, dl, a1);
            int[] f0 = W60Fire.alchPick(BOWS, st, tgt, bp, ALCHV, 400, NAT_P, 2000, FIRE_P, fs, c, dl, a2, false);
            int[] t1 = W60Fire.alchPick(BOWS, st, tgt, bp, ALCHV, 400, NAT_P, 2000, FIRE_P, fs, c, dl, a3, true);
            if (!java.util.Arrays.equals(o, f0) || !a1.toString().equals(a2.toString())) same = false;
            if ((o == null) != (t1 == null) || !a1.toString().equals(a3.toString())) more = false;
            if (o != null && t1 != null && t1[1] < o[1]) more = false;
            if (o != null && t1 != null && t1[1] == o[1] && t1[0] != o[0]) { /* equal n: margin then spare decides in both */ eqN = false; }
        }
        check("9c over " + grid + " cases: castsFirst=false == the old call (pick and reason); castsFirst picks iff margin picks, never fewer casts, same reason on a refusal; equal n -> the same bow", same && more && eqN);
        // 9d saveSkip table
        boolean sv = W60Fire.saveSkip(true, 55, 999, 1000, "artisan-home") && W60Fire.saveSkip(true, 99, 0, 1000, "artisan-bank")
                && W60Fire.saveSkip(true, 55, 350, 1000, "SmartAdventurers$Brain.loiter");
        boolean nv = !W60Fire.saveSkip(false, 55, 350, 1000, "artisan-home") && !W60Fire.saveSkip(true, 54, 350, 1000, "artisan-home") && !W60Fire.saveSkip(true, 55, 1000, 1000, "artisan-home")
                && !W60Fire.saveSkip(true, 55, 350, 1000, "AfkTasks$Runner.flee") && !W60Fire.saveSkip(true, 55, 350, 1000, "rescue-trip") && !W60Fire.saveSkip(true, 55, 350, 1000, "sea-crossing")
                && !W60Fire.saveSkip(true, 55, 350, 1000, "stranded-home") && !W60Fire.saveSkip(true, 55, 350, 1000, "long-teleport") && !W60Fire.saveSkip(true, 55, 350, 1000, "Preflight.out")
                && !W60Fire.saveSkip(true, 55, 350, 1000, "Slayer.go") && !W60Fire.saveSkip(true, 55, 350, 1000, "SmartAdventurers$Brain.shopTick") /* t90 D1: flee + stall rescue share this reason */ && !W60Fire.saveSkip(true, 55, 350, 1000, null) && !W60Fire.saveSkip(true, 55, 350, 1000, "teleport");
        check("9d saveSkip: the four convenience reasons at Magic 55+ under 1000 gp; never off, Magic 54, 1000 gp, flee, rescue, sea crossing, stranded-home, long-teleport, Preflight, Slayer, unknown", sv && nv);
        String sl = W60Fire.saveLine("Mage A", 350, "artisan-home");
        java.util.regex.Pattern sre = java.util.regex.Pattern.compile("^\\[W60\\] alch save .+ keeps \\d+ gp for a cast: walks \\(");
        check("9e save line matches its fire regex, the plan/skip lines do not: " + sl, sre.matcher(sl).find() && sl.equals("[W60] alch save Mage A keeps 350 gp for a cast: walks (artisan-home)")
                && !sre.matcher("[W60] alch plan Mage A: 2 x 839 (stock 300, floor 290)").find() && !sre.matcher("[Magic] alch Mage A skipped: coins 309 gp, one cast needs 204 + 300 kept").find());
        check("9f hour line: save= only with fix2: " + W60Fire.hourLine(), W60Fire.hourLine().contains(" save=") == W60Fire.ALCH2 && W60Fire.saveHook(null, "artisan-home") == false);
        String lg9 = read(dir, "Ledger.java").replace("\r\n", "\n");
        int pt9 = lg9.indexOf("static boolean payTeleport0(Player p, String why) {");
        check("9g wiring: the reserve hook is payTeleport0's second line (after the w52 replayer line, before the W6 cast), alchPlan passes ALCH2",
                pt9 > 0 && lg9.indexOf("            if (W60Fire.ALCH2 && W60Fire.saveHook(p, why)) return false;", pt9) > pt9 && lg9.indexOf("            if (W60Fire.ALCH2 && W60Fire.saveHook(p, why)) return false;", pt9) < lg9.indexOf("if (W6Magic.TELE && W6MagicCast.castTele(p, why)) return true;", pt9)
                        && lg9.indexOf("return W52Coin.virtualTeleport(", pt9) < lg9.indexOf("W60Fire.saveHook(p, why)", pt9)
                        && read(dir, "W60Fire.java").contains("fireStaff(bot), coins, dayLeft, why, ALCH2);"));

        System.out.println("[TestW60Fire] " + pass + " passed, " + fail + " failed");
        if (fail > 0) { System.out.println("FAIL"); System.exit(1); }
    }
}
