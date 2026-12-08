package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * w98 decant (-Dartisans.decant, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW98Decant <addons-src>/content/custom
 * Run bare (flag off) and with -Dartisans.decant=true. Pure rules (W98Decant) are called; the Artisans wiring is read from the
 * source and, flag on, choose() is driven headless like TestW87D4Shop (RECIPES / MarketBrain.stock swapped in and restored).
 */
public final class TestW98Decant {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW98Decant] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    static Artisans.Recipe mix(int product, String name, int level, int unf, int sec) {
        Artisans.Recipe r = new Artisans.Recipe(); r.trade = "HERBLORE"; r.name = name; r.product = product; r.amount = 1; r.level = level;
        r.inIds = new int[]{unf, sec}; r.inAmts = new int[]{1, 1}; return r;
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String a = read(dir, "Artisans.java").replace("\r\n", "\n");
        boolean on = Boolean.getBoolean("artisans.decant");
        System.out.println("[TestW98Decant] flag: decant=" + on);

        // ---------------------------------------------------------------- flag and wiring (source)
        check("F1 Artisans.DECANT follows its property (default off)", Artisans.DECANT == on);
        int refs = 0, guarded = 0;
        for (String line : a.split("\n")) if (line.contains("W98Decant.")) { refs++; if (line.contains("DECANT && W98Decant.") || line.contains("if (DECANT) RECIPES.addAll(W98Decant.rows(RECIPES))")) guarded++; }
        check("F2 every W98Decant use in Artisans sits behind DECANT (class never loaded flag off): " + guarded + "/" + refs, refs == 6 && guarded == refs);
        check("F3 the flag is read in Artisans, not via W98Decant.ON", a.contains("static final boolean DECANT = Boolean.getBoolean(\"artisans.decant\");") && !a.contains("W98Decant.ON"));
        check("F4 XP line skips decant rows; vial credited through Ledger.supply with settle()'s count",
                a.contains("if (skillOf(trade) >= 0 && !(DECANT && W98Decant.isRow(plan.r))) try {")
                        && a.contains("if (DECANT && W98Decant.isRow(plan.r)) Ledger.supply(bot, W98Decant.VIAL, W98Decant.settle(bot.getUsername(), plan.r, plan.times));"));
        int ia = a.indexOf("if (forSale > 0) Ledger.supply(bot, plan.r.product, forSale);"), iv = a.indexOf("Ledger.supply(bot, W98Decant.VIAL"), ix = a.indexOf("!(DECANT && W98Decant.isRow(plan.r))");
        check("F5 vial credit after the product credit, before the XP line", ia > 0 && iv > ia && ix > iv);

        // ---------------------------------------------------------------- loadRecipes: count and order (headless, when it loads)
        try {
            List<Artisans.Recipe> saved = new ArrayList<>(Artisans.RECIPES);
            Artisans.RECIPES.clear();
            Artisans.loadRecipes();
            int n0 = 0, decant = 0, a1 = 0; boolean tailOnly = true, sawDecant = false;
            for (Artisans.Recipe r : Artisans.RECIPES) {
                boolean d = on && W98Decant.isRow(r);
                if (!d && Artisans.A4S && W86Sinew.isRow(r)) continue; // train-100: w101 sinew/u-bow code rows (all-flags-on arm) are not json rows; decant still builds only from the (3) json rows
                if (!d && Artisans.A1ROWS && W130Rows.isRow(r)) { a1++; continue; } // item track w130-w133 A1 code rows are not json rows either
                if (d) { decant++; sawDecant = true; } else { n0++; if (sawDecant) tailOnly = false; }
            }
            org.json.simple.JSONArray arr = (org.json.simple.JSONArray) new org.json.simple.parser.JSONParser().parse(new java.io.InputStreamReader(Artisans.class.getResourceAsStream("artisan-recipes.json"), StandardCharsets.UTF_8));
            int json = 0, three = 0;
            for (Object o : arr) {
                org.json.simple.JSONObject j = (org.json.simple.JSONObject) o;
                if (Artisans.Trade.of((String) j.get("trade")) == null) continue;
                org.json.simple.JSONArray ins = (org.json.simple.JSONArray) j.get("inputs");
                if (ins == null || ins.isEmpty()) continue;
                json++;
                if ("herblore".equalsIgnoreCase((String) j.get("trade")) && String.valueOf(j.get("productName")).endsWith("(3)")) three++;
            }
            check("L1 json rows kept, same count and first (n0 " + n0 + " = json " + json + ")", n0 == json && tailOnly);
            check("L2 decant rows: " + (on ? "one per (3)-dose herblore row (" + decant + " of " + three + ")" : "none flag off (total " + Artisans.RECIPES.size() + ")"),
                    on ? decant == three && three == 25 : Artisans.RECIPES.size() - a1 == json); // item track: A1 code rows (a1 flags on) are not json rows
            Artisans.RECIPES.clear(); Artisans.RECIPES.addAll(saved);
        } catch (Throwable t) {
            System.out.println("[TestW98Decant] SKIP L1-L2 loadRecipes did not run outside a world: " + t);
        }

        // ---------------------------------------------------------------- rows(): doses, names, skips (pure)
        List<Artisans.Recipe> base = new ArrayList<>();
        base.add(mix(121, "Attack potion(3)", 3, 91, 221));
        base.add(mix(115, "Strength potion(3)", 12, 95, 225));
        base.add(mix(3010, "Energy potion(3)", 26, 97, 1975));
        base.add(mix(99999, "Madeup potion(3)", 40, 97, 1975)); // no (4) id: no row
        Artisans.Recipe unf = mix(91, "Guam potion(unf)", 3, 249, 227); base.add(unf); // not a (3) row
        List<Artisans.Recipe> rows = W98Decant.rows(base, id -> id != 3008); // energy (4) untradeable: no row
        check("R1 rows for attack + strength only (missing (4) and untradeable (4) skipped): " + rows.size(), rows.size() == 2);
        boolean dose = true;
        for (Artisans.Recipe r : rows) dose &= r.inIds.length == 1 && r.inAmts[0] * W98Decant.DOSE_IN == r.amount * W98Decant.DOSE_OUT && r.inAmts[0] == 4 && r.amount == 3;
        check("R2 every row 12 doses in, 12 out (4 x (3) -> 3 x (4))", dose && !rows.isEmpty());
        Artisans.Recipe att = rows.isEmpty() ? null : rows.get(0);
        check("R3 121 Attack potion(3) -> 2428 Attack potion(4), level 3, trade HERBLORE",
                att != null && att.product == 2428 && att.inIds[0] == 121 && "Attack potion(4)".equals(att.name) && att.level == 3 && "HERBLORE".equals(att.trade));
        check("R4 rows are marked (isRow), json-style rows are not", W98Decant.isRow(att) && !W98Decant.isRow(base.get(0)) && !W98Decant.isRow(unf));
        check("R5 no reverse row: no decant input is a (4) id", rows.stream().allMatch(r -> W98Decant.four(r.inIds[0]) > 0 && W98Decant.four(r.product) < 0));
        boolean allPairs = true; for (int[] p : W98Decant.PAIRS) allPairs &= p[0] != p[1] && W98Decant.four(p[0]) == p[1];
        check("R6 table: 25 pairs, (3) != (4)", W98Decant.PAIRS.length == 25 && allPairs);

        // ---------------------------------------------------------------- caps (pure)
        check("C1 no plan at or under the keep line (keep 150, have 150..153)", W98Decant.times(150, 150, 0, 40) == 0 && W98Decant.times(153, 150, 0, 40) == 0);
        check("C2 times <= 10 with a deep surplus", W98Decant.times(10_000, 150, 0, 40) == 10);
        check("C3 times bounded by the (4) want (have 31 of 40 -> 3 batches) and by the surplus (8 over -> 2)", W98Decant.times(10_000, 150, 31, 40) == 3 && W98Decant.times(158, 150, 0, 40) == 2);
        check("C4 none when (4) is at its want; want = min(target, 40); keep = max(50, target(3))",
                W98Decant.times(10_000, 150, 40, 40) == 0 && W98Decant.want(200) == 40 && W98Decant.want(12) == 12 && W98Decant.keep(50, 150) == 150 && W98Decant.keep(50, 10) == 50);

        // ---------------------------------------------------------------- settle: counters and doses
        W98Decant.resetForTest();
        int v = W98Decant.settle("tester", att, 7);
        check("S1 settle: vial credit = batches (7), dosesIn 84 == dosesOut 84, no BAD", v == 7 && W98Decant.batches == 7 && W98Decant.vials == 7 && W98Decant.dosesIn == 84 && W98Decant.dosesOut == 84 && W98Decant.badDoses == 0);
        check("S2 settle of 0 batches credits nothing", W98Decant.settle("tester", att, 0) == 0 && W98Decant.batches == 7);
        W98Decant.resetForTest();

        // ---------------------------------------------------------------- choose() headless (flag on only: off, DECANT keeps rows out)
        if (on) {
            List<Artisans.Recipe> savedR = new ArrayList<>(Artisans.RECIPES);
            Map<Integer, Integer> savedS = MarketBrain.stock;
            String err = "";
            try {
                long now = System.currentTimeMillis();
                for (int id : new int[]{121, 2428, 91, 221, 115, 113, 95, 225}) { MarketBrain.TRADE_CACHE.put(id, true); MarketBrain.VALUE_CACHE.put(id, new long[]{id == 2428 || id == 113 ? 60 : 40, now}); }
                List<Artisans.Recipe> normal = new ArrayList<>(); normal.add(base.get(0)); normal.add(base.get(1));
                Artisans.RECIPES.clear(); Artisans.RECIPES.addAll(normal); Artisans.RECIPES.addAll(rows);
                int keep121 = W98Decant.keep(Artisans.KEEP_INPUT, Artisans.target(121));
                int keep115 = W98Decant.keep(Artisans.KEEP_INPUT, Artisans.target(115));
                // (a) no (3) surplus: normal herblore plans identical with and without the decant rows
                Map<Integer, Integer> st = new HashMap<>(); st.put(995, 1); st.put(121, keep121); st.put(115, 0); st.put(2428, 0); st.put(113, 0);
                st.put(91, 500); st.put(221, 500); st.put(95, 500); st.put(225, 500); MarketBrain.stock = st;
                Artisans.RNG.setSeed(98); Artisans.Plan pWith = Artisans.choose(Artisans.Trade.HERBLORE, 99);
                Artisans.RECIPES.clear(); Artisans.RECIPES.addAll(normal);
                Artisans.RNG.setSeed(98); Artisans.Plan pWithout = Artisans.choose(Artisans.Trade.HERBLORE, 99);
                check("K1 no (3) surplus: same plan with and without decant rows (" + (pWith == null ? "null" : pWith.r.name + " x" + pWith.times) + ")",
                        pWith != null && pWithout != null && pWith.r == pWithout.r && pWith.times == pWithout.times && pWith.score == pWithout.score && !W98Decant.isRow(pWith.r));
                // (b) (3) at the keep line exactly, mixes impossible: no decant
                Artisans.RECIPES.clear(); Artisans.RECIPES.addAll(rows);
                st = new HashMap<>(); st.put(995, 1); st.put(121, keep121 + 3); st.put(115, keep115); st.put(2428, 0); st.put(113, 0); MarketBrain.stock = st;
                Artisans.Plan pKeep = Artisans.choose(Artisans.Trade.HERBLORE, 99);
                check("K2 (3) stock <= keep line (+3, under one batch): no decant planned", pKeep == null);
                // (c) deep surplus: a decant, times <= 10, product the (4)
                st.put(121, keep121 + 400); MarketBrain.stock = st;
                Artisans.Plan pDec = Artisans.choose(Artisans.Trade.HERBLORE, 99);
                check("K3 deep (3) surplus: decant planned, 2428 x " + (pDec == null ? 0 : pDec.times) + " (<= 10, (4) want <= 40)",
                        pDec != null && W98Decant.isRow(pDec.r) && pDec.r.product == 2428 && pDec.times >= 1 && pDec.times <= 10 && pDec.times * 3 <= W98Decant.want(Artisans.target(2428)) + 2);
                // (d) a player owes nothing is lifted: OWED_PRODUCTS on the (4) does not plan a decant under the keep line
                Artisans.OWED_PRODUCTS.put(2428, 30); st.put(121, keep121); MarketBrain.stock = st;
                Artisans.Plan pOwed = Artisans.choose(Artisans.Trade.HERBLORE, 99);
                Artisans.OWED_PRODUCTS.remove(2428);
                check("K4 owed (4) does not plan a decant (no owed lift, keep line holds)", pOwed == null);
            } catch (Throwable t) { err = String.valueOf(t); check("K choose() headless threw: " + err, false); }
            finally { Artisans.RECIPES.clear(); Artisans.RECIPES.addAll(savedR); MarketBrain.stock = savedS; }
        }

        // ---------------------------------------------------------------- review before-live fix: only choose() sees decant rows
        String pt = read(dir, "PlayerTrades.java").replace("\r\n", "\n"), bo = read(dir, "Bounty.java").replace("\r\n", "\n");
        int ptG = count(pt, "|| r.inIds == null || Artisans.DECANT && W98Decant.isRow(r)) continue;");
        check("V1 PlayerTrades wantList + want skip decant rows (" + ptG + "/2 guards, all behind Artisans.DECANT)", ptG == 2 && count(pt, "W98Decant.") == 2);
        check("V2 Bounty.indexInputs skips decant rows (behind Artisans.DECANT)", bo.contains("{ if (Artisans.DECANT && W98Decant.isRow(r)) continue; for (int id : r.inIds) INPUT_USERS.putIfAbsent(id, r.trade); }") && count(bo, "W98Decant.") == 1);
        check("V3 refineRecipe and active() INPUTS skip decant rows", a.contains("|| r.inIds == null || DECANT && W98Decant.isRow(r)) continue; // w98: no player refine order") && a.contains("if (r.inIds != null && !(DECANT && W98Decant.isRow(r))) for (int in : r.inIds) INPUTS.add(in);"));
        if (on) {
            List<Artisans.Recipe> savedR = new ArrayList<>(Artisans.RECIPES);
            Map<Integer, String> savedU = new HashMap<>(Bounty.INPUT_USERS);
            java.util.Set<Integer> savedI = new java.util.HashSet<>(Artisans.INPUTS);
            try {
                Artisans.RECIPES.clear(); Artisans.RECIPES.addAll(base); Artisans.RECIPES.addAll(rows);
                boolean refOk = true;
                for (Artisans.Recipe d : rows) for (int in : d.inIds) refOk &= !W98Decant.isRow(Artisans.refineRecipe(Artisans.Trade.HERBLORE, in));
                for (Artisans.Recipe b : base) if (b.inIds != null) for (int in : b.inIds) refOk &= !W98Decant.isRow(Artisans.refineRecipe(Artisans.Trade.HERBLORE, in));
                check("V4 flag on: refineRecipe never returns a decant row (121 -> " + Artisans.refineRecipe(Artisans.Trade.HERBLORE, 121) + ")", refOk && Artisans.refineRecipe(Artisans.Trade.HERBLORE, 121) == null);
                Bounty.INPUT_USERS.clear(); Bounty.indexInputs();
                check("V5 flag on: Bounty INPUT_USERS holds no decant-only input (121, 115 absent; 91 kept)", !Bounty.INPUT_USERS.containsKey(121) && !Bounty.INPUT_USERS.containsKey(115) && "HERBLORE".equals(Bounty.INPUT_USERS.get(91)));
                Artisans.INPUTS.clear(); Artisans.active(0);
                check("V6 flag on: Artisans INPUTS holds no decant-only input (121, 115 absent; 91 kept)", !Artisans.INPUTS.contains(121) && !Artisans.INPUTS.contains(115) && Artisans.INPUTS.contains(91));
            } catch (Throwable t) { check("V flag-on readers threw: " + t, false); }
            finally { Artisans.RECIPES.clear(); Artisans.RECIPES.addAll(savedR); Bounty.INPUT_USERS.clear(); Bounty.INPUT_USERS.putAll(savedU); Artisans.INPUTS.clear(); Artisans.INPUTS.addAll(savedI); }
        }

        // ---------------------------------------------------------------- server.jar Consumables dose arrays, when they load
        try {
            Class<?> cons = Class.forName("content.data.consumables.Consumables");
            Object[] vals = cons.getEnumConstants();
            int ok = 0; StringBuilder miss = new StringBuilder();
            for (int[] p : W98Decant.PAIRS) {
                boolean found = false;
                for (Object c : vals) {
                    Object cc = cons.getMethod("getConsumable").invoke(c);
                    int[] ids = (int[]) cc.getClass().getMethod("getIds").invoke(cc);
                    for (int i = 0; i + 1 < ids.length && !found; i++) if (ids[i] == p[1] && ids[i + 1] == p[0]) found = true;
                    if (found) break;
                }
                if (found) ok++; else miss.append(' ').append(p[0]).append("->").append(p[1]);
            }
            check("E1 every pair is adjacent (4),(3) in an engine Consumables dose array: " + ok + "/" + W98Decant.PAIRS.length + (miss.length() > 0 ? " missing" + miss : ""), ok == W98Decant.PAIRS.length);
        } catch (Throwable t) {
            System.out.println("[TestW98Decant] SKIP E1 engine Consumables did not load outside a world: " + t);
        }

        System.out.println("[TestW98Decant] DONE " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
