package content.custom;

import java.io.InputStreamReader;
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
 * item track w134 A1 P3 open-set rows (-Dartisans.a1.p3, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW134P3 <addons-src>/content/custom
 * Run bare (flag off: 0 rows) and with -Dartisans.a1.p3=true (5 rows). Item names are checked against the server's item
 * definitions (rs-harness qt/game/data/configs/item_configs.json; SKIP if that file is not there).
 */
public final class TestW134P3 {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW134P3] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static final String ITEMS = "<PROJECT-DIR>";
    static final int ROWS = 5;

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean on = Boolean.getBoolean("artisans.a1.p3");
        System.out.println("[TestW134P3] flag: a1.p3=" + on);
        check("F1 W130Rows.P3 follows its property (default off)", W130Rows.P3 == on);
        String a = new String(Files.readAllBytes(Paths.get(dir, "Artisans.java")), StandardCharsets.UTF_8);
        check("F2 Artisans calls W130Rows.add only behind A1ROWS, after the decant line",
                a.contains("if (A1ROWS) W130Rows.add(RECIPES);") && a.indexOf("if (A1ROWS) W130Rows.add(RECIPES);") > a.indexOf("if (DECANT) RECIPES.addAll(W98Decant.rows(RECIPES));"));

        List<Artisans.Recipe> rows = W134P3.rows();
        if (!on) {
            check("O1 flag off: W134P3.rows() is empty", rows.isEmpty());
            if (!W130Rows.any()) {
                List<Artisans.Recipe> l = new ArrayList<>();
                W130Rows.add(l);
                check("O2 flag off (all A1 flags off): W130Rows.add adds 0 rows", l.isEmpty() && W130Rows.added == 0);
            }
            System.out.println("[TestW134P3] TOTAL pass " + pass + " fail " + fail);
            if (fail > 0) System.exit(1);
            return;
        }

        check("R1 " + rows.size() + " rows (" + ROWS + ")", rows.size() == ROWS);
        Set<Integer> prods = new HashSet<>();
        boolean dup = false, ins = true, lv = true, trade = true, amt = true;
        for (Artisans.Recipe r : rows) {
            if (!prods.add(r.product)) dup = true;
            if (r.inIds == null || r.inIds.length == 0) ins = false;
            else for (int k = 0; k < r.inIds.length; k++) if (r.inIds[k] <= 0 || r.inAmts[k] < 1 || r.inIds[k] == r.product) ins = false;
            if (r.level < 1 || r.level > 99) lv = false;
            if (!"COOKING".equals(r.trade) || Artisans.Trade.of(r.trade) == null) trade = false;
            if (r.amount != (r.product == W134P3.PINEAPPLE_RING ? 4 : 1)) amt = false;
        }
        check("R2 no duplicate products", !dup);
        check("R3 every row has inputs, every input id > 0, amount >= 1, not its own product", ins);
        check("R4 levels 1-99", lv);
        check("R5 trade COOKING (an Artisans.Trade)", trade);
        check("R6 amounts: 4 pineapple rings, 1 of the rest", amt);

        // R7 none of the products already has a json row (W130Rows would skip it)
        org.json.simple.JSONArray arr = (org.json.simple.JSONArray) new org.json.simple.parser.JSONParser().parse(
                new InputStreamReader(Artisans.class.getResourceAsStream("artisan-recipes.json"), StandardCharsets.UTF_8));
        Set<Integer> json = new HashSet<>();
        for (Object o : arr) json.add(((Number) ((org.json.simple.JSONObject) o).get("product")).intValue());
        Set<Integer> clash = new HashSet<>(prods); clash.retainAll(json);
        check("R7 no product already a json row (clash " + clash + ")", clash.isEmpty());

        // R8 W130Rows.add appends all of them to a list holding the json rows' products, and skips a duplicate
        List<Artisans.Recipe> base = new ArrayList<>();
        Artisans.Recipe d = W130Rows.row("COOKING", W134P3.LEMON_CHUNKS, "Lemon chunks", 1, 1, W134P3.LEMON, 1);
        base.add(d);
        int a0 = W130Rows.added, s0 = W130Rows.skipped;
        W130Rows.add(base);
        int p3Added = 0; for (Artisans.Recipe r : base) if (prods.contains(r.product) && r != d) p3Added++;
        check("R8 W130Rows.add: a product already listed is skipped (" + (W130Rows.skipped - s0) + " skipped, " + p3Added + " p3 rows added)",
                p3Added == ROWS - 1 && W130Rows.skipped - s0 >= 1 && W130Rows.added - a0 >= ROWS - 1);

        // R9 names and ids match the server's item definitions (lowest unnoted id for the name)
        if (Files.exists(Paths.get(ITEMS))) {
            org.json.simple.JSONArray it = (org.json.simple.JSONArray) new org.json.simple.parser.JSONParser().parse(
                    new String(Files.readAllBytes(Paths.get(ITEMS)), StandardCharsets.UTF_8));
            Map<Integer, String> name = new HashMap<>(); Map<String, Integer> low = new HashMap<>(); Map<Integer, String> tr = new HashMap<>();
            for (Object o : it) {
                org.json.simple.JSONObject j = (org.json.simple.JSONObject) o;
                int id = Integer.parseInt(String.valueOf(j.get("id"))); String n = String.valueOf(j.get("name"));
                name.put(id, n); tr.put(id, String.valueOf(j.get("tradeable")));
                low.merge(n, id, Math::min);
            }
            List<String> bad = new ArrayList<>();
            for (Artisans.Recipe r : rows) {
                if (!r.name.equals(name.get(r.product)) || !Integer.valueOf(r.product).equals(low.get(r.name)) || !"true".equals(tr.get(r.product))) bad.add(r.product + " " + r.name);
                for (int in : r.inIds) if (!name.containsKey(in) || !"true".equals(tr.get(in)) || !Integer.valueOf(in).equals(low.get(name.get(in)))) bad.add("input " + in);
            }
            check("R9 products match item_configs names (lowest id, tradeable); inputs tradeable lowest ids: bad " + bad, bad.isEmpty());
        } else System.out.println("[TestW134P3] SKIP R9 no " + ITEMS);

        System.out.println("[TestW134P3] TOTAL pass " + pass + " fail " + fail);
        if (fail > 0) System.exit(1);
    }
}
