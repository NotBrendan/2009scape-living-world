package content.custom;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * w85 (the test notes): D3 drop areas batch 1 behind -Dbots.hunt.d3Batch1 (default off), and the log-only loot/shop
 * counters ("[W85] hour:" line). Limits from the review GO-WITH-LIMITS note 2026-12-02-d1d4-moneyflow-gonogo.md section 5.
 * Plain java, no world. Run bare (flag off) and with -Dbots.hunt.d3Batch1=true: all PASS.
 *   java -cp "out;server.jar" content.custom.TestW85D3Drops [addons custom dir]
 */
public final class TestW85D3Drops {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW85D3Drops] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }

    /** The farm regex for the hour line (the test notes). */
    static final Pattern HOUR = Pattern.compile("\\[W85\\] hour: n=(\\d+) supplyUnits=(\\d+) supplyGp=(\\d+) supplyItems=(\\d+) d3Units=(\\d+) d3Gp=(\\d+) d3Cap=20000 shopGp=(\\d+) shopBuys=(\\d+) d3Bots=(\\d+) d3Picks=(\\d+) d3SkipRoster=(\\d+) d3SkipCap=(\\d+) active=(true|false)");

    public static void main(String[] a) throws Exception {
        try { run(a.length > 0 ? a[0] : "deployment/addons-src/content/custom"); } catch (Throwable ex) { fail++; System.out.println("[TestW85D3Drops] FAIL error " + ex); }
        System.out.println("[TestW85D3Drops] DONE " + pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }

    static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }

    static void run(String dir) throws Exception {
        boolean flagP = Boolean.getBoolean("bots.hunt.d3Batch1");

        // ---- the flag
        check("FLAG as loaded = -Dbots.hunt.d3Batch1 (" + flagP + ")", W85Drops.FLAG == flagP);
        check("table keeps every limit (tableWhy null)", W85Drops.TABLE_WHY == null);
        check("ON = flag && table ok", W85Drops.ON == (flagP && W85Drops.TABLE_WHY == null));
        if (!flagP) check("flag off: not active, no gate counter moved", !W85Drops.ON && W85Drops.skipRoster == 0 && W85Drops.skipCap == 0 && W85Drops.picks == 0);

        // ---- the GO note's limits on the table
        check("limits are the GO note's: <=30 ids, <=2 spots, base < 1k, <=4 bots, <=20k gp/h",
                W85Drops.MAX_IDS == 30 && W85Drops.MAX_SPOTS == 2 && W85Drops.PRICE_CAP == 1000 && W85Drops.MAX_BOTS == 4 && W85Drops.GP_HOUR_CAP == 20_000);
        check("batch: 1-30 ids, 1-2 spots", W85Drops.BATCH.length >= 1 && W85Drops.BATCH.length <= 30 && W85Drops.SPOT_NAMES.length >= 1 && W85Drops.SPOT_NAMES.length <= 2 && W85Drops.SPOT_AT.length == W85Drops.SPOT_NAMES.length);
        boolean ids = true;
        for (int k = 0; k < W85Drops.BATCH.length; k++) {
            int id = W85Drops.BATCH[k];
            if (W85Drops.BATCH_BASE[k] >= 1000 || id == 995 || id <= 2 || HuntMap.DENY.contains(id)) ids = false;
            for (int e : W85Drops.EXCLUDE) if (e == id) ids = false;
        }
        check("batch ids: none excluded, none in DENY, every base_price < 1k, no coins", ids);
        boolean excl = W85Drops.EXCLUDE.length == 8 && W85Drops.EXCLUDE_BASE.length == 8;
        for (int b : W85Drops.EXCLUDE_BASE) if (b < W85Drops.EXCLUDE_FLOOR) excl = false;
        check("exclude: the 8 D3 items >= 100k", excl);
        boolean denied = true;
        for (int e : W85Drops.EXCLUDE) if (HuntMap.DENY.contains(e) != W85Drops.ON) denied = false;
        check("DENY holds the 8 exactly when active (" + W85Drops.ON + ")", denied);
        check("DENY otherwise as train-96 (coins, charms, placeholders: 8 ids + 8 when active)", HuntMap.DENY.size() == 8 + (W85Drops.ON ? 8 : 0) && HuntMap.DENY.contains(995));
        check("CURATED has the D3 spot exactly when active", HuntMap.CURATED.containsKey("Baby blue dragon") == W85Drops.ON);
        if (W85Drops.ON) check("active: the spot is Taverley dungeon 2904,9797", HuntMap.CURATED.get("Baby blue dragon").getX() == 2904 && HuntMap.CURATED.get("Baby blue dragon").getY() == 9797);

        // ---- tableWhy refuses anything outside the limits
        int[] many = new int[31], manyB = new int[31]; for (int k = 0; k < 31; k++) { many[k] = 100 + k; manyB[k] = 5; }
        String[] one = {"X"}; int[][] at1 = {{1, 1}};
        check("tableWhy: 31 ids refused", W85Drops.tableWhy(one, at1, many, manyB, W85Drops.EXCLUDE) != null);
        check("tableWhy: 30 ids fine", W85Drops.tableWhy(one, at1, Arrays.copyOf(many, 30), Arrays.copyOf(manyB, 30), W85Drops.EXCLUDE) == null);
        check("tableWhy: 3 spots refused", W85Drops.tableWhy(new String[]{"A", "B", "C"}, new int[][]{{1, 1}, {2, 2}, {3, 3}}, new int[]{534}, new int[]{1}, W85Drops.EXCLUDE) != null);
        check("tableWhy: base 1000 refused, 999 fine", W85Drops.tableWhy(one, at1, new int[]{534}, new int[]{1000}, W85Drops.EXCLUDE) != null && W85Drops.tableWhy(one, at1, new int[]{534}, new int[]{999}, W85Drops.EXCLUDE) == null);
        check("tableWhy: an excluded id refused", W85Drops.tableWhy(one, at1, new int[]{11286}, new int[]{1}, W85Drops.EXCLUDE) != null);
        check("tableWhy: coins / twice refused", W85Drops.tableWhy(one, at1, new int[]{995}, new int[]{1}, W85Drops.EXCLUDE) != null && W85Drops.tableWhy(one, at1, new int[]{534, 534}, new int[]{1, 1}, W85Drops.EXCLUDE) != null);

        // ---- flag on: only the batch ids are added, same order
        List<int[]> prods = new ArrayList<>(); List<Double> ch = new ArrayList<>();
        for (int id : new int[]{526, 534, 1739, 534}) { prods.add(new int[]{id}); ch.add(id == 534 ? 1.0 : 0.5); }
        int cut = W85Drops.keepBatch(prods, ch);
        check("keepBatch: only batch ids stay, in order, chances follow", cut == 2 && prods.size() == 2 && prods.get(0)[0] == 534 && prods.get(1)[0] == 534 && ch.size() == 2 && ch.get(0) == 1.0);
        check("d3Name: the spot name only", W85Drops.d3Name("Baby blue dragon") && !W85Drops.d3Name("Blue dragon") && !W85Drops.d3Name(null));
        HuntMap.Hunt h = new HuntMap.Hunt(); h.name = "Baby blue dragon";
        HuntMap.Hunt x = new HuntMap.Hunt(); x.name = "Baby blue dragon"; x.tag = "elsewhere";
        HuntMap.Hunt blue = new HuntMap.Hunt(); blue.name = "Blue dragon";
        check("d3Hunt: main spot yes, a tagged extra spot or another family no", W85Drops.d3Hunt(h) && !W85Drops.d3Hunt(x) && !W85Drops.d3Hunt(blue) && !W85Drops.d3Hunt(null));

        // ---- the job-pick gate: never a 5th bot, stop at 20k gp/h
        check("gate: 0 on spots, solo, 0 gp -> go", W85Drops.gateWhy(0, 1, 0) == null);
        check("gate: 3 on spots + solo = 4 -> go", W85Drops.gateWhy(3, 1, 0) == null);
        check("gate: 4 on spots + solo -> roster", "roster".equals(W85Drops.gateWhy(4, 1, 0)));
        check("gate: 3 on spots + a party of 2 -> roster", "roster".equals(W85Drops.gateWhy(3, 2, 0)));
        check("gate: 19,999 gp this hour -> go; 20,000 -> gpcap", W85Drops.gateWhy(0, 1, 19_999) == null && "gpcap".equals(W85Drops.gateWhy(0, 1, 20_000)));
        boolean never5 = true;
        for (int on = 0; on <= 8; on++) for (int party = 0; party <= 5; party++) if (W85Drops.gateWhy(on, party, 0) == null && on + Math.max(1, party) > 4) never5 = false;
        check("gate: no (onSpots, party) lets more than 4 bots onto D3 spots", never5);
        check("skipHunt: a non-D3 hunt is never touched", !W85Drops.skipHunt(blue, 1) && W85Drops.skipRoster == 0 && W85Drops.skipCap == 0);

        // ---- counters: count only, reset each hour
        W85Drops.supplied(534, 5); W85Drops.supplied(526, 3); W85Drops.supplied(534, 0); W85Drops.shopPaid(120); W85Drops.shopPaid(0);
        check("counters: supply units by id, shop gp and buys", W85Drops.supplyUnits == 8 && W85Drops.SUPPLY.get(534)[0] == 5 && W85Drops.SUPPLY.get(526)[0] == 3 && W85Drops.shopGp == 120 && W85Drops.shopBuys == 1);
        check("counters: d3 units snapshot = batch ids only", W85Drops.d3UnitsSnapshot()[0] == 5);
        Map<Integer, long[]> snap = new HashMap<>();
        long[] hr = W85Drops.takeHour(snap);
        check("takeHour: returns the hour and resets", hr[0] == 1 && hr[1] == 8 && hr[2] == 120 && hr[3] == 1 && snap.get(534)[0] == 5 && W85Drops.supplyUnits == 0 && W85Drops.SUPPLY.isEmpty() && W85Drops.shopGp == 0 && W85Drops.shopBuys == 0);
        String line = W85Drops.hourLine(1, 8, 2000, 2, 5, 400, 120, 1, 0, 3, 1, 0);
        Matcher m = HOUR.matcher(line);
        check("hour line matches the farm regex: " + line, m.matches() && "400".equals(m.group(6)) && "120".equals(m.group(7)));
        check("flags line names the flag and the limits", W85Drops.flagsLine().startsWith("[W85] flags: d3Batch1=" + flagP + " active=" + W85Drops.ON) && W85Drops.flagsLine().contains("gpHourCap=20000") && W85Drops.flagsLine().contains("maxBots=4"));

        // ---- source: flag off short-circuits, and no hook moves coins
        String hm = new String(Files.readAllBytes(Paths.get(dir, "HuntMap.java")), "UTF-8");
        String sa = new String(Files.readAllBytes(Paths.get(dir, "SmartAdventurers.java")), "UTF-8");
        String lg = new String(Files.readAllBytes(Paths.get(dir, "Ledger.java")), "UTF-8");
        String ar = new String(Files.readAllBytes(Paths.get(dir, "Artisans.java")), "UTF-8");
        String mb = new String(Files.readAllBytes(Paths.get(dir, "MarketBrain.java")), "UTF-8");
        String w = new String(Files.readAllBytes(Paths.get(dir, "W85Drops.java")), "UTF-8");
        check("HuntMap: 3 hooks, each 'if (W85Drops.ON' first", count(hm, "W85Drops.") == 7 && count(hm, "if (W85Drops.ON") == 3);
        check("SmartAdventurers: 1 hook, 'if (W85Drops.ON && j.hunt != null' first", count(sa, "W85Drops.") == 2 && count(sa, "if (W85Drops.ON && j.hunt != null && W85Drops.skipHunt(j.hunt, party)) continue;") == 1);
        check("Ledger: one count-only hook in supply, none in consume/settle", count(lg, "W85Drops.") == 1 && count(lg, "if (who != null) W85Drops.supplied(id, n);") == 1);
        check("Artisans: the paid amount is train-96's expression, counted after a good pay only",
                count(ar, "W85Drops.") == 1 && count(ar, "long w85Gp = (long) Math.max(1, MarketBrain.value(plan.r.inIds[k])) * shop[k]; if (!Ledger.Wallet.pay(who, w85Gp))") == 1 && count(ar, "return false; } W85Drops.shopPaid(w85Gp);") == 1);
        check("MarketBrain: the hour line after the world stock sink line", count(mb, "W85Drops.") == 1 && mb.indexOf("W85Drops.logHour()") > mb.indexOf("Ledger.worldSinkLine()"));
        check("W85Drops moves no coins (no Wallet call, no Ledger write)", !w.contains("Wallet.") && !w.contains("Ledger.supply") && !w.contains("Ledger.consume") && !w.contains("addPaid"));
        check("W85Drops prices without side effects (no botRef/value/BASE.put)", !w.contains("MarketBrain.botRef") && !w.contains("MarketBrain.value(") && !w.contains("BASE.put") && !w.contains("saveSoon"));
    }
}
