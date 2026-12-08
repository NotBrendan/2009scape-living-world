package content.custom;

import content.global.skill.crafting.jewellery.JewelleryCrafting;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w95 (-Dbots.craft.w62low, default off, needs -Dbots.craft.amulets; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW95CraftLow <addons-src>/content/custom
 * Run bare (off), with -Dbots.craft.w62low=true alone (inert: amulets off) and with both flags. The pure rules are called;
 * the W62Amulets wiring is read from the source: every hook sits behind W95CraftLow.ON, the low plan reuses W62's caps,
 * and W95CraftLow has no pay or sell site of its own.
 */
public final class TestW95CraftLow {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW95CraftLow] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean asked = Boolean.getBoolean("bots.craft.w62low"), amulets = Boolean.getBoolean("bots.craft.amulets"), on = asked && amulets;
        PrintStream out0 = System.out; ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true, "UTF-8"));
        boolean wOn;
        try { wOn = W95CraftLow.ON; } finally { System.setOut(out0); }
        String init = buf.toString("UTF-8");
        System.out.println("[TestW95CraftLow] flags: w62low=" + asked + " amulets=" + amulets);

        // ---------------------------------------------------------------- flag, init, hourly line
        check("F1 ON = amulets && w62low (default off)", wOn == on);
        check("F2 class init: silent unless w62low is asked without amulets (one why line)", asked && !amulets ? count(init, "[W95] w62low asked but -Dbots.craft.amulets is off") == 1 : !init.contains("[W95]"));
        String hl = W62Amulets.hourLine();
        check("F3 W62 hour line: low suffix only when ON, flags= stays last", hl.contains(" low=runs:") == on && hl.endsWith(amulets ? "flags=A" : "flags=-")
                && (on ? hl.contains(W95CraftLow.tail() + " flags=") : true));
        check("F4 off: plan returns null before touching the player", on || W95CraftLow.plan(null, 0, 5) == null);
        check("F5 off: no low counters", on || W95CraftLow.runs == 0 && W95CraftLow.made == 0 && W95CraftLow.spent == 0);

        // ---------------------------------------------------------------- engine cross-check
        boolean eng = true;
        for (int i = 0; i < W95CraftLow.ROWS.length; i++) {
            int[] w = W95CraftLow.ROWS[i];
            JewelleryCrafting.JewelleryItem j = JewelleryCrafting.JewelleryItem.valueOf(W95CraftLow.NAMES[i]);
            eng &= j.getLevel() == w[2] && j.getSendItem() == w[0] && j.getItems().length == 1 && j.getItems()[0] == W62Amulets.GOLD_BAR;
        }
        check("E1 rows match JewelleryItem (level, product, gold bar only): ring 5/1635, necklace 6/1654, amulet 8/1673", eng
                && W95CraftLow.ROWS[0][0] == 1635 && W95CraftLow.ROWS[1][0] == 1654 && W95CraftLow.ROWS[2][0] == 1673
                && W95CraftLow.ROWS[0][2] == 5 && W95CraftLow.ROWS[1][2] == 6 && W95CraftLow.ROWS[2][2] == 8);
        check("E2 moulds: ring 1592, necklace 1597, amulet 1595 (= JewelleryCrafting's)", W95CraftLow.ROWS[0][1] == JewelleryCrafting.RING_MOULD
                && W95CraftLow.ROWS[1][1] == JewelleryCrafting.NECKLACE_MOULD && W95CraftLow.ROWS[2][1] == JewelleryCrafting.AMULET_MOULD && W62Amulets.MOULD == 1595);

        // ---------------------------------------------------------------- pure rules
        boolean[] none = new boolean[3];
        check("P1 pick: Crafting 4 none, 5 ring, 6/7 necklace, 8 amulet, 23 amulet", W95CraftLow.pick(4, 9, none, 2) == -1 && W95CraftLow.pick(5, 9, none, 2) == 0
                && W95CraftLow.pick(6, 9, none, 2) == 1 && W95CraftLow.pick(7, 9, none, 2) == 1 && W95CraftLow.pick(8, 9, none, 2) == 2 && W95CraftLow.pick(23, 9, none, 2) == 2);
        check("P2 pick: from 24 never (the gem row wins); W62 pick at 24 = sapphire", W95CraftLow.pick(24, 9, none, 2) == -1 && W95CraftLow.pick(99, 9, none, 2) == -1
                && W62Amulets.pick(24, new int[]{9, 9, 9, 9}, 9, new boolean[4], 2) == 0 && W62Amulets.pick(23, new int[]{9, 9, 9, 9}, 9, new boolean[4], 2) == -1);
        check("P3 pick: bars under min none; surplus row skipped to the next lower", W95CraftLow.pick(8, 1, none, 2) == -1 && W95CraftLow.pick(8, 9, new boolean[]{false, false, true}, 2) == 1
                && W95CraftLow.pick(5, 9, new boolean[]{true, false, false}, 2) == -1);
        check("P4 batch: MAX_N cap, slots (mould takes one), bars", W95CraftLow.batch(2, 28, 0, 50) == W62Amulets.MAX_N && W95CraftLow.batch(2, 5, 0, 50) == 4
                && W95CraftLow.batch(2, 5, 1, 50) == 5 && W95CraftLow.batch(2, 28, 1, 3) == 3 && W95CraftLow.batch(2, 1, 0, 9) == 0);
        check("P5 fit: own bars + mould buy nothing (fits any purse); bought bars keep W62's quarter-purse and MIN_PURSE rule",
                W95CraftLow.fit(9, 2, 0, 9, 150, true, 5) == 9
                && W95CraftLow.fit(9, 2, 1_999, 0, 150, true, 5) == 0
                && W95CraftLow.fit(9, 2, 4_000, 0, 150, true, 5) == 6
                && W95CraftLow.fit(9, 2, 4_000, 0, 150, false, 5) == 6 && W95CraftLow.fit(9, 2, 4_000, 0, 150, false, 200) == 5);
        check("P6 isLow: rows 4..6 only", !W95CraftLow.isLow(0) && !W95CraftLow.isLow(3) && W95CraftLow.isLow(4) && W95CraftLow.isLow(6) && !W95CraftLow.isLow(7));
        String sl = W95CraftLow.startLine("Bot1", 5, 0, null, 5, 0, 0, 0);
        check("P7 start line: " + sl, sl.startsWith("[W62] low Bot1 -> 5 x gold ring at the furnace") && sl.endsWith(", Crafting 5 (own)"));

        // ---------------------------------------------------------------- wiring (source)
        String g = read(dir, "W62Amulets.java"), c = read(dir, "W95CraftLow.java");
        check("W1 W62Amulets: exactly 4 hooks, each behind W95CraftLow.ON", count(g, "W95CraftLow.") == 10 && count(g, "W95CraftLow.ON") == 4
                && g.contains("if (level < ROWS[0][3] && W95CraftLow.ON) { W37Craft.Run low = W95CraftLow.plan(p, now, level); if (low != null) return low; }")
                && g.contains("if (W95CraftLow.ON && r != null && W95CraftLow.isLow(r.row)) { W95CraftLow.tick(b, now); return; }")
                && g.contains("if (W95CraftLow.ON && W95CraftLow.isLow(r.row)) { W95CraftLow.end(b, gaveUp, why); return; }")
                && g.contains("+ (W95CraftLow.ON ? W95CraftLow.tail() : \"\") + \" flags=\""));
        check("W2 the low hook sits before the skipLevel return (a null low plan still counts skip=level)", g.indexOf("W95CraftLow.plan(p, now, level)") < g.indexOf("if (level < ROWS[0][3]) { skipLevel++;"));
        check("M1 money: no pay or sell site in W95CraftLow (buys via W37Craft.take, sells via W62Amulets.sell)", count(c, "Ledger.consume(") == 0 && count(c, "Ledger.Wallet.pay(") == 0
                && count(c, "Ledger.supply(") == 0 && count(c, "W37Craft.take(") == 2 && count(c, "W62Amulets.sell(") == 1 && count(c, "shopOk") == 0
                && c.contains("W37Craft.take(p, GOLD_BAR, n - W62Amulets.inPack(p, GOLD_BAR), buy > 0, false, r)") && c.contains("buy = W112CraftBuy.ON ? ") && c.contains("bars = ownBar + buy;") && !c.contains("W37Craft.buyable("));
        check("M2 caps: W62 hour cap + capUse, low sub-cap + lowCapUse, W62 fit, reserved run", c.contains("W62Amulets.capOk(now, W62Amulets.RUNS_HOUR) || !lowCapOk(now, LOW_HOUR)") && count(c, "W62Amulets.capUse(); lowCapUse();") == 1
                && c.contains("W62Amulets.fit(") && c.contains("r.reserved = true"));
        check("C1 low sub-cap: default half of runsPerHour (" + W95CraftLow.LOW_HOUR + "), knob bots.w62.lowPerHour", W95CraftLow.LOW_HOUR == Math.max(1, Integer.getInteger("bots.w62.lowPerHour", Math.max(1, W62Amulets.RUNS_HOUR / 2)))
                && (Integer.getInteger("bots.w62.lowPerHour") != null || W95CraftLow.LOW_HOUR == 3));
        boolean c2 = W95CraftLow.lowCapOk(10_000_000L, 2); W95CraftLow.lowCapUse(); boolean c3 = W95CraftLow.lowCapOk(10_000_001L, 2); W95CraftLow.lowCapUse();
        boolean c4 = !W95CraftLow.lowCapOk(10_000_002L, 2), c5 = W95CraftLow.lowCapOk(13_600_000L, 2); W95CraftLow.hourStart = 0; W95CraftLow.hourRuns = 0;
        check("C2 lowCapOk: 2 per hour, third refused, next hour open again", c2 && c3 && c4 && c5);
        check("C3 tail has valueIn/valueOut", W95CraftLow.tail().contains(",valueIn:0,valueOut:0,") || on);
        check("M3 engine make call, no RNG, CRLF", c.contains("JewelleryCrafting.make(p, JewelleryCrafting.JewelleryItem.valueOf(NAMES[i]), left)") && !c.contains("Random") && !c.contains("nextInt(")
                && c.contains("\r\n") && !c.replace("\r\n", "").contains("\n") && !g.replace("\r\n", "").contains("\n"));

        System.out.println("[TestW95CraftLow] RESULT " + (fail == 0 ? "PASS" : "FAIL") + " pass=" + pass + " fail=" + fail + " flags=" + (on ? "on" : "off"));
        if (fail > 0) System.exit(1);
    }
}
