package content.custom;

import content.global.skill.crafting.jewellery.JewelleryCrafting;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/**
 * w62-amulet-supply (-Dbots.craft.amulets). Offline main(): args[0] = the addons custom source dir.
 * Executes W62Amulets' pure rules (pick, level gate, cost/fit/purse cap, batch slots, furnace reach), checks the row table
 * against the engine's own JewelleryCrafting.JewelleryItem enum and the strung ids against W8Polish's enchant table (the
 * enchant/kit supply chain), and runs a money model of one batch built from those rules: wallets + OFFLINE + Exchange stock
 * value before == after + designed value-add - shop sink. The in-world steps (walk, JewelleryCrafting.make, stringing,
 * Ledger.consume/supply) need a loaded world; their hook lines are checked by source text. Flags off: nothing runs, no output.
 */
public final class TestW62Amulets {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW62Amulets] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static int count(String hay, String needle) { int n = 0; for (int i = hay.indexOf(needle); i >= 0; i = hay.indexOf(needle, i + 1)) n++; return n; }

    public static void main(String[] args) throws Exception {
        boolean on = Boolean.getBoolean("bots.craft.amulets");
        // class init first, with System.out captured: flags off = no [W62] line and ANY unchanged
        PrintStream out0 = System.out; ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true, "UTF-8"));
        boolean any, wOn;
        try { any = W37Craft.ANY; wOn = W62Amulets.ON; } finally { System.setOut(out0); }
        String initOut = buf.toString("UTF-8");
        String expectWhy = Boolean.getBoolean("bots.craft.amulets.fix1") ? W62Amulets.fix1Why(true, wOn, W16.SPIN_JOB) : null; // w75: an asked-for fix1 missing a parent says so once
        check("class init prints nothing (w75: but the one fix1 why line when fix1 is asked without its parents: " + expectWhy + ")",
                expectWhy == null ? !initOut.contains("[W62]") : count(initOut, "[W62]") == 1 && initOut.contains(expectWhy));
        if (!on) {
            check("flags off: ON false, W37Craft.ANY = gems || potions (unchanged)", !wOn && any == (W37Craft.GEMS || W37Craft.POTIONS));
            check("flags off: plan returns null before touching the player", W62Amulets.plan(null, 0) == null);
            check("flags off: no counters", W62Amulets.runs == 0 && W62Amulets.made == 0 && W62Amulets.spent == 0);
        } else {
            check("flag on: ON and W37Craft.ANY", wOn && any);
            check("flag on: hour line names the flag", W62Amulets.hourLine().startsWith("[W62] hour: runs=0") && W62Amulets.hourLine().endsWith("flags=A"));
        }

        // ---- engine table cross-check (the furnace interface's data) and the supply chain
        boolean eng = true;
        for (int i = 0; i < W62Amulets.ROWS.length; i++) {
            int[] w = W62Amulets.ROWS[i];
            JewelleryCrafting.JewelleryItem j = JewelleryCrafting.JewelleryItem.valueOf(W62Amulets.NAMES[i]);
            boolean hasGem = false, hasBar = false;
            for (int id : j.getItems()) { if (id == w[0]) hasGem = true; if (id == W62Amulets.GOLD_BAR) hasBar = true; }
            eng &= j.getLevel() == w[3] && j.getSendItem() == w[1] && hasGem && hasBar && j.getItems().length == 2;
        }
        check("rows match JewelleryItem (level, unstrung id, gem + gold bar)", eng);
        check("strung ids 1694/1696/1698/1700 = unstrung + 19", W62Amulets.strungOf(1675) == 1694 && W62Amulets.strungOf(1677) == 1696 && W62Amulets.strungOf(1679) == 1698 && W62Amulets.strungOf(1681) == 1700);
        boolean ench = true;
        for (int[] w : W62Amulets.ROWS) { boolean f = false; for (int[] e : W8Polish.ENCH) if (e[0] == w[2]) f = true; ench &= f; }
        check("every strung amulet made is an enchant input (W8Polish.ENCH, w60 enchant.fix1's stock)", ench);
        boolean kit = false; for (int[] e : W8Polish.ENCH) for (int[] s : W8Polish.AMULET_BY_STYLE) for (int k : s) if (k == e[1]) kit = true;
        check("enchant outputs reach the kit.amulets table (1731/1725/1727)", kit);

        // ---- pick and level gate
        boolean[] noGlut = new boolean[4];
        int[] all = {5, 5, 5, 5};
        check("Crafting 23: no row", W62Amulets.pick(23, all, 5, noGlut, 2) == -1);
        check("Crafting 24: sapphire", W62Amulets.pick(24, all, 5, noGlut, 2) == 0);
        check("Crafting 31: emerald, 49: emerald, 50: ruby, 69: ruby, 70: diamond",
                W62Amulets.pick(31, all, 5, noGlut, 2) == 1 && W62Amulets.pick(49, all, 5, noGlut, 2) == 1 && W62Amulets.pick(50, all, 5, noGlut, 2) == 2
                        && W62Amulets.pick(69, all, 5, noGlut, 2) == 2 && W62Amulets.pick(70, all, 5, noGlut, 2) == 3);
        check("diamond in surplus -> ruby", W62Amulets.pick(99, all, 5, new boolean[]{false, false, false, true}, 2) == 2);
        check("too few diamonds -> ruby", W62Amulets.pick(99, new int[]{5, 5, 5, 1}, 5, noGlut, 2) == 2);
        check("no bars -> none", W62Amulets.pick(99, all, 1, noGlut, 2) == -1);

        // ---- batch slots, cost, fit (MIN_PURSE and a quarter of the purse)
        check("batch: 28 free no mould = 9, 10 free = 3, 6 free = 0 (min 2? 5/3=1 -> 0), mould in pack frees a slot",
                W62Amulets.batch(2, 28, 0, 20, 20) == 9 && W62Amulets.batch(2, 10, 0, 20, 20) == 3 && W62Amulets.batch(2, 6, 0, 20, 20) == 0 && W62Amulets.batch(2, 6, 1, 20, 20) == 2
                        && W62Amulets.batch(2, 28, 0, 4, 20) == 4);
        check("cost: own everything + mould = 0; buy 3 bars @150 + 3 gems @500 + 3 wool @2 + mould 5",
                W62Amulets.cost(3, 3, 150, 3, 500, 3, 2, true, 5) == 0 && W62Amulets.cost(3, 0, 150, 0, 500, 0, 2, false, 5) == 3 * 652 + 5);
        check("fit: own everything fits any purse (even 0)", W62Amulets.fit(9, 2, 0, 2_000, 9, 150, 9, 500, 9, 2, true, 5) == 9);
        check("fit: under MIN_PURSE buys nothing", W62Amulets.fit(9, 2, 1_999, 2_000, 0, 150, 0, 500, 0, 2, true, 5) == 0);
        long c4 = W62Amulets.cost(4, 0, 150, 0, 500, 0, 2, false, 5), c5 = W62Amulets.cost(5, 0, 150, 0, 500, 0, 2, false, 5);
        check("fit: a quarter of the purse (purse 4*c4 -> 4, +1 gp short of 5)", W62Amulets.fit(9, 2, 4 * c4, 2_000, 0, 150, 0, 500, 0, 2, false, 5) == 4
                && W62Amulets.fit(9, 2, 4 * c5 - 1, 2_000, 0, 150, 0, 500, 0, 2, false, 5) == 4 && W62Amulets.fit(9, 2, 4 * c5, 2_000, 0, 150, 0, 500, 0, 2, false, 5) == 5);

        // ---- furnace reach (AfkTasks.FURNACES)
        int[][] ft = W62Amulets.furnaceTiles();
        check("Edgeville bank -> Edgeville furnace", W62Amulets.nearest(3094, 3493, 0, ft, W62Amulets.FURNACE_MAX) == 2);
        check("Exchange -> Edgeville furnace (58 tiles)", W62Amulets.nearest(3165, 3487, 0, ft, W62Amulets.FURNACE_MAX) == 2);
        check("Al Kharid bank -> Al Kharid furnace, Falador west bank -> Falador", W62Amulets.nearest(3269, 3167, 0, ft, W62Amulets.FURNACE_MAX) == 3 && W62Amulets.nearest(2946, 3368, 0, ft, W62Amulets.FURNACE_MAX) == 1);
        check("Draynor bank: none in reach; upstairs: none", W62Amulets.nearest(3092, 3243, 0, ft, W62Amulets.FURNACE_MAX) == -1 && W62Amulets.nearest(3094, 3493, 1, ft, W62Amulets.FURNACE_MAX) == -1);

        // ---- money model of one batch (the in-world order: plan buys, furnace makes, strings, supplies)
        money(true); money(false);

        // ---- hook lines (source)
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        String w37 = new String(Files.readAllBytes(new File(dir, "W37Craft.java").toPath()), StandardCharsets.UTF_8);
        String w62 = new String(Files.readAllBytes(new File(dir, "W62Amulets.java").toPath()), StandardCharsets.UTF_8);
        check("W37Craft hooks: ANY, plan third errand, tick and end redirects (kind 2 only), activity text",
                w37.contains("static final boolean ANY = GEMS || POTIONS || W62Amulets.ON;") && w37.contains("if (r == null && W62Amulets.ON) r = W62Amulets.plan(p, now);")
                        && count(w37, "if (r.kind == W62Amulets.KIND) {") == 2 && w37.contains("W62Amulets.tick(b, now); return; }") && w37.contains("W62Amulets.end(b, gaveUp, why); return; }")
                        && w37.contains("kind == W62Amulets.KIND ? \"making amulets\""));
        check("W62: buys only through W37Craft.take (Ledger.consume / shop), sells only through Ledger.supply, engine make call, no RNG",
                count(w62, "Ledger.consume(") == 0 && count(w62, "Ledger.Wallet.pay(") == 0 && count(w62, "Ledger.supply(p, id, n)") == 1 && count(w62, "W37Craft.take(") == 4
                        && w62.contains("JewelleryCrafting.make(p, JewelleryCrafting.JewelleryItem.valueOf(NAMES[r.row]), left)") && !w62.contains("Random") && !w62.contains("RNG.") && !w62.contains("nextInt("));
        check("W62 log tags", w62.contains("\"[W62] amulet \" + p.getUsername() + (gaveUp ? \" gave up (\" + why + \"), \" : \" \") + \"made \" + str + \" x \"") && w62.contains("\"[W62] hour: runs=\""));
        check("CRLF kept", w62.contains("\r\n") && !w62.replace("\r\n", "").contains("\n") && !w37.replace("\r\n", "").contains("\n"));

        // w72 (bots.craft.amulets.fix1): the Crafting ladder 10 -> 23 (executed: flaxTurn, ladderLine, levelSay)
        check("L0 FIX1 = ON && amulets.fix1 (" + W62Amulets.FIX1 + "), share " + W62Amulets.FLAX_SHARE + " every " + W62Amulets.FLAX_EVERY,
                W62Amulets.FIX1 == (W62Amulets.ON && Boolean.getBoolean("bots.craft.amulets.fix1")) && W62Amulets.FLAX_SHARE == Integer.getInteger("bots.craft.amulets.fix1.share", 20));
        check("L1 flaxTurn: Crafting 9 no, 10 yes, 23 yes, 24 no (the amulet itself)", !W62Amulets.flaxTurn(true, 9, 3, 3, true) && W62Amulets.flaxTurn(true, 10, 3, 3, true)
                && W62Amulets.flaxTurn(true, 23, 3, 3, true) && !W62Amulets.flaxTurn(true, 24, 3, 3, true));
        check("L2 flaxTurn: out of the share no, turn not due no, flag off no, every 1 yes", !W62Amulets.flaxTurn(true, 15, 3, 3, false) && !W62Amulets.flaxTurn(true, 15, 4, 3, true)
                && !W62Amulets.flaxTurn(false, 15, 3, 3, true) && W62Amulets.flaxTurn(true, 15, 7, 1, true));
        boolean ladder = true; for (int c = 1; c <= 99; c++) { boolean wool = W16.woolTurn(true, c, 3, 3, true, 0, 150), flax = W62Amulets.flaxTurn(true, c, 3, 3, true); if (wool && flax || (c < 24) != (wool || flax)) ladder = false; }
        check("L3 the ladder: every level under 24 has exactly one turn kind (wool under 10, flax 10..23), none from 24", ladder);
        java.util.regex.Pattern lre = java.util.regex.Pattern.compile("^\\[W62\\] ladder .+ takes a flax turn \\(Crafting \\d+, amulets at 24\\)");
        String ll = W62Amulets.ladderLine("Seersbot", 12);
        check("L4 ladder line matches its fire regex; the level line does not: " + ll, lre.matcher(ll).find() && ll.equals("[W62] ladder Seersbot takes a flax turn (Crafting 12, amulets at 24)")
                && !lre.matcher(W62Amulets.levelLine("Seersbot", 12)).find());
        PrintStream o9 = System.out; ByteArrayOutputStream b9 = new ByteArrayOutputStream();
        System.setOut(new PrintStream(b9, true, "UTF-8"));
        try { W62Amulets.levelSay("w72-lvl", 12, 5_000_000L); W62Amulets.levelSay("w72-lvl", 12, 5_000_000L + 3_599_999L); W62Amulets.levelSay("w72-lvl2", 13, 5_000_000L); W62Amulets.levelSay("w72-lvl", 12, 5_000_000L + 3_600_000L); } finally { System.setOut(o9); }
        String lv = b9.toString("UTF-8");
        check("L5 levelSay: one line per bot per hour (" + count(lv, "[W62] level ") + " lines)", count(lv, "[W62] level w72-lvl has Crafting 12, amulets need 24") == 2 && count(lv, "[W62] level w72-lvl2 has") == 1);
        check("L6 pick() unchanged: Crafting 23 no row, 24 sapphire", W62Amulets.pick(23, new int[]{9, 9, 9, 9}, 5, new boolean[4], 2) == -1 && W62Amulets.pick(24, new int[]{9, 9, 9, 9}, 5, new boolean[4], 2) == 0);
        // w75 (bots.craft.amulets.fix1 visibility): the a50 pair gave fix1 without bots.craft.amulets, so FIX1 was false (0 turns, 0 lines, no hour line)
        check("V1 fix1Why: not asked -> null; asked without amulets -> names bots.craft.amulets; without spinJob -> names spinJob; both -> null",
                W62Amulets.fix1Why(false, false, false) == null && W62Amulets.fix1Why(true, false, true).contains("-Dbots.craft.amulets is off")
                && W62Amulets.fix1Why(true, true, false).contains("-Dbots.craft.spinJob is off") && W62Amulets.fix1Why(true, true, true) == null
                && W62Amulets.fix1Why(true, false, false).startsWith("[W62] fix1 asked"));
        check("V2 flax hour line text", W62Amulets.flaxHourLine(5, 3, 7).equals("[W62] flax hour: turns=5 starts=3 lines=7"));
        check("V3 D5 hourMs clamp: 0 / negative -> 1000 ms, 1000+ kept", W62Amulets.hourMs(0) == 1000L && W62Amulets.hourMs(-5) == 1000L && W62Amulets.hourMs(Long.MIN_VALUE) == 1000L
                && W62Amulets.hourMs(1000L) == 1000L && W62Amulets.hourMs(3_600_000L) == 3_600_000L);
        if (args.length > 0) {
            String w62s = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[0], "W62Amulets.java")), java.nio.charset.StandardCharsets.UTF_8);
            String sa75 = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[0], "SmartAdventurers.java")), java.nio.charset.StandardCharsets.UTF_8);
            check("V4 source: the timer period is clamped and the flax line prints only under FIX1, inside the ON-only timer",
                    w62s.contains("long ms = hourMs(Long.getLong(\"w62.hourMs\"") && w62s.contains("if (FIX1) System.out.println(flaxHourLine(flaxTurns, flaxStarts, levelLines));")
                    && w62s.indexOf("if (FIX1) System.out.println(flaxHourLine") > w62s.indexOf("if (ON) { // the hour line only"));
            check("V5 source: the why line reads nothing unless fix1 is asked", w62s.contains("if (Boolean.getBoolean(\"bots.craft.amulets.fix1\")) { // w75"));
            check("V6 source: the lift and the ladder line use the same job test (flax, no hunt, chain 0)",
                    sa75.contains("if (w16T != null && j.hunt == null && j.chain == 0 && j.task == w16T)")
                    && sa75.contains("w16Want == AfkTasks.Task.FLAX && job.hunt == null && job.chain == 0 && job.task == AfkTasks.Task.FLAX && errandFor == null) { W62Amulets.flaxStarts++;"));
        } else check("V4-V6 source checks need args[0] = the source dir", false);
        System.out.println("[TestW62Amulets] RESULT " + (fail == 0 ? "PASS" : "FAIL") + " pass=" + pass + " fail=" + fail + " flags=" + (on ? "on" : "off"));
        System.exit(fail == 0 ? 0 : 1);
    }

    // ---------------------------------------------------------------- money model
    static final Map<String, Long> WALLET = new HashMap<>(), OFFLINE = new HashMap<>();
    static final Map<Integer, Integer> STOCK = new HashMap<>();
    static final Map<Integer, String> SELLER = new HashMap<>();
    static final Map<Integer, Long> VALUE = new HashMap<>();
    static long sink;

    /** Ledger.consume's money: buyer pays unit * n, the lot's seller is credited (online wallet, else the OFFLINE queue). */
    static int consume(String buyer, int id, int n) {
        int take = Math.min(n, STOCK.getOrDefault(id, 0));
        long unit = VALUE.get(id);
        take = (int) Math.min(take, WALLET.get(buyer) / unit);
        if (take <= 0) return 0;
        STOCK.merge(id, -take, Integer::sum);
        WALLET.merge(buyer, -unit * take, Long::sum);
        String s = SELLER.get(id);
        if (WALLET.containsKey(s)) WALLET.merge(s, unit * take, Long::sum); else OFFLINE.merge(s, unit * take, Long::sum);
        return take;
    }
    static long total() { long t = 0; for (long v : WALLET.values()) t += v; for (long v : OFFLINE.values()) t += v; for (Map.Entry<Integer, Integer> e : STOCK.entrySet()) t += e.getValue() * VALUE.get(e.getKey()); return t; }

    static void money(boolean flagRun) {
        WALLET.clear(); OFFLINE.clear(); STOCK.clear(); SELLER.clear(); VALUE.clear(); sink = 0;
        final int GEM = 1603, BAR = W62Amulets.GOLD_BAR, WOOL = W62Amulets.WOOL, MOULD = W62Amulets.MOULD, UNSTR = 1679, STR = 1698;
        VALUE.put(GEM, 1_000L); VALUE.put(BAR, 300L); VALUE.put(WOOL, 2L); VALUE.put(MOULD, 5L); VALUE.put(UNSTR, 1_500L); VALUE.put(STR, 1_700L);
        WALLET.put("crafter", 40_000L); WALLET.put("miner", 1_000L);
        STOCK.put(GEM, 10); SELLER.put(GEM, "miner"); STOCK.put(BAR, 12); SELLER.put(BAR, "smith"); // the smith is offline: paid into OFFLINE
        long before = total(), wallets0 = WALLET.get("crafter");
        long add = 0;
        int n = 0;
        if (flagRun) {
            int buyG = W37Craft.buyable(STOCK.get(GEM), W37Craft.STOCK_PCT), buyB = W37Craft.buyable(STOCK.get(BAR), W37Craft.STOCK_PCT);
            int row = W62Amulets.pick(50, new int[]{0, 0, buyG, 0}, buyB, new boolean[4], W62Amulets.MIN_N);
            n = W62Amulets.batch(W62Amulets.MIN_N, 28, 0, buyG, buyB);
            n = W62Amulets.fit(n, W62Amulets.MIN_N, wallets0, W62Amulets.MIN_PURSE, 0, VALUE.get(BAR), 0, VALUE.get(GEM), 0, VALUE.get(WOOL), false, VALUE.get(MOULD));
            check("model: ruby row, batch 5 (half of 10 gems), fits a quarter of 40k", row == 2 && n == 5 && W62Amulets.cost(n, 0, 300, 0, 1000, 0, 2, false, 5) <= wallets0 / 4);
            long shop = VALUE.get(MOULD) + n * VALUE.get(WOOL); // the shop items: coins leave the game
            WALLET.merge("crafter", -shop, Long::sum); sink += shop;
            int g = consume("crafter", GEM, n), b = consume("crafter", BAR, n);
            int made = Math.min(g, b); // JewelleryCrafting.make, then stringing (one wool each)
            STOCK.merge(STR, made, Integer::sum); SELLER.put(STR, "crafter"); // Ledger.supply under the crafter's name
            add = W62Amulets.valueAdd(made, VALUE.get(STR), VALUE.get(GEM), VALUE.get(BAR), VALUE.get(WOOL)); // inputs used up (wool incl.) vs outputs supplied
            check("model: miner +5000, smith offline +1500, crafter -(6500+15)", WALLET.get("miner") == 6_000 && OFFLINE.get("smith") == 1_500 && WALLET.get("crafter") == 40_000 - 6_500 - 15);
            check("model: designed value-add 5 x (1700 - 1000 - 300 - 2) = 1990", add == 1_990);
        }
        long after = total();
        if (flagRun) {
            long stockDelta = (long) n * VALUE.get(STR) - (long) n * VALUE.get(GEM) - (long) n * VALUE.get(BAR); // outputs supplied - stock inputs consumed
            check("model conserved: before " + before + " + stock value-add " + stockDelta + " - shop sink " + sink + " == after " + after, before + stockDelta - sink == after);
            check("model: designed value-add = stock value-add - the shop wool used up", add == stockDelta - (long) n * VALUE.get(WOOL));
        } else check("model flags off: nothing moves (before == after == " + before + ")", before == after && sink == 0);
    }
}
