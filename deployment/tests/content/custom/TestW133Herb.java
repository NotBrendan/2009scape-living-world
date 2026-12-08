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
 * w133 item track herb batch (-Dartisans.a1.herb, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW133Herb <addons-src>/content/custom
 * Run bare (flag off) and with -Dartisans.a1.herb=true. W130Rows.add is driven on a copy of the json recipe list.
 */
public final class TestW133Herb {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW133Herb] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }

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
        boolean on = Boolean.getBoolean("artisans.a1.herb");
        boolean dipsOn = Boolean.getBoolean("artisans.a1.herb.dips");
        int want = dipsOn ? 13 : 3;
        System.out.println("[TestW133Herb] flag: a1.herb=" + on + " a1.herb.dips=" + dipsOn);
        check("F2 W133Herb.DIPS follows its property (default off)", W133Herb.DIPS == dipsOn);
        check("F1 W130Rows.HERB follows its property (default off)", W130Rows.HERB == on);

        List<Artisans.Recipe> rows = W133Herb.rows();
        check("R1 " + want + " rows (" + rows.size() + ")", rows.size() == want);
        Set<Integer> products = new HashSet<>();
        boolean dup = false, idsOk = true, lvlOk = true, tradeOk = true;
        for (Artisans.Recipe r : rows) {
            if (!products.add(r.product)) dup = true;
            if (r.inIds == null || r.inIds.length == 0) idsOk = false;
            else for (int k = 0; k < r.inIds.length; k++) if (r.inIds[k] <= 0 || r.inAmts[k] < 1) idsOk = false;
            if (r.level < 1 || r.level > 99) lvlOk = false;
            if (Artisans.Trade.of(r.trade) == null || !r.trade.equals("HERBLORE")) tradeOk = false;
        }
        check("R2 no duplicate products", !dup);
        check("R3 every input id > 0, amount >= 1", idsOk);
        check("R4 levels 1-99", lvlOk);
        check("R5 trade HERBLORE (an Artisans.Trade)", tradeOk);
        boolean dust = false, dipShape = true; int dips = 0;
        for (Artisans.Recipe r : rows) {
            if (r.product == 241) dust = r.inIds.length == 1 && r.inIds[0] == 243 && r.amount == 1;
            boolean dip = false; for (int id : r.inIds) if (id == 187) dip = true;
            if (dip) { dips++; if (r.inIds.length != 2 || r.inIds[0] <= 0 || r.inAmts[0] != 5 || r.inAmts[1] != 1 || r.amount != 5) dipShape = false; }
        }
        check("R6 Dragon scale dust = 1 Blue dragon scale (server GrindingItem 243 -> 241)", dust);
        check("R7 " + (dipsOn ? "ten" : "no") + " poison dips, each 5 ammo + 1 weapon poison -> 5 (server PoisonedWeaponListeners min(5, stack)): " + dips, dips == (dipsOn ? 10 : 0) && dipShape);
        boolean decantFree = true; for (int[] p : W98Decant.PAIRS) if (products.contains(p[1]) || products.contains(p[0])) decantFree = false;
        check("R8 no product that W98Decant makes (PAIRS)", decantFree);

        Map<Integer, String> names = itemNames();
        if (names == null) System.out.println("[TestW133Herb] SKIP N1 item_configs.json not found");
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
        check("J2 Weapon poison (187) is a json product, so the dips' poison input has a maker", jsonProducts.contains(187));
        boolean ammoMade = true; for (Artisans.Recipe r : rows) if (r.inIds.length == 2 && r.inIds[1] == 187 && !jsonProducts.contains(r.inIds[0])) ammoMade = false;
        check("J3 every dipped ammo input is a json product", ammoMade);

        // W130Rows.add on a copy of the json list: flag off adds 0 of ours, flag on adds exactly ours (3, or 13 with dips).
        List<Artisans.Recipe> list = new ArrayList<>(json);
        int before = list.size();
        W130Rows.add(list);
        int ours = 0; for (int i = before; i < list.size(); i++) if (products.contains(list.get(i).product)) ours++;
        boolean onlyHerbOn = W130Rows.HERB && !W130Rows.COOK && !W130Rows.CRAFT && !W130Rows.ORBS;
        check("A1 W130Rows.add with flag " + (on ? "on adds our " + want : "off adds 0 of ours") + " (" + ours + ")", on ? ours == want : ours == 0);
        if (onlyHerbOn || !W130Rows.any()) check("A2 only herb/none on: list grows by exactly ours (" + (list.size() - before) + ")", list.size() - before == ours);
        // note: TestW98Decant L1/L2 count all non-decant loadRecipes rows against the json; with -Dartisans.a1.herb=true they
        // see json + 3/13 (reported in the test notes, not changed here: only this test is ours).

        System.out.println("[TestW133Herb] DONE " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
