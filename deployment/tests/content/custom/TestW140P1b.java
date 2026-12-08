package content.custom;

import java.io.InputStreamReader;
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
 * item track w140 A1 batch 2 P1 rows (-Dartisans.a1.p1b, default off; the test notes). Plain java (no world), run from
 * the repo root:  java -cp "<build>;server.jar" content.custom.TestW140P1b <addons-src>/content/custom
 * Run bare (flag off: 0 rows) and with -Dartisans.a1.p1b=true (9 rows). Item names are checked against the server's item
 * definitions (rs-harness qt/game/data/configs/item_configs.json; SKIP if absent). Every row's product value / input value
 * must be in [1.0, 3.0] by deployment/price-api/bot-base-prices.json (FAIL if that file is absent); live, Artisans.choose
 * re-checks it per row with W130Rows.marginOk (ROWS2).
 */
public final class TestW140P1b {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW140P1b] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static final String ITEMS = "<PROJECT-DIR>";
    static final int ROWS = 9;

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean on = Boolean.getBoolean("artisans.a1.p1b");
        System.out.println("[TestW140P1b] flag: a1.p1b=" + on);
        check("F1 W130Rows.P1B follows its property (default off)", W130Rows.P1B == on);
        String w = new String(Files.readAllBytes(Paths.get(dir, "W130Rows.java")), StandardCharsets.UTF_8);
        check("F2 W130Rows.add puts W140P1b rows in ROWS2 (margin-guarded at choose time) behind P1B",
                w.contains("if (P1B) b2.addAll(W140P1b.rows());") && w.contains("ROWS2.addAll(b2);"));

        List<Artisans.Recipe> rows = W140P1b.rows();
        if (!on) {
            check("O1 flag off: W140P1b.rows() is empty", rows.isEmpty());
            if (!W130Rows.any()) {
                List<Artisans.Recipe> l = new ArrayList<>();
                W130Rows.add(l);
                check("O2 flag off (all A1 flags off): W130Rows.add adds 0 rows", l.isEmpty() && W130Rows.added == 0);
            }
            System.out.println("[TestW140P1b] TOTAL pass " + pass + " fail " + fail);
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
            if (!("COOKING".equals(r.trade) || "CRAFTING".equals(r.trade)) || Artisans.Trade.of(r.trade) == null) trade = false;
            if (r.amount != 1) amt = false;
        }
        check("R2 no duplicate products", !dup);
        check("R3 every row has inputs, every input id > 0, amount >= 1, not its own product", ins);
        check("R4 levels 1-99", lv);
        check("R5 trade COOKING or CRAFTING (an Artisans.Trade)", trade);
        check("R6 amounts: 1 of each", amt);

        // R7 none of the products already has a json row (W130Rows would skip it)
        org.json.simple.JSONArray arr = (org.json.simple.JSONArray) new org.json.simple.parser.JSONParser().parse(
                new InputStreamReader(Artisans.class.getResourceAsStream("artisan-recipes.json"), StandardCharsets.UTF_8));
        Set<Integer> json = new HashSet<>();
        for (Object o : arr) json.add(((Number) ((org.json.simple.JSONObject) o).get("product")).intValue());
        Set<Integer> clash = new HashSet<>(prods); clash.retainAll(json);
        check("R7 no product already a json row (clash " + clash + ")", clash.isEmpty());

        // R8 none of the products is made by another A1 / W86 / W98 batch (rows read with their flags forced on is not possible
        // here: the flags are static finals), so the batch-1 sources are grepped for each product id literal or constant value
        List<String> other = new ArrayList<>();
        for (String f : new String[] {"W130Cook", "W131Craft", "W132Orbs", "W133Herb", "W134P3", "W139P3b", "W86Sinew", "W98Decant", "W101Ubow"}) {
            Path p = Paths.get(dir, f + ".java");
            if (!Files.exists(p)) continue;
            String s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
            for (Artisans.Recipe r : rows) if (s.contains("\"" + r.name + "\"")) other.add(f + ":" + r.name);
        }
        check("R8 no product named as a row in another batch file (" + other + ")", other.isEmpty());

        // R9 W130Rows.add appends them to a list holding one of the products, and skips that duplicate
        List<Artisans.Recipe> base = new ArrayList<>();
        Artisans.Recipe d = W130Rows.row("CRAFTING", W140P1b.BOWL, "Bowl", 1, 8, W140P1b.UNFIRED_BOWL, 1);
        base.add(d);
        int a0 = W130Rows.added, s0 = W130Rows.skipped;
        W130Rows.add(base);
        int got = 0, inRows2 = 0; for (Artisans.Recipe r : base) if (prods.contains(r.product) && r != d) { got++; if (W130Rows.ROWS2.contains(r)) inRows2++; }
        check("R9b every added p1b row is a batch-2 (ROWS2) row, so Artisans.choose margin-checks it (" + inRows2 + ")", inRows2 == got);
        check("R9 W130Rows.add: a product already listed is skipped (" + (W130Rows.skipped - s0) + " skipped, " + got + " p1b rows added)",
                got == ROWS - 1 && W130Rows.skipped - s0 >= 1 && W130Rows.added - a0 >= ROWS - 1);

        // R10 money: product value / input value in [1.0, 3.0] by bot-base-prices.json, and margin() keeps every row at those prices
        Path pp = Paths.get("deployment/price-api/bot-base-prices.json");
        if (!Files.exists(pp)) pp = Paths.get(dir, "..", "..", "..", "price-api", "bot-base-prices.json");
        if (Files.exists(pp)) {
            org.json.simple.JSONObject pj = (org.json.simple.JSONObject) new org.json.simple.parser.JSONParser().parse(
                    new String(Files.readAllBytes(pp), StandardCharsets.UTF_8));
            Map<Integer, Integer> price = new HashMap<>();
            for (Object k : pj.keySet()) price.put(Integer.parseInt(String.valueOf(k)), ((Number) pj.get(k)).intValue());
            List<String> bad = new ArrayList<>();
            for (Artisans.Recipe r : rows) {
                long out = (long) price.getOrDefault(r.product, 0) * r.amount, in = 0;
                for (int k = 0; k < r.inIds.length; k++) in += (long) price.getOrDefault(r.inIds[k], 0) * r.inAmts[k];
                double q = in > 0 ? (double) out / in : -1;
                System.out.println("[TestW140P1b] value " + r.name + " out " + out + " in " + in + " ratio " + String.format("%.2f", q));
                if (q < 1.0 || q > 3.0) bad.add(r.name + "=" + String.format("%.2f", q));
            }
            check("R10 every row's out/in value in [1.0, 3.0] by bot-base-prices.json (bad " + bad + ")", bad.isEmpty());
            List<Artisans.Recipe> kept = W130Rows.margin(rows, id -> price.getOrDefault(id, 0));
            check("R11 W130Rows.margin keeps all " + ROWS + " rows at base prices (kept " + kept.size() + ")", kept.size() == ROWS);
        } else check("R10 bot-base-prices.json present (" + pp + ")", false);

        // R12 names and ids match the server's item definitions (lowest unnoted id for the name)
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
            check("R12 products match item_configs names (lowest id, tradeable); inputs tradeable lowest ids: bad " + bad, bad.isEmpty());
        } else System.out.println("[TestW140P1b] SKIP R12 no " + ITEMS);

        System.out.println("[TestW140P1b] TOTAL pass " + pass + " fail " + fail);
        if (fail > 0) System.exit(1);
    }
}
