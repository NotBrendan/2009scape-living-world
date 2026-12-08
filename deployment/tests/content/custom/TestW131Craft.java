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
 * item track w131 (-Dartisans.a1.craft, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW131Craft <addons-src>/content/custom
 * Run bare (flag off: W130Rows adds none of the batch) and with -Dartisans.a1.craft=true (the batch rows are added, unique,
 * inputs > 0, levels 1-99, trades real, names match item_configs, every input is a json product, a batch product or a market staple).
 */
public final class TestW131Craft {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW131Craft] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }

    /** Inputs that are on the market without a recipe (logs, oyster pearl), checked against the 11-30 audit by hand. */
    static final Set<Integer> MARKET = new HashSet<>(java.util.Arrays.asList(1511, 1521, 1519, 1517, 1515, 411));
    static final int EXPECT = W131Craft.TIPS ? 26 : 11; // review sink re-check MF3: 15 tip/gem-bolt rows behind artisans.a1.craft.tips

    public static void main(String[] args) throws Exception {
        boolean on = Boolean.getBoolean("artisans.a1.craft");
        System.out.println("[TestW131Craft] flag: a1.craft=" + on);
        check("F1 W130Rows.CRAFT follows its property (default off)", W130Rows.CRAFT == on);
        String a = args.length > 0 ? new String(Files.readAllBytes(Paths.get(args[0], "Artisans.java")), StandardCharsets.UTF_8) : "";
        check("F2 Artisans.A1ROWS reads artisans.a1.craft", a.isEmpty() || a.contains("Boolean.getBoolean(\"artisans.a1.craft\")"));

        List<Artisans.Recipe> rows = W131Craft.rows();
        check("R1 batch has " + rows.size() + " rows (expect " + EXPECT + ")", rows.size() == EXPECT);

        // json products (the rows W130Rows sees before the batch)
        Set<Integer> json = new HashSet<>();
        try {
            org.json.simple.JSONArray arr = (org.json.simple.JSONArray) new org.json.simple.parser.JSONParser().parse(
                    new InputStreamReader(Artisans.class.getResourceAsStream("artisan-recipes.json"), StandardCharsets.UTF_8));
            for (Object o : arr) json.add(((Number) ((org.json.simple.JSONObject) o).get("product")).intValue());
        } catch (Throwable t) { System.out.println("[TestW131Craft] SKIP json read: " + t); }

        Set<Integer> mine = new HashSet<>();
        boolean unique = true, inputsOk = true, levelsOk = true, tradesOk = true, notJson = true, avail = true, noW132 = true;
        for (Artisans.Recipe r : rows) {
            if (!mine.add(r.product)) unique = false;
            if (json.contains(r.product)) { notJson = false; System.out.println("[TestW131Craft] json already makes " + r.product); }
            if (r.level < 1 || r.level > 99) levelsOk = false;
            if (Artisans.Trade.of(r.trade) == null || !r.trade.equals(r.trade.toUpperCase())) tradesOk = false;
            if (r.inIds == null || r.inIds.length == 0 || r.inIds.length != r.inAmts.length) inputsOk = false;
            else for (int k = 0; k < r.inIds.length; k++) if (r.inIds[k] <= 0 || r.inAmts[k] <= 0) inputsOk = false;
            if (r.product >= 1391 && r.product <= 1399 || r.product == 567) noW132 = false; // battlestaffs / unpowered orb: builder 3
        }
        for (Artisans.Recipe r : rows) for (int in : r.inIds)
            if (!json.isEmpty() && !json.contains(in) && !mine.contains(in) && !MARKET.contains(in)) { avail = false; System.out.println("[TestW131Craft] input not available: " + in + " for " + r.name); }
        check("R2 no duplicate products", unique);
        check("R3 every input id > 0, amounts > 0", inputsOk);
        check("R4 levels 1-99", levelsOk);
        check("R5 trades are real Artisans.Trade names, upper case", tradesOk);
        check("R6 no product already made by artisan-recipes.json", json.isEmpty() || notJson);
        check("R7 every input is a json product, a batch product or a market input", avail);
        check("R8 no battlestaff / unpowered orb rows (W132Orbs)", noW132);

        // names against the server item definitions (lowest id for the name = the product id)
        Path cfg = null;
        for (String p : new String[]{"<PROJECT-DIR>", "<PROJECT-DIR>"})
            if (Files.exists(Paths.get(p))) { cfg = Paths.get(p); break; }
        if (cfg == null) System.out.println("[TestW131Craft] SKIP N1 no item_configs.json");
        else {
            org.json.simple.JSONArray items = (org.json.simple.JSONArray) new org.json.simple.parser.JSONParser().parse(new String(Files.readAllBytes(cfg), StandardCharsets.UTF_8));
            Map<Integer, String> name = new HashMap<>(); Map<String, Integer> low = new HashMap<>();
            for (Object o : items) {
                org.json.simple.JSONObject j = (org.json.simple.JSONObject) o;
                int id = Integer.parseInt(String.valueOf(j.get("id"))); String n = String.valueOf(j.get("name"));
                name.put(id, n); low.merge(n.toLowerCase(), id, Math::min);
            }
            List<String> bad = new ArrayList<>();
            for (Artisans.Recipe r : rows) {
                if (!r.name.equals(name.get(r.product)) || low.get(r.name.toLowerCase()) != r.product) bad.add(r.product + "=" + name.get(r.product));
                for (int in : r.inIds) if (!name.containsKey(in)) bad.add("input " + in);
            }
            check("N1 product names match item_configs (lowest id), inputs exist " + bad, bad.isEmpty());
        }

        // W130Rows.add: flag off adds none of the batch; flag on adds all of it after the json rows
        List<Artisans.Recipe> list = new ArrayList<>();
        Artisans.Recipe seed = W130Rows.row("CRAFTING", 1741, "Leather", 1, 1, 1739, 1); list.add(seed);
        int before = W130Rows.added;
        W130Rows.add(list);
        int got = 0; for (Artisans.Recipe r : list) if (mine.contains(r.product)) got++;
        check("A1 W130Rows.add " + (on ? "adds all " + EXPECT : "adds none") + " of the batch (got " + got + ")", on ? got == EXPECT : got == 0);
        check("A2 the seed row is kept first", list.get(0) == seed);
        if (on) check("A3 added counter moved by at least the batch", W130Rows.added - before >= EXPECT);

        System.out.println("[TestW131Craft] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
