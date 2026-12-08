package content.custom;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

/**
 * w57-threads (train-87 Lane B, audit F9 + G5): timer threads stop reading or changing live game state.
 * Each area has its own default-off flag; with a flag off the old statement runs exactly as before.
 *   bots.sync.market  F9   MarketBrain's timer gets fleetIn / the hourly fleet total / the clerk round's wallets from a read
 *                          made on the game thread (posted as a world Pulse, the timer waits up to w57.waitMs, default 3000);
 *                          a read that does not come back in time falls back to the old live read (counted as a miss)
 *   bots.sync.spawn   G5.1 PrivateWorldAddons.later(): the extra supply bots are made on the game thread (as BotLife does, audit #27)
 *   bots.sync.saves   G5.2 the 10-min Artisans + ServiceBots saves run on the game thread (containers read between ticks)
 *   bots.sync.heat    G5.4 Heat.rebuild(): DANGER is updated in place without the empty window (put new, then drop gone keys)
 *   bots.sync.routes  G5.5 RouteMap.decay() re-checks under the edge lock; RouteMap.save() copies each edge under its lock
 *   bots.sync.economy G5.3 Economy.write(): the snapshot tree is built on the game thread, written on the w57 writer thread
 *   bots.sync.nav     G5.6 NavPlanner.isToll() bounds by both toll arrays; reachable() is dropped when a graph swap overlapped it
 * Static init reads system properties only; the hour timer starts only with a flag on.
 */
final class W57Sync {
    static final boolean MARKET = Boolean.getBoolean("bots.sync.market");
    static final boolean SPAWN = Boolean.getBoolean("bots.sync.spawn");
    static final boolean SAVES = Boolean.getBoolean("bots.sync.saves");
    static final boolean HEAT = Boolean.getBoolean("bots.sync.heat");
    static final boolean ROUTES = Boolean.getBoolean("bots.sync.routes");
    static final boolean NAV = Boolean.getBoolean("bots.sync.nav");
    static final boolean ECONOMY = Boolean.getBoolean("bots.sync.economy");
    static final boolean ANY = MARKET || SPAWN || SAVES || HEAT || ROUTES || NAV || ECONOMY;
    static final long WAIT_MS = Long.getLong("w57.waitMs", 3_000L);

    static final AtomicInteger fleetSnap = new AtomicInteger(), fleetMiss = new AtomicInteger(), totalSnap = new AtomicInteger(), totalMiss = new AtomicInteger(),
            walletSnap = new AtomicInteger(), walletMiss = new AtomicInteger(), spawnPosted = new AtomicInteger(), savesRun = new AtomicInteger(),
            heatSwap = new AtomicInteger(), decayRaced = new AtomicInteger(), edgeRows = new AtomicInteger(), tollShort = new AtomicInteger(), reachDropped = new AtomicInteger();
    static final AtomicInteger saveWrites = new AtomicInteger(), saveCoalesced = new AtomicInteger(), saveFailed = new AtomicInteger();
    static final AtomicInteger econBuilt = new AtomicInteger(), econFailed = new AtomicInteger();
    static volatile long saveMaxMs, waitMaxMs, writeMaxMs, econMaxMs;

    static {
        if (ANY) {
            long ms = Long.getLong("w57.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w57-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String hourLine() {
        return "[W57] hour: fleetSnap=" + fleetSnap + " fleetMiss=" + fleetMiss + " totalSnap=" + totalSnap + " totalMiss=" + totalMiss
                + " walletSnap=" + walletSnap + " walletMiss=" + walletMiss + " waitMaxMs=" + waitMaxMs + " spawnPosted=" + spawnPosted
                + " saves=" + savesRun + " saveMaxMs=" + saveMaxMs + " saveWrites=" + saveWrites + " saveCoalesced=" + saveCoalesced + " saveFailed=" + saveFailed + " writeMaxMs=" + writeMaxMs + " heatSwap=" + heatSwap + " decayRaced=" + decayRaced + " edgeRows=" + edgeRows
                + " tollShort=" + tollShort + " reachDropped=" + reachDropped + " econBuilt=" + econBuilt + " econFailed=" + econFailed + " econMaxMs=" + econMaxMs
                + " flags=" + (MARKET ? "M" : "-") + (SPAWN ? "P" : "-") + (SAVES ? "S" : "-") + (HEAT ? "H" : "-") + (ROUTES ? "R" : "-") + (NAV ? "N" : "-") + (ECONOMY ? "E" : "-");
    }

    // ------------------------------------------------------------------ posting to the game thread

    /** Test seam: null = the world pulser. */
    static volatile Consumer<Runnable> POSTER;

    static boolean onGameThread() { return Thread.currentThread().getName().contains("Major Update"); }

    /** Runs r on the game thread (a one-tick world Pulse). False when it could not be posted (no world). */
    static boolean post(Runnable r) {
        Consumer<Runnable> p = POSTER;
        try { if (p != null) p.accept(r); else Pulser.submit(r); return true; } catch (Throwable t) { return false; }
    }

    /** Kept apart so W57Sync itself never names engine classes in its own init. */
    static final class Pulser {
        static void submit(Runnable r) {
            core.game.world.GameWorld.getPulser().submit(new core.game.system.task.Pulse(1) { @Override public boolean pulse() { r.run(); return true; } });
        }
    }

    /** s.get() made on the game thread; the caller waits up to ms. Null when it could not be posted, threw, or did not come back in time. */
    static <T> T onGameAndWait(Supplier<T> s, long ms) {
        if (onGameThread()) { try { return s.get(); } catch (Throwable t) { return null; } }
        final AtomicReference<T> out = new AtomicReference<>();
        final CountDownLatch done = new CountDownLatch(1);
        long t0 = System.nanoTime();
        if (!post(() -> { try { out.set(s.get()); } catch (Throwable ignored) { } finally { done.countDown(); } })) return null;
        try { if (!done.await(ms, TimeUnit.MILLISECONDS)) return null; } catch (InterruptedException e) { Thread.currentThread().interrupt(); return null; }
        long took = (System.nanoTime() - t0) / 1_000_000L; if (took > waitMaxMs) waitMaxMs = took;
        return out.get();
    }

    // ------------------------------------------------------------------ bots.sync.market (F9)

    static volatile boolean fleetLogged;

    /** MarketBrain's boot-fair tick: CoinWatch.fleetIn() made on the game thread; the live read as before when it misses. */
    static int[] fleetIn() { return fleetIn(CoinWatch::fleetIn); }
    static int[] fleetIn(Supplier<int[]> read) {
        int[] r = onGameAndWait(read, WAIT_MS);
        if (r != null) { fleetSnap.incrementAndGet(); if (!fleetLogged) { fleetLogged = true; System.out.println("[W57] market fleetIn read on the game thread: " + r[0] + " of " + r[1]); } return r; }
        fleetMiss.incrementAndGet(); System.out.println("[W57] market snapshot missed (fleetIn), live read");
        return read.get();
    }

    /** MarketBrain's hourly: the fleet total for Ledger.econRoundStart, made on the game thread. Null (= the old live read) with the econ flags off or on a miss. */
    static long[] fleetTotal() { return Ledger.CLERK_BAND_BUDGET || Ledger.EXPORT_PAY ? fleetTotal(CoinWatch::total) : null; }
    static long[] fleetTotal(Supplier<long[]> read) {
        long[] t = onGameAndWait(read, WAIT_MS);
        if (t != null) { totalSnap.incrementAndGet(); System.out.println("[W57] market econ total " + t[0] + " gp " + t[1] + " bots read on the game thread"); return t; }
        totalMiss.incrementAndGet(); System.out.println("[W57] market snapshot missed (econ total), live read");
        return null;
    }

    /** Every active player's wallet (bank + pack coins) by lower-case name. Game thread only. */
    static Map<String, Long> onlineWallets() {
        Map<String, Long> m = new HashMap<>();
        for (core.game.node.entity.player.Player q : core.game.world.repository.Repository.getPlayers())
            if (q != null && q.isActive()) m.put(q.getUsername().toLowerCase(Locale.ROOT), Ledger.Wallet.coins(q));
        return Collections.unmodifiableMap(m);
    }

    /** Ledger.clerkRound's coinsOf: one wallet snapshot made on the game thread for the round; a name not in it (logged in since) reads as before. */
    static ToLongFunction<String> coinsOf(Map<String, Long> wealth) { Map<String, Long> snap = onGameAndWait(W57Sync::onlineWallets, WAIT_MS); clerkSnap = snap; return coinsOf(wealth, snap, Ledger.Wallet::coinsOf); }
    /** w64 D4: the wallet snapshot of the clerk round in progress (null = missed, or no round yet). Written and read on the clerk thread. */
    static volatile Map<String, Long> clerkSnap;
    /** w64 D4: clerkRound's online test from the same snapshot as its wallets (k = lower-case name); the old live lookup on a miss. */
    static boolean clerkOnline(String k, String n) { Map<String, Long> s = clerkSnap; return s != null ? s.containsKey(k) : Ledger.Wallet.findOnline(n) != null; }
    static ToLongFunction<String> coinsOf(Map<String, Long> wealth, Map<String, Long> snap, ToLongFunction<String> live) {
        if (snap == null) { walletMiss.incrementAndGet(); System.out.println("[W57] market snapshot missed (clerk wallets), live read"); return n -> wealth.computeIfAbsent(n.toLowerCase(Locale.ROOT), k -> live.applyAsLong(n)); }
        walletSnap.incrementAndGet(); System.out.println("[W57] market clerk wallets " + snap.size() + " players read on the game thread");
        return n -> wealth.computeIfAbsent(n.toLowerCase(Locale.ROOT), k -> { Long v = snap.get(k); return v != null ? v : live.applyAsLong(n); });
    }

    // ------------------------------------------------------------------ bots.sync.spawn (G5.1)

    /** PrivateWorldAddons.later(): the spawn runs on the game thread; a failure is logged and counted as before. */
    static void spawnOnGame(Runnable spawn) {
        spawnPosted.incrementAndGet();
        System.out.println("[W57] spawn extra bot posted to the game thread");
        if (!post(() -> spawnRun(spawn))) spawnRun(spawn); // no world to post to: as before
    }
    static void spawnRun(Runnable spawn) {
        try { spawn.run(); } catch (Throwable t) {
            System.out.println("[ExtraBots] spawn failed: " + t);
            try { Failures.Life.loginFailed("extra", null, t); } catch (Throwable ignored) { }
        }
    }

    // ------------------------------------------------------------------ bots.sync.saves (G5.2)

    /*
     * Each save is split in two. BUILD (game thread): Artisans/ServiceBots.buildSave copy the live banks, packs and gear
     * into a fresh JSON tree, no I/O. WRITE (one daemon writer thread): writeSave serialises that tree and writes it with
     * Ledger.writeAtomic (fsync + atomic rename). Per file only the newest built tree waits to be written (coalescing),
     * and the single writer plus WRITE_LOCK mean two writes of one file never overlap. At shutdown closeSaves() stops the
     * writer (an in-flight write finishes first) and SmartAdventurers then saves synchronously as before.
     */

    /** The Artisans timer's save: built on the game thread, written on the w57 writer thread. */
    static void saves() { saves(new String[]{"artisans", "servicebots"}, W57Sync::artisansJob, W57Sync::serviceBotsJob); }
    static Runnable artisansJob() { org.json.simple.JSONArray a = Artisans.buildSave(); return a == null ? null : () -> Artisans.writeSave(a); }
    static Runnable serviceBotsJob() { org.json.simple.JSONObject d = ServiceBots.buildSave(); return d == null ? null : () -> ServiceBots.writeSave(d); }

    /** builds[i] runs on the game thread and returns the write job of its snapshot (null = nothing to save); the job is queued under keys[i]. */
    @SafeVarargs
    static void saves(String[] keys, Supplier<Runnable>... builds) {
        Runnable r = () -> {
            long t0 = System.nanoTime(); int queued = 0;
            for (int i = 0; i < builds.length; i++) {
                try { Runnable job = builds[i].get(); if (job != null) { queueWrite(keys[i], job); queued++; } }
                catch (Throwable t) { System.out.println("[Artisans] save failed: " + t); }
            }
            long ms = (System.nanoTime() - t0) / 1_000_000L; if (ms > saveMaxMs) saveMaxMs = ms;
            savesRun.incrementAndGet();
            System.out.println("[W57] saves built on the game thread in " + ms + " ms, " + queued + " writes queued");
        };
        if (savesStall(savesRun.get())) System.out.println("[W57] saves WARNING: no save built on the game thread for 2 timer periods (savesRun stuck at " + savesRun.get() + "): game thread stalled or posts dropped");
        if (!post(r)) r.run(); // no world: built on this thread, still written by the writer
    }

    /** w64 D5: called once per timer period with savesRun before the post. True once when it has not moved for two periods; re-arms when it moves. Timer thread only. */
    static int stallSeen = -1, stallPeriods;
    static boolean savesStall(int run) {
        if (run != stallSeen) { stallSeen = run; stallPeriods = 0; return false; }
        return ++stallPeriods == 2;
    }

    static final Object WRITE_LOCK = new Object();
    static final Map<String, Runnable> PENDING = new java.util.concurrent.ConcurrentHashMap<>();
    static volatile boolean savesClosed;
    private static java.util.concurrent.ExecutorService writer;

    static synchronized java.util.concurrent.ExecutorService writer() {
        if (writer == null) writer = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "w57-save-writer"); t.setDaemon(true); return t; });
        return writer;
    }

    /** Queues a built snapshot's write. An older snapshot of the same key still waiting is replaced (only the newest is written). */
    static void queueWrite(String key, Runnable job) {
        if (savesClosed) { System.out.println("[W57] saves closed, " + key + " not queued (" + ("economy".equals(key) ? "dropped at shutdown" : "the shutdown save writes it") + ")"); return; }
        if (PENDING.put(key, job) != null) { saveCoalesced.incrementAndGet(); System.out.println("[W57] saves coalesced " + key + ": the older pending snapshot was dropped"); return; }
        writer().execute(() -> drain(key));
    }

    static void drain(String key) {
        Runnable job = PENDING.remove(key);
        if (job == null) return;
        synchronized (WRITE_LOCK) {
            if (savesClosed) return; // the synchronous shutdown save is newer
            long t0 = System.nanoTime();
            try { job.run(); saveWrites.incrementAndGet(); } catch (Throwable t) { saveFailed.incrementAndGet(); System.out.println("[W57] saves write " + key + " failed: " + t); }
            long ms = (System.nanoTime() - t0) / 1_000_000L; if (ms > writeMaxMs) writeMaxMs = ms;
        }
    }

    /** Shutdown: no queued write runs after this returns (an in-flight one finishes first); the caller then saves synchronously. */
    static void closeSaves() {
        savesClosed = true;
        int dropped = PENDING.size(); PENDING.clear();
        synchronized (WRITE_LOCK) { } // waits out a write in progress
        System.out.println("[W57] saves closed for shutdown (" + dropped + " pending dropped), final saves synchronous");
    }

    // ------------------------------------------------------------------ bots.sync.economy (G5.3)

    /*
     * Economy's 10-min snapshot, split like the saves. BUILD (game thread, one Pulse): Economy.buildEconomy reads the
     * ledger, wallets, brains, bounty board, deaths and crews into a fresh JSON tree of plain values, no I/O. WRITE (the
     * w57-save-writer thread): Economy.writeEconomy serialises it and calls Ledger.writeAtomic. Key "economy" in PENDING,
     * so only the newest built snapshot waits (coalescing). Ledger.save() stays on the Economy timer, as before.
     */
    static void economy() { economy(W57Sync::economyJob); }
    static Runnable economyJob() { org.json.simple.JSONObject root = Economy.buildEconomy(); return () -> Economy.writeEconomy(root); }

    /** build runs on the game thread and returns the write job of its snapshot (null = nothing to write); the job is queued under "economy". */
    static void economy(Supplier<Runnable> build) {
        Runnable r = () -> {
            long t0 = System.nanoTime(); Runnable job;
            try { job = build.get(); } catch (Throwable t) { econFailed.incrementAndGet(); System.out.println("[Economy] snapshot failed: " + t); return; }
            long ms = (System.nanoTime() - t0) / 1_000_000L; if (ms > econMaxMs) econMaxMs = ms;
            econBuilt.incrementAndGet();
            if (job != null) queueWrite("economy", job);
            System.out.println("[W57] economy built on the game thread in " + ms + " ms" + (job != null ? ", write queued" : ", nothing to write"));
        };
        if (!post(r)) r.run(); // no world: built on this thread, still written by the writer
    }

    // ------------------------------------------------------------------ bots.sync.heat (G5.4)

    /**
     * target becomes fresh without an empty window: new values first (a key in both never goes missing), then keys gone
     * from fresh are dropped. For a ConcurrentHashMap target every reader sees each key's old or new value.
     * Returns {added, removed, kept}.
     */
    static <K, V> int[] replaceInPlace(Map<K, V> target, Map<K, V> fresh) {
        int added = 0, kept = 0;
        for (K k : fresh.keySet()) if (target.containsKey(k)) kept++; else added++;
        target.putAll(fresh);
        int before = target.size();
        target.keySet().retainAll(fresh.keySet());
        int removed = Math.max(0, before - target.size());
        return new int[]{added, removed, kept};
    }

    static void heat(Map<Integer, Integer> danger, Map<Integer, Integer> fresh) {
        int[] r = replaceInPlace(danger, fresh);
        heatSwap.incrementAndGet();
        System.out.println("[W57] heat danger swap +" + r[0] + " -" + r[1] + " =" + r[2] + " cells");
    }

    /** For readers that hold a map they rebuild whole: build fresh, then publish it with one volatile write (never clear()+refill). */
    static <K, V> Map<K, V> frozen(Map<K, V> fresh) { return Collections.unmodifiableMap(new HashMap<>(fresh)); }

    // ------------------------------------------------------------------ bots.sync.routes (G5.5)

    /** RouteMap.decay(): the same rule, re-checked under the edge's lock (a success between the check and the decrement keeps its fail). */
    static void decay(Map<Integer, RouteMap.Edge[]> edges, boolean walls) {
        int raced = 0;
        for (RouteMap.Edge[] es : edges.values()) for (RouteMap.Edge e : es) {
            if (e == null || !(e.ok == 0 && e.fail > 0 && (e.fail < 10 || walls))) continue;
            synchronized (e) { if (e.ok == 0 && e.fail > 0 && (e.fail < 10 || walls)) e.fail--; else raced++; }
        }
        if (raced > 0) { decayRaced.addAndGet(raced); System.out.println("[W57] routes decay raced " + raced + " edges (kept)"); }
    }

    /**
     * RouteMap.edge(): a new edge with its fields written inside its own monitor, published to the plain Edge[] after the
     * unlock. edgeCopy()/decay() take the same monitor, so a timer reader that finds it sees 999/-1, never the 0/0 defaults.
     */
    static RouteMap.Edge newEdge() {
        RouteMap.Edge n = new RouteMap.Edge();
        synchronized (n) { n.ok = 0; n.fail = 0; n.ticks = 0; n.minAgiOk = 999; n.maxAgiFail = -1; }
        return n;
    }

    /** RouteMap.save(): {ok, fail, ticks, minAgiOk, maxAgiFail} copied under the edge's lock (one consistent row). */
    static long[] edgeCopy(RouteMap.Edge x) {
        long[] c;
        synchronized (x) { c = new long[]{x.ok, x.fail, x.ticks, x.minAgiOk, x.maxAgiFail}; }
        edgeRows.incrementAndGet();
        return c;
    }
    @SuppressWarnings("unchecked")
    static org.json.simple.JSONArray edgeRow(RouteMap.Edge x) {
        long[] c = edgeCopy(x);
        org.json.simple.JSONArray v = new org.json.simple.JSONArray(); v.add((int) c[0]); v.add((int) c[1]); v.add(c[2]); v.add((int) c[3]); v.add((int) c[4]);
        return v;
    }

    // ------------------------------------------------------------------ bots.sync.nav (G5.6)

    /** NavPlanner.isToll over one pair of arrays that may come from two graphs: bounded by both, never out of range. */
    static boolean isToll(int[] a, int[] b, int u, int v) {
        int n = Math.min(a.length, b.length);
        if (a.length != b.length && tollShort.incrementAndGet() <= 5) System.out.println("[W57] nav toll arrays mismatched " + a.length + "/" + b.length + " (graph swap)");
        for (int i = 0; i < n; i++) if (a[i] == u && b[i] == v || a[i] == v && b[i] == u) return true;
        return false;
    }

    /** NavPlanner.reachable guarded like plan(): an answer that overlapped a graph swap (gen moved) is false; an exception then is false too. */
    static boolean genGuard(IntSupplier gen, BooleanSupplier body) {
        final int g0 = gen.getAsInt();
        boolean r;
        try { r = body.getAsBoolean(); } catch (RuntimeException e) { if (g0 != gen.getAsInt()) { dropped(); return false; } throw e; }
        if (g0 != gen.getAsInt()) { dropped(); return false; }
        return r;
    }
    static void dropped() { if (reachDropped.incrementAndGet() <= 20) System.out.println("[W57] nav reachable dropped: a graph rebuild overlapped it"); }

    static boolean reachable(core.game.world.map.Location from, core.game.world.map.Location to) {
        return genGuard(() -> NavPlanner.gen, () -> {
            if (!NavPlanner.built || from == null || to == null || from.getZ() != 0 || to.getZ() != 0) return false;
            core.game.world.map.Location[] e = NavPlanner.ends(from, to);
            if (e == null) return false;
            core.game.world.map.Location f = e[0], t = e[1];
            return NavPlanner.corridor(NavPlanner.compAt(f.getX(), f.getY()), NavPlanner.compAt(t.getX(), t.getY())) != null;
        });
    }
}
