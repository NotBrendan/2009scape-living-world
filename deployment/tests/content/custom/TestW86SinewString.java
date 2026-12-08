package content.custom;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * w86 A4 sinew -> crossbow string (the design notes, unit tests 1-7). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW86SinewString <addons-src>/content/custom
 * Run it bare (flag off) and with -Dartisans.sinewString=true. The pure rules are W86Sinew's; the recipe list is rebuilt here
 * from artisan-recipes.json with loadRecipes' own rule (Artisans cannot class-init outside a world), and the wiring in
 * Artisans is read from the source, including that every hook is behind Artisans.A4S.
 */
public final class TestW86SinewString {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW86SinewString] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String s, String part) { int n = 0, i = 0; while ((i = s.indexOf(part, i)) >= 0) { n++; i += part.length(); } return n; }

    /** loadRecipes' JSON loop (Artisans.java:291-312), with the COOK map it fills. */
    static List<Artisans.Recipe> load(String json, Map<Integer, int[]> cook) throws Exception {
        List<Artisans.Recipe> out = new ArrayList<>();
        org.json.simple.JSONArray arr = (org.json.simple.JSONArray) new org.json.simple.parser.JSONParser().parse(json);
        Set<String> trades = new HashSet<>(java.util.Arrays.asList("SMELTING", "SMITHING", "FLETCHING", "COOKING", "HERBLORE", "CRAFTING", "RUNECRAFTING"));
        for (Object o : arr) {
            org.json.simple.JSONObject j = (org.json.simple.JSONObject) o;
            if (!trades.contains(String.valueOf(j.get("trade")).toUpperCase())) continue;
            Artisans.Recipe r = new Artisans.Recipe();
            r.trade = ((String) j.get("trade")).toUpperCase(); r.name = String.valueOf(j.get("productName"));
            r.product = ((Number) j.get("product")).intValue();
            r.amount = Math.max(1, ((Number) j.getOrDefault("amount", 1L)).intValue());
            r.level = ((Number) j.getOrDefault("level", 1L)).intValue();
            org.json.simple.JSONArray ins = (org.json.simple.JSONArray) j.get("inputs");
            if (ins == null || ins.isEmpty()) continue;
            r.inIds = new int[ins.size()]; r.inAmts = new int[ins.size()];
            for (int k = 0; k < ins.size(); k++) { org.json.simple.JSONObject in2 = (org.json.simple.JSONObject) ins.get(k); r.inIds[k] = ((Number) in2.get("id")).intValue(); r.inAmts[k] = Math.max(1, ((Number) in2.get("amount")).intValue()); }
            out.add(r);
            if (r.trade.equals("COOKING") && r.inIds.length == 1 && r.inAmts[0] == 1 && r.amount == 1) cook.put(r.inIds[0], new int[]{r.product, r.level});
        }
        return out;
    }
    /** Artisans.refineRecipe (Artisans.java:54) with its w86 hook; Artisans cannot class-init here, so the loop is copied. */
    static Artisans.Recipe refineModel(boolean a4s, List<Artisans.Recipe> rs, String trade, int inputId) {
        Set<Integer> staples = new HashSet<>(java.util.Arrays.asList(227, 229, 1925, 1931, 1935, 1733, 1734, 1755, 2347));
        for (Artisans.Recipe r : rs) {
            if (!r.trade.equals(trade) || r.inIds == null) continue;
            if (a4s && W86Sinew.hidden(true, r)) continue;
            boolean uses = false, others = true;
            for (int in : r.inIds) { if (in == inputId) uses = true; else if (!staples.contains(in)) others = false; }
            if (uses && others) return r;
        }
        return null;
    }
    /** Companions.errand's cook-row loop (Companions.java:276) with its w86 hook; every raw input counts as gatherable here. */
    static Artisans.Recipe errandModel(boolean a4s, List<Artisans.Recipe> rs, int itemId) {
        for (Artisans.Recipe r : rs) {
            if (r.product != itemId || r.inIds == null || r.inIds.length != 1 || r.trade == null || !r.trade.toUpperCase().contains("COOK")) continue;
            if (a4s && W86Sinew.errandSkips(r)) continue;
            return r;
        }
        return null;
    }
    /** PlayerTrades.want's crafter branch (PlayerTrades.java:421) with its w86 hook. */
    static int wantModel(boolean a4s, List<Artisans.Recipe> rs, String trade, int id, int bank) {
        for (Artisans.Recipe r : rs) {
            if (!trade.equalsIgnoreCase(r.trade) || r.inIds == null) continue;
            if (a4s && W86Sinew.isRow(r)) { int w = W86Sinew.want(true, r, id, bank); if (w >= 0) return w; continue; }
            for (int in : r.inIds) if (in == id) return Math.max(0, 500 - bank);
        }
        return 0;
    }
    static Set<Integer> inputs(List<Artisans.Recipe> rs) { Set<Integer> s = new HashSet<>(); for (Artisans.Recipe r : rs) for (int in : r.inIds) s.add(in); return s; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String ar = read(dir, "Artisans.java"), ws = read(dir, "W86Sinew.java"), rec = read(dir, "artisan-recipes.json");
        final boolean on = Boolean.getBoolean("artisans.sinewString");

        // F: flag and knobs
        check("F flag follows -Dartisans.sinewString (" + on + "), shelf " + W86Sinew.SHELF + " capHour " + W86Sinew.CAP_HOUR + ", flags line " + W86Sinew.flagsLine(),
                W86Sinew.ON == on && W86Sinew.SHELF == Math.max(0, Integer.getInteger("artisans.sinewString.shelf", 30)) && W86Sinew.CAP_HOUR == Math.max(0, Integer.getInteger("artisans.sinewString.capHour", 60))
                        && ar.contains("static final boolean A4S = Boolean.getBoolean(\"artisans.sinewString\");") && ws.contains("Integer.getInteger(\"artisans.sinewString.shelf\", 30)") && ws.contains("Integer.getInteger(\"artisans.sinewString.capHour\", 60)"));

        // 1. flag off: the base recipe list, COOK 2132 -> 2142, target untouched
        Map<Integer, int[]> cook = new HashMap<>();
        List<Artisans.Recipe> base = load(rec, cook);
        Set<Integer> baseIn = inputs(base);
        int offAdded = W86Sinew.addRows(false, base);
        boolean noJson = !rec.matches("(?s).*\"product\"\\s*:\\s*943[68]\\b.*");
        check("1 flag off: 472 recipes (" + base.size() + "), addRows(off) adds " + offAdded + ", COOK.get(2132) = " + (cook.get(2132) == null ? "null" : cook.get(2132)[0]) + ", no 9436/9438 row in the JSON " + noJson,
                base.size() == 472 && offAdded == 0 && cook.get(2132) != null && cook.get(2132)[0] == 2142 && noJson && inputs(base).equals(baseIn)
                        && W86Sinew.shelfCap(false, 9436, 200) == 200 && W86Sinew.shelfCap(false, 9438, 450) == 450);

        // 1b. wiring: every hook in Artisans sits behind A4S (flag off = train-96 behaviour; W86Sinew never loads)
        boolean gated = true; int hooks = 0;
        for (String line : ar.split("\n")) if (line.contains("W86Sinew.")) { hooks++; if (!line.contains("if (A4S") && !line.contains("A4S ?") && !line.contains("A4S &&")) { gated = false; System.out.println("[TestW86SinewString]   ungated: " + line.trim()); } }
        int cookPut = ar.indexOf("AfkTasks.Runner.COOK.put(r.inIds[0]"), addAt = ar.indexOf("if (A4S) W86Sinew.addRows(W86Sinew.BOTH, RECIPES);"), tableEnd = ar.indexOf("static boolean tradeable(int id)");
        check("1b wiring: " + hooks + " W86Sinew hooks in Artisans, all behind A4S; addRows after the COOK loop, inside loadRecipes; target returns t with A4S off; W86Sinew never touches COOK",
                gated && hooks == 9 && cookPut > 0 && addAt > cookPut && addAt < tableEnd && ar.contains("if (A4S) return W86Sinew.shelfCap(true, id, base + MarketBrain.demandBoost(id, base));")
                        && ar.indexOf("return base + MarketBrain.demandBoost(id, base);") > ar.indexOf("if (A4S) return W86Sinew.shelfCap(true, id, base + MarketBrain.demandBoost(id, base));") && !ws.contains("COOK.") && !ws.contains("AfkTasks"));

        // 2. flag on (w101: both flags): 2 rows + the six u-bow rows, COOK unchanged, INPUTS gains 9436 and the 6 stocks + 6 limbs
        Map<Integer, int[]> cook2 = new HashMap<>();
        List<Artisans.Recipe> withRows = load(rec, cook2);
        int added = W86Sinew.addRows(true, withRows);
        Set<Integer> gain = inputs(withRows); gain.removeAll(baseIn);
        Artisans.Recipe s = W86Sinew.sinewRow, c = W86Sinew.stringRow;
        check("2 flag on: addRows adds " + added + " (" + withRows.size() + "), COOK.get(2132) still " + cook2.get(2132)[0] + ", INPUTS gains " + gain,
                added == 8 && withRows.size() == 480 && cook2.get(2132)[0] == 2142 && cook2.size() == cook.size() && gain.size() == 13 && gain.contains(9436)
                        && s != null && "COOKING".equals(s.trade) && s.level == 1 && s.product == 9436 && s.inIds[0] == 2132 && s.inAmts[0] == 1 && s.amount == 1
                        && c != null && "CRAFTING".equals(c.trade) && c.level == 10 && c.product == 9438 && c.inIds[0] == 9436 && c.inAmts[0] == 1 && c.amount == 1
                        && W86Sinew.isRow(s) && W86Sinew.isRow(c) && !W86Sinew.isRow(base.get(0)));

        // 3. shelf: never above .shelf, demandBoost (up to 4x base) and a glut want included; other ids untouched
        boolean shelf = true;
        for (int b : new int[]{10, 30, 100, 150, 200}) for (int boost = 0; boost <= 4 * b; boost += b) {
            int t = b + boost;
            if (W86Sinew.shelfCap(true, 9436, t) > W86Sinew.SHELF || W86Sinew.shelfCap(true, 9438, t) > W86Sinew.SHELF || W86Sinew.shelfCap(true, 9436, 2 * t) > W86Sinew.SHELF) shelf = false;
            if (W86Sinew.shelfCap(true, 2142, t) != t || W86Sinew.shelfCap(true, 9174, t) != (W86Sinew.BOTH ? Math.min(t, W101Ubow.SHELF) : t)) shelf = false; // w101: crossbow X at the u shelf with both flags
        }
        check("3 shelf: target/want for 9436, 9438 <= " + W86Sinew.SHELF + " with demandBoost and glut; other ids unchanged; choose() caps want after the glut line",
                shelf && W86Sinew.shelfCap(true, 9438, 1000) == Math.min(1000, W86Sinew.SHELF)
                        && ar.indexOf("if (A4S) want = W86Sinew.shelfCap(true, r.product, want);") > ar.indexOf("if (glut && active(r.product))"));

        // 4. hour cap
        long h0 = 900_000L * 3_600_000L, h1 = h0 + 3_600_000L;
        int cap = W86Sinew.CAP_HOUR, skips0 = W86Sinew.capSkips;
        boolean capOk = W86Sinew.capTimes(c, h0, 28) == Math.min(28, cap) && W86Sinew.capTimes(s, h0, 28) == 28;
        int booked = 0;
        while (booked < cap) { int t = Math.min(28, cap - booked); capOk &= W86Sinew.fits(c, h0 + 1000, t); W86Sinew.bought(c, h0 + 1000, t); booked += t; }
        int after = W86Sinew.capTimes(c, h0 + 2000, 5);
        boolean refused = !W86Sinew.fits(c, h0 + 2000, 1);
        int skipsFull = W86Sinew.capSkips - skips0;
        int next = W86Sinew.capTimes(c, h1, 5);
        boolean wiredCap = ar.indexOf("if (A4S) times = W86Sinew.capTimes(r, System.currentTimeMillis(), times);") > 0
                && ar.indexOf("if (A4S) times = W86Sinew.capTimes(") < ar.indexOf("if (times <= 0) continue;", ar.indexOf("if (A4S) times = W86Sinew.capTimes("))
                && ar.indexOf("if (A4S && !W86Sinew.fits(plan.r") < ar.indexOf("long cost = 0;", ar.indexOf("static synchronized boolean buyInputs"))
                && ar.indexOf("if (A4S) W86Sinew.bought(plan.r") > ar.indexOf("int took = Ledger.consume(who, plan.r.inIds[k], need[k], \"craft\");");
        check("4 hour cap " + cap + ": full hour -> capTimes " + after + ", fits refused " + refused + ", capSkips +" + skipsFull + "; next hour capTimes " + next + "; wired before any purchase",
                cap == 0 ? after == 0 && refused : capOk && after == 0 && refused && skipsFull == 2 && next == Math.min(5, cap) && wiredCap);

        // 5. margin guard (w101 honest guard, cases in TestW101Ubow): one flag alone -> off, said once; value(9436)/(9438) never read
        PrintStream old = System.out; ByteArrayOutputStream buf = new ByteArrayOutputStream(); System.setOut(new PrintStream(buf, true, "UTF-8"));
        W86Sinew.guardOk = null; W101Ubow.tierLive = null;
        boolean first = W86Sinew.live(false, id -> 10, id -> true, withRows);
        boolean second = W86Sinew.live(true, id -> 10_000, id -> true, withRows); // cached: still off
        String why1 = W86Sinew.offWhy;
        System.setOut(old);
        String said = buf.toString("UTF-8");
        W86Sinew.guardOk = null; W101Ubow.tierLive = null;
        boolean good = W86Sinew.live(true, id -> { if (id == 9436 || id == 9438) throw new IllegalStateException("mid-chain value read"); return id == 2132 ? 5 : id >= 9174 && id <= 9185 ? 1000 : id >= 9454 ? 200 : 10; }, id -> true, withRows);
        W86Sinew.guardOk = null; W101Ubow.tierLive = null;
        check("5 margin guard: one flag -> rows off, said once (" + count(said, "[A4S] rows off:") + "): " + why1 + "; good tier prices -> on without reading value(9436/9438); choose() skips via W86Sinew.skip",
                !first && !second && why1 != null && why1.startsWith("needs both") && count(said, "[A4S] rows off:") == 1 && good
                        && ar.contains("if (A4S && W86Sinew.skip(r, Artisans::value, Artisans::tradeable)) continue;") && !ws.contains("value(9438)="));

        // 6. coin sum: no mint, no burn. Nothing in W86Sinew pays or gives; Artisans keeps train-96's Wallet calls; the rows' inputs
        // are never shop staples, so the shop branch (Wallet.pay at buyInputs) is never reached for them.
        boolean coins = !ws.contains("Wallet") && !ws.contains("Ledger.") && !ws.contains("give(") && !ws.contains("pay(")
                && count(ar, "Wallet.give(") == 2 && count(ar, "Wallet.pay(") == 1 && count(ar, "Wallet.payTeleport(") == 2 && count(ar, "Wallet.payFee(") == 0
                && !W3Skills.staple("COOKING", 2132, false) && !W3Skills.staple("CRAFTING", 9436, false) && !W3Skills.staple("FLETCHING", 9438, false)
                && ar.contains("STAPLES = new java.util.HashSet<>(java.util.Arrays.asList(227, 229, 1925, 1931, 1935, 1733, 1734, 1755, 2347));");
        // a ledger model of N made batches through the bot-to-bot path (consume pays the lot owner, supply lists): fleet sum unchanged
        long[] purse = {1000, 1000, 1000, 1000}; long before = purse[0] + purse[1] + purse[2] + purse[3]; int pBeef = 3, pSinew = 8, pString = 20;
        for (int n = 0; n < 50; n++) { purse[1] -= pBeef; purse[0] += pBeef; purse[2] -= pSinew; purse[1] += pSinew; purse[3] -= pString; purse[2] += pString; }
        check("6 coin sum: 0 Wallet calls in W86Sinew, Artisans Wallet.give/pay counts = train-96 (2/1), rows' inputs are not staples; model fleet " + before + " -> " + (purse[0] + purse[1] + purse[2] + purse[3]),
                coins && before == purse[0] + purse[1] + purse[2] + purse[3]);

        // 7. W5b crafter2: the string row is in exactly one crafter branch; the sinew row (cooking) in none of the crafter splits
        boolean b7 = W5bSkills.branchSkips(0, c.trade, c.inIds) != W5bSkills.branchSkips(1, c.trade, c.inIds) && !W5bSkills.branchSkips(-1, c.trade, c.inIds)
                && !W5bSkills.branchSkips(0, s.trade, s.inIds) && !W5bSkills.branchSkips(1, s.trade, s.inIds);
        check("7 W5b crafter2: string row skipped by exactly one branch (gems keeps it: " + !W5bSkills.branchSkips(1, c.trade, c.inIds) + "); sinew row never branch-skipped", b7);

        // 8. counters and the hour line
        int sm = W86Sinew.sinewMade, st = W86Sinew.stringMade, xb = W86Sinew.xbowMade;
        Artisans.Recipe xbow = null; for (Artisans.Recipe r : base) for (int in : r.inIds) if (in == 9438 && "FLETCHING".equals(r.trade)) xbow = r;
        W86Sinew.made(s, 4); W86Sinew.made(c, 3); W86Sinew.made(xbow, 2); W86Sinew.made(base.get(0), 9);
        String line = W86Sinew.hourLine(7, 5);
        check("8 counters: sinew +" + (W86Sinew.sinewMade - sm) + " string +" + (W86Sinew.stringMade - st) + " xbow +" + (W86Sinew.xbowMade - xb) + "; " + line,
                W86Sinew.sinewMade - sm == 4 && W86Sinew.stringMade - st == 3 && W86Sinew.xbowMade - xb == 2 && xbow != null
                        && line.matches("\\[A4S\\] hour: sinewMade=\\d+ stringMade=\\d+ beefUsed=\\d+ capSkips=\\d+ xbowMade=\\d+ stock9436=-?\\d+ stock9438=-?\\d+ flags=\\S+")
                        && ar.contains("if (A4S) W86Sinew.made(plan.r, plan.r.amount * plan.times);") && ws.contains("if (ON) {") && ws.contains("new java.util.Timer(\"a4s-hour\", true)"));

        // 9. go/no-go blockers: the RECIPES readers outside choose() (refineRecipe, PlayerTrades.want, Companions.errand) see the
        // rows only with the flag on AND the guard passed (W86Sinew.rowsLive); errand never; want capped by the shelf, not 500.
        String pt = read(dir, "PlayerTrades.java"), co = read(dir, "Companions.java");
        int refineAt = ar.indexOf("static Recipe refineRecipe(Trade t, int inputId)"), refineHook = ar.indexOf("if (A4S && W86Sinew.hidden(true, r)) continue;"), refineEnd = ar.indexOf("static final java.util.Set<Integer> STAPLES");
        boolean wired9 = refineAt > 0 && refineHook > refineAt && refineHook < refineEnd
                && pt.contains("if (Artisans.A4S && W86Sinew.isRow(r)) { int w = W86Sinew.want(true, r, id, bot.getBank().getAmount(id)); if (w >= 0) return w; continue; }")
                && pt.indexOf("W86Sinew.want(true") < pt.indexOf("return Math.max(0, 500 - bot.getBank().getAmount(id));")
                && co.contains("if (Artisans.A4S && W86Sinew.errandSkips(r)) continue;")
                && count(pt, "W86Sinew.") == 2 && count(co, "W86Sinew.") == 1;
        Boolean keep = W86Sinew.guardOk;
        boolean blk = true; StringBuilder why9 = new StringBuilder();
        for (Boolean gstate : new Boolean[]{null, Boolean.FALSE}) { // guard not checked yet / guard failed: never the rows, flag on or off
            W86Sinew.guardOk = gstate;
            for (boolean fl : new boolean[]{true, false}) { // flag off: RECIPES has no rows (loadRecipes adds them only behind A4S)
                List<Artisans.Recipe> rl = fl ? withRows : base;
                Artisans.Recipe ref = refineModel(fl, rl, "CRAFTING", 9436), refBeef = refineModel(fl, rl, "COOKING", 2132);
                Artisans.Recipe err = errandModel(fl, rl, 9436);
                int w = wantModel(fl, rl, "CRAFTING", 9436, 0), wBeef = wantModel(fl, rl, "COOKING", 2132, 0);
                boolean ok = ref == null && !W86Sinew.isRow(refBeef) && refBeef != null && refBeef.product == 2142 && err == null && w == 0 && wBeef == 500
                        && !W86Sinew.rowsLive(fl) && W86Sinew.want(fl, c, 9436, 0) == -1;
                if (!ok) { blk = false; why9.append(" guard=").append(gstate).append(" on=").append(fl).append(" ref=").append(ref).append(" err=").append(err).append(" want=").append(w); }
            }
        }
        W86Sinew.guardOk = Boolean.TRUE; // guard passed
        Artisans.Recipe refL = refineModel(true, withRows, "CRAFTING", 9436), refBeefL = refineModel(true, withRows, "COOKING", 2132), errL = errandModel(true, withRows, 9436);
        int w0 = wantModel(true, withRows, "CRAFTING", 9436, 0), w12 = wantModel(true, withRows, "CRAFTING", 9436, 12), w99 = wantModel(true, withRows, "CRAFTING", 9436, 99), wBeefL = wantModel(true, withRows, "COOKING", 2132, 0);
        boolean live = refL == c && refBeefL != null && refBeefL.product == 2142 && errL == null && w0 == W86Sinew.SHELF && w12 == Math.max(0, W86Sinew.SHELF - 12) && w99 == 0 && wBeefL == 500
                && W86Sinew.rowsLive(true) && !W86Sinew.rowsLive(false) && wantModel(false, base, "CRAFTING", 9436, 0) == 0;
        W86Sinew.guardOk = keep;
        check("9 blockers: guard unchecked/failed -> refine, errand, want never yield the rows (beef refine = cooked meat, beef want 500 as train-96); guard passed -> refine sinew = string row, errand still none, want " + w0 + "/" + w12 + "/" + w99 + " (shelf " + W86Sinew.SHELF + " less bank, not 500); hooks wired" + why9,
                wired9 && blk && live);

        System.out.println("[TestW86SinewString] SUMMARY " + pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }
}
