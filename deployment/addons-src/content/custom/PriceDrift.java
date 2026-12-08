package content.custom;

import core.ServerConstants;
import core.api.StartupListener;
import core.game.ge.GEDB;
import core.game.world.GameSettings;
import core.game.world.GameWorld;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Prices that react (plan C20). Once an hour, every item the bots trade drifts: short of stock (a bounty is out) it
 * creeps up, glutted it creeps down, by DAILY_PERCENT / 24 per hour, never outside 70%–150% of the guide price the
 * item had when drift first saw it (data/eco/price-base.json). Writes straight to the price_index table (the server
 * reads it on every lookup, nothing is cached). Real trades keep moving the index as before.
 * Flags: -Dprices.drift=false turns it off; -Dprices.driftDaily (default 2) is the daily percentage.
 */
public final class PriceDrift implements StartupListener {
    static final Timer TIMER = new Timer("PriceDrift", true);
    static final boolean FAST = Boolean.getBoolean("traders.fast");
    static final boolean ON = !"false".equalsIgnoreCase(System.getProperty("prices.drift", "true"));
    static final double DAILY_PERCENT = Double.parseDouble(System.getProperty("prices.driftDaily", "2"));
    static final double FLOOR = 0.70, CEILING = 1.50;
    static final Map<Integer, Integer> BASE = new ConcurrentHashMap<>();
    /** w148 -Dprices.baseRepair (default off): one boot repair of bases frozen at 1-2 gp, from price-base-repair.json (the test notes). */
    static final boolean REPAIR = Boolean.getBoolean("prices.baseRepair");
    /** w148 knob of prices.baseRepair (-Dprices.baseGuardPct, default 0 = off; acts only with the repair on): never adopt a new base under this % of the repair-file value. */
    static final int GUARD_PCT = Integer.getInteger("prices.baseGuardPct", 0);
    static final Map<Integer, Integer> REPAIR_TO = new ConcurrentHashMap<>(); // id -> true value (the repair file), filled only with the flag on

    @Override
    public void startup() {
        GameSettings settings = GameWorld.getSettings();
        if (settings == null || !settings.getEnable_bots() || !ON) { System.out.println("[Prices] drift off"); return; }
        load();
        if (REPAIR) repair(); // w148: before the drift timer and before any clerk round
        TIMER.schedule(new TimerTask() {
            @Override public void run() { try { drift(); } catch (Throwable t) { System.out.println("[Prices] drift failed: " + t); } }
        }, FAST ? 90_000 : 20 * 60_000, FAST ? 120_000 : 3_600_000);
        System.out.println("[Prices] drift on: " + DAILY_PERCENT + "% a day, within " + (int) (FLOOR * 100) + "–" + (int) (CEILING * 100) + "% of the base guide");
    }

    static File file() { return new File(ServerConstants.DATA_PATH, "eco/price-base.json"); }

    static void load() {
        File f = file();
        if (!f.exists()) { LOADED = true; return; }
        try (FileReader r = new FileReader(f)) {
            JSONObject j = (JSONObject) new JSONParser().parse(r);
            for (Object k : j.keySet()) BASE.put(Integer.parseInt(String.valueOf(k)), ((Number) j.get(k)).intValue());
            System.out.println("[Prices] " + BASE.size() + " base prices remembered");
            LOADED = true;
        } catch (Throwable t) { System.out.println("[Prices] could not read base prices: " + t); Ledger.quarantine(f, "Prices", t, false, true); } // audit 10-23 X-11: kept, and never rewritten this boot
    }

    // ------------------------------------------------------------ w148 -Dprices.baseRepair (the test notes)
    /** The repair file: data/eco/price-base-repair.json when present (an operator override), else the copy shipped in the build. */
    static Map<Integer, Integer> repairFile(File eco) {
        Map<Integer, Integer> m = new java.util.TreeMap<>();
        File f = new File(eco, "price-base-repair.json");
        try (java.io.Reader r = f.exists() ? new FileReader(f) : new java.io.InputStreamReader(PriceDrift.class.getResourceAsStream("price-base-repair.json"), java.nio.charset.StandardCharsets.UTF_8)) {
            JSONObject j = (JSONObject) new JSONParser().parse(r);
            for (Object k : j.keySet()) { String s = String.valueOf(k); if (s.matches("\\d+")) m.put(Integer.parseInt(s), ((Number) j.get(k)).intValue()); }
        } catch (Throwable t) { System.out.println("[Prices] base repair: no repair file (" + t + ")"); }
        return m;
    }

    /** w148 guard: with the repair on and prices.baseGuardPct > 0, a base adopted for a repair-file id is never under that % of its true value (the file value is adopted instead). Flag off: v. */
    static int guardBase(int id, int v) { return REPAIR ? guardWith(v, REPAIR_TO.get(id), GUARD_PCT) : v; }
    static int guardWith(int v, Integer truth, int pct) {
        if (pct <= 0 || truth == null || truth <= 2) return v;
        return (long) v * 100 < (long) truth * pct ? truth : v;
    }

    /** The guide store the repair reads and writes (price_index in the server; a map in TestW148BaseRepair). */
    interface Guides {
        Map<Integer, Integer> read(java.util.Set<Integer> ids) throws Exception;           // id -> value, missing rows absent
        int write(Map<Integer, Integer> update) throws Exception;                          // rows updated (never inserted)
        int lowSells(Map<Integer, Integer> floor);                                         // open player sells under the floor (-1 unknown)
    }

    /** Boot repair (flag on, after load): bases at 1-2 gp move to their repair-file value, with their guide. Repaired ids are returned. */
    static java.util.Set<Integer> repair() {
        File eco = file().getParentFile();
        java.util.Set<Integer> done = repairWith(eco, repairFile(eco), dbGuides(), PriceDrift::save);
        for (int id : done) MarketBrain.VALUE_CACHE.remove(id);
        return done;
    }

    static java.util.Set<Integer> repairWith(File eco, Map<Integer, Integer> rep, Guides g, Runnable saver) {
        java.util.Set<Integer> done = new java.util.TreeSet<>();
        REPAIR_TO.putAll(rep);
        if (!LOADED) { System.out.println("[Prices] base repair: skipped, the base file was not read"); return done; }
        Map<Integer, Integer> todo = new java.util.TreeMap<>();
        for (Map.Entry<Integer, Integer> e : rep.entrySet()) {
            Integer b = BASE.get(e.getKey());
            if (b != null && b <= 2 && e.getValue() > 2) todo.put(e.getKey(), e.getValue());
        }
        if (todo.isEmpty()) { System.out.println("[Prices] base repair: nothing to repair (" + rep.size() + " ids in the repair file)"); return done; }
        Map<Integer, Integer> old;
        try { old = g.read(todo.keySet()); } catch (Throwable t) { System.out.println("[Prices] base repair: guides unreadable, nothing changed: " + t); return done; }
        // no price_index row = the server does not trade the id on the Exchange (PriceIndex.canTrade): never add a row (that
        // would make it tradeable), and leave its base alone too (a base without its guide gives two prices)
        java.util.List<Integer> noRow = new java.util.ArrayList<>();
        for (int id : new java.util.ArrayList<>(todo.keySet())) if (!old.containsKey(id)) { todo.remove(id); noRow.add(id); }
        if (!noRow.isEmpty()) System.out.println("[Prices] base repair: no guide row, left alone: " + noRow);
        if (todo.isEmpty()) { System.out.println("[Prices] base repair: nothing to repair (no guide rows)"); return done; }
        // a. backups, written once (a later boot never overwrites the first "before")
        try {
            File bak = new File(eco, "price-base.json.bak-repair"), pf = new File(eco, "price-base.json");
            if (!bak.exists() && pf.exists()) java.nio.file.Files.copy(pf.toPath(), bak.toPath());
            File ib = new File(eco, "price-index-before-repair.json");
            if (!ib.exists()) {
                StringBuilder sb = new StringBuilder("{");
                for (int id : todo.keySet()) sb.append(sb.length() > 1 ? ", " : "").append('"').append(id).append("\": ").append(old.getOrDefault(id, -1));
                try (FileWriter w = new FileWriter(ib)) { w.write(sb.append("}\n").toString()); }
            }
        } catch (Throwable t) { System.out.println("[Prices] base repair: backup failed, nothing changed: " + t); return done; }
        // b. guides first: a base never moves without its guide (two prices: botRef 0.70 x base, value() 1)
        Map<Integer, Integer> upd = new java.util.TreeMap<>(), floor = new java.util.TreeMap<>();
        for (Map.Entry<Integer, Integer> e : todo.entrySet()) {
            int id = e.getKey(), t = e.getValue(), fl = (int) Math.round(t * FLOOR);
            floor.put(id, fl);
            if (old.get(id) < fl) upd.put(id, t); // a guide already at or over 0.70 x the true value is kept
        }
        int m;
        try { m = upd.isEmpty() ? 0 : g.write(upd); } catch (Throwable t) { System.out.println("[Prices] base repair: guide write failed, no base changed: " + t); return done; }
        StringBuilder ids = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : todo.entrySet()) {
            BASE.put(e.getKey(), e.getValue()); done.add(e.getKey());
            ids.append(' ').append(e.getKey()).append(':').append(old.get(e.getKey())).append("->").append(upd.containsKey(e.getKey()) ? e.getValue() : old.get(e.getKey()));
        }
        saver.run();
        // c./d. bot stock has no stored price (bot_offers holds item + amount; BotPrices reads guide/botFloor live), so no bot offer
        // stands at 1 gp: nothing to withdraw. Open player sells under the floor are the players' own and are only counted.
        int low = -1; try { low = g.lowSells(floor); } catch (Throwable ignored) { }
        System.out.println("[Prices] base repair: " + done.size() + " bases, " + m + " guides, 0 offers withdrawn (bot stock priced live; " + low + " player sells under the floor left open)");
        System.out.println("[Prices] base repair ids (id:guide before->after):" + ids);
        return done;
    }

    /** price_index through GEDB (the same UPDATE form as drift()). */
    static Guides dbGuides() {
        return new Guides() {
            public Map<Integer, Integer> read(java.util.Set<Integer> idSet) throws Exception {
                Map<Integer, Integer> out = new java.util.HashMap<>(); Throwable[] err = {null};
                String in = idSet.toString().replace("[", "(").replace("]", ")");
                GEDB.run(conn -> {
                    try (java.sql.Statement st = conn.createStatement(); java.sql.ResultSet rs = st.executeQuery("SELECT item_id, value FROM price_index WHERE item_id IN " + in)) {
                        while (rs.next()) out.put(rs.getInt(1), rs.getInt(2));
                    } catch (Throwable t) { err[0] = t; }
                    return kotlin.Unit.INSTANCE;
                });
                if (err[0] != null) throw new Exception(err[0]);
                return out;
            }
            public int write(Map<Integer, Integer> update) throws Exception {
                int[] n = {0}; Throwable[] err = {null}; long now = System.currentTimeMillis();
                GEDB.run(conn -> {
                    try {
                        try (java.sql.PreparedStatement st = conn.prepareStatement("UPDATE price_index SET value = ?, last_update = ? WHERE item_id = ?")) {
                            for (Map.Entry<Integer, Integer> e : update.entrySet()) { st.setInt(1, e.getValue()); st.setLong(2, now); st.setInt(3, e.getKey()); n[0] += st.executeUpdate(); }
                        }
                    } catch (Throwable t) { err[0] = t; }
                    return kotlin.Unit.INSTANCE;
                });
                if (err[0] != null) throw new Exception(err[0]);
                return n[0];
            }
            public int lowSells(Map<Integer, Integer> floor) {
                int[] n = {0};
                String in = floor.keySet().toString().replace("[", "(").replace("]", ")");
                GEDB.run(conn -> {
                    try (java.sql.Statement st = conn.createStatement(); java.sql.ResultSet rs = st.executeQuery("SELECT * from player_offers where is_sale = 1 AND offer_state < 4 AND NOT offer_state = 2 AND item_id IN " + in)) {
                        while (rs.next()) { core.game.ge.GrandExchangeOffer o = core.game.ge.GrandExchangeOffer.Companion.fromQuery(rs); if (o.getAmountLeft() > 0 && o.getOfferedValue() < floor.getOrDefault(o.getItemID(), 0)) n[0]++; }
                    } catch (Throwable t) { n[0] = -1; }
                    return kotlin.Unit.INSTANCE;
                });
                return n[0];
            }
        };
    }

    @SuppressWarnings("unchecked")
    static void save() {
        try {
            JSONObject j = new JSONObject();
            for (Map.Entry<Integer, Integer> e : BASE.entrySet()) j.put(String.valueOf(e.getKey()), e.getValue());
            file().getParentFile().mkdirs();
            Ledger.writeAtomic(file(), j.toJSONString()); // audit E-10: a truncated base file re-centred every band
        } catch (Throwable t) { System.out.println("[Prices] could not save base prices: " + t); try { Failures.Life.saveFailed("base-prices", t); } catch (Throwable ignored) { } } // batch 19c §10 save-failed
    }

    static volatile boolean LOADED; // the base file has been read (drift on): only then may others add bases and save
    static final java.util.concurrent.atomic.AtomicBoolean SAVE_PENDING = new java.util.concurrent.atomic.AtomicBoolean();

    /** A base was recorded outside drift (MarketBrain.botRef, audit E-4): one save a few seconds later, off the game thread. */
    static void saveSoon() {
        if (!SAVE_PENDING.compareAndSet(false, true)) return;
        TIMER.schedule(new TimerTask() { @Override public void run() { SAVE_PENDING.set(false); save(); } }, 5_000);
    }

    /** batch 19c §4.6 price-outlier (logging only): value <= 0, value outside 50%-200% of BASE, or botRef under half the value. Never adds a base. */
    static void outliers(String src) {
        if (!Failures.ON) return;
        for (int id : MarketBrain.CATALOGUE) {
            try {
                if (!MarketBrain.tradeable(id)) continue;
                int v = MarketBrain.value(id); Integer base = BASE.get(id);
                int ref = base != null && LOADED ? MarketBrain.botRef(id) : v; // botRef only adds a base when there is none: read it only when there is one
                if (v <= 0 || base != null && (v * 2L < base || v > 2L * base) || ref * 2L < v) Failures.Econ.priceOutlier(id, v, base == null ? -1 : base, ref, src);
            } catch (Throwable ignored) { }
        }
    }

    static synchronized void drift() {
        if (!LOADED) { System.out.println("[Prices] drift off this boot: price-base.json could not be read (audit 10-23 X-11)"); return; } // it rewrote the file from today's guides and re-centred every band
        try { outliers("drift"); } catch (Throwable ignored) { } // batch 19c §4.6
        if (REPAIR) try { // w148 (flag on only): the repaired ids' guide/base each hour, for the A/B fire check
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<Integer, Integer> e : REPAIR_TO.entrySet()) { Integer b = BASE.get(e.getKey()); if (b != null && e.getValue() > 2) sb.append(' ').append(e.getKey()).append('=').append(MarketBrain.value(e.getKey())).append('/').append(b); }
            if (sb.length() > 0) System.out.println("[Prices] repair ids now (id=guide/base):" + sb);
        } catch (Throwable ignored) { }
        double step = DAILY_PERCENT / 24.0 / 100.0;
        List<int[]> changes = new ArrayList<>(); // id, from, to
        boolean newBase = false;
        // Only the genuinely short items rise: the 40 most wanted, and only while under a quarter of their target.
        // (The first trial let every item with any bounty rise: 627 up, 16 down, which is inflation by another name.)
        java.util.Set<Integer> wanted = new java.util.HashSet<>();
        for (MarketBrain.Entry e : MarketBrain.topBounties(40)) wanted.add(e.id);
        for (int id : MarketBrain.CATALOGUE) {
            if (!MarketBrain.tradeable(id)) continue;
            boolean scarce = wanted.contains(id) && MarketBrain.stockOf(id) * 4 < MarketBrain.target(id) && SmartAdventurers.capable(id); // audit E5: Onyx drifted up for ever
            boolean glut = MarketBrain.isSurplus(id);
            if (scarce == glut) continue; // neither, or contradictory: leave it
            int cur = MarketBrain.value(id);
            if (cur <= 0) continue;
            Integer base = BASE.get(id);
            if (base == null) { base = guardBase(id, cur); BASE.put(id, base); newBase = true; } // w148 guard (flag off: base = cur)
            int target = scarce ? (int) Math.ceil(cur * (1 + step)) : (int) Math.floor(cur * (1 - step));
            if (scarce && target == cur) target = cur + 1;
            if (glut && target == cur) target = cur - 1;
            int lo = (int) Math.max(1, Math.round(base * FLOOR)), hi = (int) Math.max(lo, Math.round(base * CEILING));
            target = Math.max(lo, Math.min(hi, target));
            if (target != cur) changes.add(new int[]{id, cur, target});
        }
        if (newBase) save();
        if (changes.isEmpty()) { System.out.println("[Prices] drift: nothing to move"); return; }
        final List<int[]> apply = changes;
        final long now = System.currentTimeMillis();
        try {
            GEDB.run(conn -> {
                try {
                    java.sql.PreparedStatement st = conn.prepareStatement("UPDATE price_index SET value = ?, last_update = ? WHERE item_id = ?");
                    for (int[] c : apply) { st.setInt(1, c[2]); st.setLong(2, now); st.setInt(3, c[0]); st.addBatch(); }
                    st.executeBatch();
                    st.close();
                } catch (Throwable t) { System.out.println("[Prices] drift update failed: " + t); }
                return kotlin.Unit.INSTANCE;
            });
        } catch (Throwable t) { System.out.println("[Prices] drift db: " + t); return; }
        int up = 0, down = 0; int[] biggest = null;
        for (int[] c : apply) { if (c[2] > c[1]) up++; else down++; if (biggest == null || Math.abs(c[2] - c[1]) > Math.abs(biggest[2] - biggest[1])) biggest = c; }
        System.out.println("[Prices] drift: " + up + " up, " + down + " down" + (biggest != null ? " (e.g. " + MarketBrain.name(biggest[0]) + " " + biggest[1] + " -> " + biggest[2] + " gp)" : ""));
        MarketBrain.priceCacheClear();
    }
}
