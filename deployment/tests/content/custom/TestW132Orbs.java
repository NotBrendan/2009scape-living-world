package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * w132 item track orbs batch (-Dartisans.a1.orbs, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW132Orbs <addons-src>/content/custom
 * Run bare (flag off) and with -Dartisans.a1.orbs=true. W130Rows.add is driven on a copy of the json recipe list.
 */
public final class TestW132Orbs {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW132Orbs] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }

    static List<Artisans.Recipe> jsonRows() throws Exception {
        List<Artisans.Recipe> out = new ArrayList<>();
        org.json.simple.JSONArray arr = (org.json.simple.JSONArray) new org.json.simple.parser.JSONParser().parse(new java.io.InputStreamReader(Artisans.class.getResourceAsStream("artisan-recipes.json"), StandardCharsets.UTF_8));
        for (Object o : arr) {
            org.json.simple.JSONObject j = (org.json.simple.JSONObject) o;
            Artisans.Recipe r = new Artisans.Recipe();
            r.trade = String.valueOf(j.get("trade")).toUpperCase(); r.product = ((Number) j.get("product")).intValue(); r.name = String.valueOf(j.get("productName"));
            org.json.simple.JSONArray ins = (org.json.simple.JSONArray) j.get("inputs");
            if (ins == null || ins.isEmpty()) continue;
            r.inIds = new int[ins.size()]; r.inAmts = new int[ins.size()];
            for (int k = 0; k < ins.size(); k++) { r.inIds[k] = ((Number) ((org.json.simple.JSONObject) ins.get(k)).get("id")).intValue(); r.inAmts[k] = 1; }
            out.add(r);
        }
        return out;
    }

    /** item_configs.json id -> name, read with a regex (no full JSON parse of a 7 MB file); null if not found. */
    static Map<Integer, String> itemNames() {
        String[] tries = {"<PROJECT-DIR>", "<PROJECT-DIR>"};
        for (String t : tries) {
            Path p = Paths.get(t);
            if (!Files.exists(p)) continue;
            try {
                String s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                Map<Integer, String> m = new HashMap<>();
                java.util.regex.Matcher mt = java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"(\\d+)\"\\s*,\\s*\"name\"\\s*:\\s*\"([^\"]*)\"").matcher(s);
                while (mt.find()) m.putIfAbsent(Integer.parseInt(mt.group(1)), mt.group(2));
                return m;
            } catch (Exception e) { return null; }
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        boolean on = Boolean.getBoolean("artisans.a1.orbs");
        System.out.println("[TestW132Orbs] flag: a1.orbs=" + on);
        check("F1 W130Rows.ORBS follows its property (default off)", W130Rows.ORBS == on);

        List<Artisans.Recipe> rows = W132Orbs.rows();
        check("R1 six combination rune rows", rows.size() == 6);
        Set<Integer> products = new HashSet<>();
        boolean dup = false, idsOk = true, lvlOk = true, tradeOk = true, shapeOk = true;
        for (Artisans.Recipe r : rows) {
            if (!products.add(r.product)) dup = true;
            for (int k = 0; k < r.inIds.length; k++) if (r.inIds[k] <= 0 || r.inAmts[k] < 1) idsOk = false;
            if (r.level < 1 || r.level > 99) lvlOk = false;
            if (Artisans.Trade.of(r.trade) == null || !r.trade.equals("RUNECRAFTING")) tradeOk = false;
            if (r.inIds.length != 2 || r.inIds[0] != 7936 || r.amount != 1 || r.inIds[1] < 554 || r.inIds[1] > 557) shapeOk = false;
        }
        check("R2 no duplicate products", !dup);
        check("R3 every input id > 0, amount >= 1", idsOk);
        check("R4 levels 1-99", lvlOk);
        check("R5 trade RUNECRAFTING (an Artisans.Trade)", tradeOk);
        check("R6 shape: pure essence + one elemental rune -> 1 rune", shapeOk);
        int[][] lv = {{4695, 6}, {4696, 10}, {4698, 13}, {4697, 15}, {4694, 19}, {4699, 23}};
        boolean lvMatch = true;
        for (int[] p : lv) { boolean f = false; for (Artisans.Recipe r : rows) if (r.product == p[0] && r.level == p[1]) f = true; if (!f) lvMatch = false; }
        check("R7 levels match the server's CombinationRune (6/10/13/15/19/23)", lvMatch);

        Map<Integer, String> names = itemNames();
        if (names == null) System.out.println("[TestW132Orbs] SKIP N1 item_configs.json not found");
        else {
            StringBuilder bad = new StringBuilder();
            for (Artisans.Recipe r : rows) if (!r.name.equals(names.get(r.product))) bad.append(' ').append(r.product).append('=').append(names.get(r.product));
            check("N1 products match item_configs names" + bad, bad.length() == 0);
        }

        List<Artisans.Recipe> json = jsonRows();
        Set<Integer> jsonProducts = new HashSet<>();
        for (Artisans.Recipe r : json) jsonProducts.add(r.product);
        boolean overlap = false; for (Artisans.Recipe r : rows) if (jsonProducts.contains(r.product)) overlap = true;
        check("J1 no product already in artisan-recipes.json", !overlap);
        boolean inputsMade = true; for (Artisans.Recipe r : rows) for (int id : r.inIds) if (!jsonProducts.contains(id) && id != 7936) inputsMade = false;
        check("J2 every rune input is a json RUNECRAFTING product", inputsMade);

        // W130Rows.add on a copy of the json list: flag off adds 0 of ours, flag on adds exactly our six.
        List<Artisans.Recipe> list = new ArrayList<>(json);
        int before = list.size();
        W130Rows.add(list);
        int ours = 0; for (int i = before; i < list.size(); i++) if (products.contains(list.get(i).product)) ours++;
        boolean onlyOrbsOn = W130Rows.ORBS && !W130Rows.COOK && !W130Rows.CRAFT && !W130Rows.HERB;
        check("A1 W130Rows.add with flag " + (on ? "on adds our 6" : "off adds 0 of ours") + " (" + ours + ")", on ? ours == 6 : ours == 0);
        if (onlyOrbsOn || !W130Rows.any()) check("A2 only orbs/none on: list grows by exactly ours (" + (list.size() - before) + ")", list.size() - before == ours);
        // note: TestW98Decant L1/L2 count all non-decant loadRecipes rows against the json; with -Dartisans.a1.orbs=true they
        // see json + 6 (reported in the test notes, not changed here: only this test is ours).

        System.out.println("[TestW132Orbs] DONE " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
