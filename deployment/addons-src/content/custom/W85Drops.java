package content.custom;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * w85 (the test notes; review GO-WITH-LIMITS p42-docs/the design notes section 5).
 *
 * Part 1, counters (no flag, log only, no behaviour change): the bot supply entering the ledger per hour (units, and gp at
 * the botRef price read without side effects), the part of it that is D3 batch ids, and the coins artisans pay shops for
 * inputs (the Artisans shop-input payment, paid to nobody). One "[W85] hour:" line per hourly economy pass, after the
 * "[Economy] world stock sink" line, then the hour's counts reset. One "[W85] flags:" line before the first hour line.
 *
 * Part 2, D3 drop areas batch 1 (-Dbots.hunt.d3Batch1, static final, default false). With the flag off every hook is
 * "W85Drops.ON && ..." and short-circuits before any new lookup, so HuntMap and the job pick are train-96 exactly.
 * With it on:
 *  - the spots in SPOT_NAMES / SPOT_AT become curated HuntMap spots (at most MAX_SPOTS);
 *  - a D3 hunt lists only BATCH ids as products (every other drop of that family is left out);
 *  - the 8 D3 items with base price >= 100k (EXCLUDE) join HuntMap.DENY;
 *  - a D3 hunt is refused at the job pick when MAX_BOTS bots are already on D3 spots (party counted), or when this hour's
 *    D3 supply value has reached GP_HOUR_CAP (20k gp/h at botRef).
 * Every limit is a constant here; the table is checked by tableWhy() at class load and the flag does nothing if it fails.
 */
public final class W85Drops {
    private W85Drops() { }

    public static final boolean FLAG = Boolean.getBoolean("bots.hunt.d3Batch1");

    // ---- the GO note's limits (section 5)
    static final int MAX_IDS = 30;          // "Batch 1 = 20-30 items": never more than 30
    static final int MAX_SPOTS = 2;         // "one or two new spots, not 30"
    static final int PRICE_CAP = 1_000;     // "all base_price < 1k"
    static final int MAX_BOTS = 4;          // "At most 4 bots on new spots at once in batch 1"
    static final long GP_HOUR_CAP = 20_000; // "new-loot value entering the ledger <= 20k gp/h fleet-wide ... at botRef price"
    static final int EXCLUDE_FLOOR = 100_000;

    // ---- the batch 1 table (spots by monster, ids with their audit base_price, 2026-11-30-economy-item-audit.json)
    /** Baby blue dragons, Taverley dungeon: spawns 2904,9797 / 2912,9797 / 2918,9800 / 2892,9800 / 2912,9808 (npc_spawns.json, ids 52/4665/4666),
     *  6 tiles south of the curated Blue dragon spot 2904,9803 and inside the same P82 key-gate box: the route bots already walk. Level 48, no dragonfire. */
    static final String[] SPOT_NAMES = {"Baby blue dragon"};
    static final int[][] SPOT_AT = {{2904, 9797}};
    /** 534 Babydragon bones (base 1): the only drop in the Baby blue dragon table (drop_tables.json, default 100%). */
    static final int[] BATCH = {534};
    static final int[] BATCH_BASE = {1};
    /** The D3 rows with base_price >= 100k: Dragon 2h sword, Draconic visage, Saradomin hilt, the four sigils, Holy elixir. */
    static final int[] EXCLUDE = {7158, 11286, 11706, 13746, 13748, 13750, 13752, 13754};
    static final int[] EXCLUDE_BASE = {132_000, 450_000, 300_000, 450_000, 450_000, 450_000, 450_000, 450_000};

    /** null when the table keeps every limit, else why not (pure: run by TestW85D3Drops). */
    static String tableWhy(String[] names, int[][] at, int[] ids, int[] base, int[] excl) {
        if (names == null || at == null || ids == null || base == null || excl == null) return "missing table";
        if (names.length != at.length) return "spot names/at differ";
        if (names.length == 0 || names.length > MAX_SPOTS) return "spots " + names.length + " (1-" + MAX_SPOTS + ")";
        if (ids.length == 0 || ids.length > MAX_IDS) return "ids " + ids.length + " (1-" + MAX_IDS + ")";
        if (ids.length != base.length) return "ids/base differ";
        for (int k = 0; k < ids.length; k++) {
            if (base[k] >= PRICE_CAP) return "id " + ids[k] + " base " + base[k] + " >= " + PRICE_CAP;
            for (int e : excl) if (e == ids[k]) return "id " + ids[k] + " is excluded";
            for (int j = 0; j < k; j++) if (ids[j] == ids[k]) return "id " + ids[k] + " twice";
            if (ids[k] == 995 || ids[k] <= 2) return "id " + ids[k] + " is coins/placeholder";
        }
        for (int[] a : at) if (a == null || a.length != 2) return "bad spot";
        return null;
    }
    static final String TABLE_WHY = tableWhy(SPOT_NAMES, SPOT_AT, BATCH, BATCH_BASE, EXCLUDE);
    /** The behaviour switch: the flag, and the table inside its limits. */
    public static final boolean ON = FLAG && TABLE_WHY == null;

    static boolean batchId(int id) { for (int b : BATCH) if (b == id) return true; return false; }
    static boolean d3Name(String name) { if (name == null) return false; for (String n : SPOT_NAMES) if (n.equals(name)) return true; return false; }
    static boolean d3Hunt(HuntMap.Hunt h) { return h != null && h.tag == null && d3Name(h.name); }

    /** Flag on: the curated spots for HuntMap.CURATED (empty map with the flag off: never called then). */
    static Map<String, core.game.world.map.Location> spots() {
        Map<String, core.game.world.map.Location> m = new HashMap<>();
        for (int k = 0; k < SPOT_NAMES.length; k++) m.put(SPOT_NAMES[k], core.game.world.map.Location.create(SPOT_AT[k][0], SPOT_AT[k][1], 0));
        return m;
    }
    /** Flag on: a D3 family keeps only batch ids (products and their chances, same order). Returns how many were dropped. Pure. */
    static int keepBatch(List<int[]> prods, List<Double> chances) {
        int cut = 0;
        for (int k = prods.size() - 1; k >= 0; k--) if (!batchId(prods.get(k)[0])) { prods.remove(k); chances.remove(k); cut++; }
        return cut;
    }

    // ---- the job-pick gate (flag on only)
    /** Pure: refuse a D3 hunt when onSpots + party would pass MAX_BOTS, or this hour's D3 value has reached the cap. */
    static String gateWhy(int onSpots, int party, long d3GpHour) {
        if (onSpots + Math.max(1, party) > MAX_BOTS) return "roster";
        if (d3GpHour >= GP_HOUR_CAP) return "gpcap";
        return null;
    }
    static volatile int skipRoster, skipCap, picks;
    static int onD3Spots() {
        int n = 0;
        for (AfkTasks.Runner r : AfkTasks.RUNNING.values()) if (r.labelOverride != null) for (String s : SPOT_NAMES) if (r.labelOverride.equals(s + "s")) n++;
        return n;
    }
    /** SmartAdventurers' job pick, flag on: true = skip this hunt. Non-D3 hunts are never touched. */
    static boolean skipHunt(HuntMap.Hunt h, int party) {
        if (!d3Hunt(h)) return false;
        String why = gateWhy(onD3Spots(), party, d3GpHour());
        if ("roster".equals(why)) { skipRoster++; return true; }
        if ("gpcap".equals(why)) { skipCap++; return true; }
        picks++;
        return false;
    }

    // ---- counters (no flag; the ledger supply call holds the Ledger lock and then this class's: never the other way round)
    static final Map<Integer, long[]> SUPPLY = new HashMap<>(); // id -> {units} this hour, bot suppliers only
    static long supplyUnits, shopGp, shopBuys;
    static long hours;
    static boolean flagsLogged;
    /** The ledger supply hook: a bot stocked n units of id (after the noted id is folded). Count only: no price lookup under the Ledger lock. */
    static synchronized void supplied(int id, int n) {
        if (n <= 0) return;
        supplyUnits += n;
        long[] c = SUPPLY.get(id);
        if (c == null) SUPPLY.put(id, c = new long[1]);
        c[0] += n;
    }
    /** Artisans: an input bought from a shop was paid for gp (paid to nobody). */
    static synchronized void shopPaid(long gp) { if (gp > 0) { shopGp += gp; shopBuys++; } }

    /** botRef without its side effects (no base recorded, no cache entry): the guide, clamped to the drift band when a base is known. */
    static int peekRef(int id) {
        int v;
        try { v = Math.max(1, core.game.ge.PriceIndex.INSTANCE.getValue(id)); } catch (Throwable t) { v = 1; }
        try {
            if (!PriceDrift.LOADED) return v;
            Integer base = PriceDrift.BASE.get(id);
            if (base == null) return v;
            long lo = Math.max(1, Math.round(base * PriceDrift.FLOOR)), hi = Math.max(lo, Math.round(base * PriceDrift.CEILING));
            return (int) Math.max(lo, Math.min(hi, v));
        } catch (Throwable t) { return v; }
    }
    static synchronized long[] d3UnitsSnapshot() { long[] u = new long[BATCH.length]; for (int k = 0; k < BATCH.length; k++) { long[] c = SUPPLY.get(BATCH[k]); u[k] = c == null ? 0 : c[0]; } return u; }
    /** This hour's D3 supply value at botRef. */
    static long d3GpHour() { long[] u = d3UnitsSnapshot(); long gp = 0; for (int k = 0; k < u.length; k++) if (u[k] > 0) gp += u[k] * peekRef(BATCH[k]); return gp; }

    static String flagsLine() {
        return "[W85] flags: d3Batch1=" + FLAG + " active=" + ON + " table=" + (TABLE_WHY == null ? "ok" : TABLE_WHY) + " spots=" + SPOT_NAMES.length + " ids=" + BATCH.length
                + " exclude=" + EXCLUDE.length + " priceCap=" + PRICE_CAP + " maxBots=" + MAX_BOTS + " gpHourCap=" + GP_HOUR_CAP;
    }
    /** The hourly line; the hour's counts reset after it. Prices are read outside every lock but this class's snapshot. */
    /** The hour's counts {hour n, supplyUnits, shopGp, shopBuys} with the per-id units in snap; the counts reset. */
    static synchronized long[] takeHour(Map<Integer, long[]> snap) {
        for (Map.Entry<Integer, long[]> e : SUPPLY.entrySet()) snap.put(e.getKey(), new long[]{e.getValue()[0]});
        long[] r = {++hours, supplyUnits, shopGp, shopBuys};
        SUPPLY.clear(); supplyUnits = 0; shopGp = 0; shopBuys = 0;
        return r;
    }
    static String hourLine() {
        Map<Integer, long[]> snap = new HashMap<>();
        long[] h = takeHour(snap); long hr = h[0], su = h[1], sg = h[2], sb = h[3];
        long supplyGp = 0, d3Units = 0, d3Gp = 0;
        for (Map.Entry<Integer, long[]> e : snap.entrySet()) {
            long gp = e.getValue()[0] * peekRef(e.getKey());
            supplyGp += gp;
            if (batchId(e.getKey())) { d3Units += e.getValue()[0]; d3Gp += gp; }
        }
        int sr = skipRoster, sc = skipCap, pk = picks; skipRoster = 0; skipCap = 0; picks = 0;
        return hourLine(hr, su, supplyGp, snap.size(), d3Units, d3Gp, sg, sb, ON ? onD3Spots() : 0, pk, sr, sc);
    }
    /** Pure format (TestW85D3Drops reads it with the farm regex). */
    static String hourLine(long hr, long supplyUnits, long supplyGp, int supplyItems, long d3Units, long d3Gp, long shopGp, long shopBuys, int d3Bots, int picks, int skipRoster, int skipCap) {
        return "[W85] hour: n=" + hr + " supplyUnits=" + supplyUnits + " supplyGp=" + supplyGp + " supplyItems=" + supplyItems + " d3Units=" + d3Units + " d3Gp=" + d3Gp
                + " d3Cap=" + GP_HOUR_CAP + " shopGp=" + shopGp + " shopBuys=" + shopBuys + " d3Bots=" + d3Bots + " d3Picks=" + picks + " d3SkipRoster=" + skipRoster + " d3SkipCap=" + skipCap
                + " active=" + ON;
    }
    /** MarketBrain's hourly pass: the flags line once, then the hour line. Never throws. */
    static void logHour() {
        try {
            if (!flagsLogged) { flagsLogged = true; System.out.println(flagsLine()); }
            System.out.println(hourLine());
        } catch (Throwable t) { System.out.println("[W85] hour failed: " + t); }
    }
}
