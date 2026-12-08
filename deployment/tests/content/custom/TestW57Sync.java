package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.ToLongFunction;

/**
 * w57-threads (the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW57Sync <addons-src>/content/custom
 * Executes W57Sync's helpers with a fake game thread (a single-thread executor named like the Major Update Worker, set as
 * W57Sync.POSTER), compares them with the old code's rules single-threaded, runs small multi-thread stress checks of the
 * swap / snapshot patterns against the old clear()+refill and live-read patterns, and reads the hook lines from the source.
 * Stress results for the OLD patterns are timing-dependent: a zero there is printed as INFO, not FAIL.
 */
public final class TestW57Sync {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW57Sync] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static void info(String what) { System.out.println("[TestW57Sync] INFO " + what); }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static String lineWith(String src, String needle) { for (String l : src.split("\n")) if (l.contains(needle)) return l; return ""; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        boolean anyFlag = Boolean.getBoolean("bots.sync.market") || Boolean.getBoolean("bots.sync.spawn") || Boolean.getBoolean("bots.sync.saves")
                || Boolean.getBoolean("bots.sync.heat") || Boolean.getBoolean("bots.sync.routes") || Boolean.getBoolean("bots.sync.nav") || Boolean.getBoolean("bots.sync.economy");
        check("ANY matches the properties (" + anyFlag + ")", W57Sync.ANY == anyFlag);
        if (!anyFlag) check("flags off: hour line says -------", W57Sync.hourLine().endsWith("flags=-------"));

        ExecutorService game = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "Major Update Worker (test)"); t.setDaemon(true); return t; });
        W57Sync.POSTER = game::execute;

        // ---------------------------------------------------------------- posting
        check("onGameAndWait returns the game-thread value", "Major Update Worker (test)".equals(W57Sync.onGameAndWait(() -> Thread.currentThread().getName(), 2000)));
        W57Sync.POSTER = r -> { }; // dropped: never runs
        long t0 = System.nanoTime();
        check("onGameAndWait: a pulse that never runs -> null", W57Sync.onGameAndWait(() -> "x", 150) == null);
        check("onGameAndWait: gives up near the wait (" + (System.nanoTime() - t0) / 1_000_000 + " ms)", (System.nanoTime() - t0) / 1_000_000 < 1500);
        W57Sync.POSTER = r -> { throw new IllegalStateException("no world"); };
        t0 = System.nanoTime();
        check("onGameAndWait: cannot post -> null at once", W57Sync.onGameAndWait(() -> "x", 5000) == null && (System.nanoTime() - t0) / 1_000_000 < 1000);
        W57Sync.POSTER = game::execute;
        check("onGameAndWait: a throwing read -> null", W57Sync.onGameAndWait(() -> { throw new RuntimeException("boom"); }, 2000) == null);

        // ---------------------------------------------------------------- market (F9)
        int fs = W57Sync.fleetSnap.get();
        int[] fi = W57Sync.fleetIn(() -> new int[]{7, 9});
        check("fleetIn: game-thread read {7,9}", fi[0] == 7 && fi[1] == 9 && W57Sync.fleetSnap.get() == fs + 1);
        W57Sync.POSTER = r -> { throw new IllegalStateException("no world"); };
        int fm = W57Sync.fleetMiss.get();
        fi = W57Sync.fleetIn(() -> new int[]{3, 4});
        check("fleetIn: miss falls back to the live read (as before)", fi[0] == 3 && fi[1] == 4 && W57Sync.fleetMiss.get() == fm + 1);
        check("fleetTotal: miss -> null (econRoundStart(null) = the old live read)", W57Sync.fleetTotal(() -> new long[]{1, 1}) == null);
        W57Sync.POSTER = game::execute;
        long[] ft = W57Sync.fleetTotal(() -> new long[]{123_456L, 80});
        check("fleetTotal: game-thread total", ft != null && ft[0] == 123_456L && ft[1] == 80);

        // clerk wallets: the old coinsOf rule vs the snapshot rule
        Map<String, Long> live = new HashMap<>(); live.put("alice", 50_000L); live.put("bob", 200L); live.put("carl", 9L);
        AtomicInteger liveReads = new AtomicInteger();
        ToLongFunction<String> liveF = n -> { liveReads.incrementAndGet(); return live.getOrDefault(n.toLowerCase(), 0L); };
        Map<String, Long> wOld = new HashMap<>(), wNew = new HashMap<>(), wMiss = new HashMap<>();
        ToLongFunction<String> oldF = n -> wOld.computeIfAbsent(n.toLowerCase(java.util.Locale.ROOT), k -> liveF.applyAsLong(n)); // Ledger.java:493 as it was
        Map<String, Long> snap = new HashMap<>(); snap.put("alice", 50_000L); snap.put("bob", 200L); // carl logged in after the snapshot
        ToLongFunction<String> newF = W57Sync.coinsOf(wNew, snap, liveF);
        boolean same = true;
        for (String n : new String[]{"Alice", "alice", "BOB", "carl", "nobody", "Carl"}) same &= oldF.applyAsLong(n) == newF.applyAsLong(n);
        check("coinsOf: snapshot rule = old rule when the wallets did not move", same);
        check("coinsOf: memo per lower-case name (same keys as before)", wOld.keySet().equals(wNew.keySet()));
        liveReads.set(0);
        ToLongFunction<String> missF = W57Sync.coinsOf(wMiss, null, liveF);
        check("coinsOf: no snapshot -> the live read, memoised", missF.applyAsLong("Alice") == 50_000L && missF.applyAsLong("alice") == 50_000L && liveReads.get() == 1);

        // torn read: Wallet.give takes the stack out, then puts total back (Ledger.java:777-778), on the game thread
        final AtomicLong wallet = new AtomicLong(50_000L);
        final AtomicBoolean stop = new AtomicBoolean();
        Thread giver = new Thread(() -> { while (!stop.get()) { try { game.submit(() -> { long cur = wallet.get(); wallet.set(0); for (int i = 0; i < 200; i++) Thread.onSpinWait(); wallet.set(cur); }).get(); } catch (Exception e) { return; } } });
        giver.setDaemon(true); giver.start();
        int liveZero = 0, snapZero = 0, snaps = 0;
        long end = System.currentTimeMillis() + 600;
        while (System.currentTimeMillis() < end) {
            for (int i = 0; i < 2000; i++) if (wallet.get() == 0) liveZero++; // the timer's live read (old)
            Long s = W57Sync.onGameAndWait(wallet::get, 2000); snaps++;           // the game-thread read (new)
            if (s == null || s == 0) snapZero++;
        }
        stop.set(true); giver.join(2000);
        check("torn wallet: game-thread reads never see the 0 between remove and add (" + snaps + " reads)", snapZero == 0 && snaps > 10);
        if (liveZero > 0) check("torn wallet: the old live read did see 0 gp " + liveZero + " times (the F9 race, reproduced)", true);
        else info("torn wallet: the old live read saw no 0 this run (timing)");

        // ---------------------------------------------------------------- spawn (G5.1)
        List<Runnable> posted = new ArrayList<>();
        W57Sync.POSTER = posted::add;
        AtomicInteger spawned = new AtomicInteger();
        W57Sync.spawnOnGame(spawned::incrementAndGet);
        check("spawn: posted, not run on the timer thread", posted.size() == 1 && spawned.get() == 0);
        posted.get(0).run();
        check("spawn: runs when the pulse runs", spawned.get() == 1);
        W57Sync.spawnRun(() -> { throw new RuntimeException("bad bot"); });
        check("spawn: a failing spawn is caught (as before)", true);
        W57Sync.POSTER = r -> { throw new IllegalStateException("no world"); };
        W57Sync.spawnOnGame(spawned::incrementAndGet);
        check("spawn: no world -> runs here (as before)", spawned.get() == 2);

        // ---------------------------------------------------------------- saves (G5.2): BUILD on the game thread, WRITE on the writer
        W57Sync.POSTER = game::execute;
        final String callerName = Thread.currentThread().getName();
        final Map<String, String> buildOn = new ConcurrentHashMap<>(), writeOn = new ConcurrentHashMap<>();
        java.util.concurrent.CountDownLatch wrote2 = new java.util.concurrent.CountDownLatch(2);
        int sr = W57Sync.savesRun.get(), sw0 = W57Sync.saveWrites.get();
        W57Sync.saves(new String[]{"a", "b"},
                () -> { buildOn.put("a", Thread.currentThread().getName()); return () -> { writeOn.put("a", Thread.currentThread().getName()); wrote2.countDown(); }; },
                () -> { buildOn.put("b", Thread.currentThread().getName()); return () -> { writeOn.put("b", Thread.currentThread().getName()); wrote2.countDown(); }; });
        wrote2.await(3, TimeUnit.SECONDS); Thread.sleep(50);
        check("saves: both built on the game thread", "Major Update Worker (test)".equals(buildOn.get("a")) && "Major Update Worker (test)".equals(buildOn.get("b")) && W57Sync.savesRun.get() == sr + 1);
        check("saves: both written on the writer thread (" + writeOn + ")", "w57-save-writer".equals(writeOn.get("a")) && "w57-save-writer".equals(writeOn.get("b")) && W57Sync.saveWrites.get() == sw0 + 2);
        check("saves: no build and no I/O on the caller or the game thread", !buildOn.containsValue(callerName) && !writeOn.containsValue(callerName) && !writeOn.containsValue("Major Update Worker (test)"));
        final AtomicInteger later = new AtomicInteger();
        java.util.concurrent.CountDownLatch wroteB = new java.util.concurrent.CountDownLatch(1);
        W57Sync.saves(new String[]{"a", "b"}, () -> { throw new RuntimeException("bad bank"); }, () -> () -> { later.incrementAndGet(); wroteB.countDown(); });
        wroteB.await(2, TimeUnit.SECONDS); Thread.sleep(50);
        check("saves: a failing build is caught, the other save still written", W57Sync.savesRun.get() == sr + 2 && later.get() == 1);
        int sw1 = W57Sync.saveWrites.get();
        W57Sync.saves(new String[]{"a"}, () -> null); Thread.sleep(150);
        check("saves: nothing to save -> nothing written", W57Sync.savesRun.get() == sr + 3 && W57Sync.saveWrites.get() == sw1);
        int sf = W57Sync.saveFailed.get();
        java.util.concurrent.CountDownLatch failed = new java.util.concurrent.CountDownLatch(1);
        W57Sync.queueWrite("a", () -> { failed.countDown(); throw new RuntimeException("disk full"); }); failed.await(2, TimeUnit.SECONDS); Thread.sleep(50);
        check("saves: a failing write is caught and counted", W57Sync.saveFailed.get() == sf + 1);

        // coalescing: while C1 is writing, C2..C4 arrive; only C4 (the newest) is written after it
        final List<String> cw = java.util.Collections.synchronizedList(new ArrayList<>());
        java.util.concurrent.CountDownLatch inC = new java.util.concurrent.CountDownLatch(1), relC = new java.util.concurrent.CountDownLatch(1), doneC = new java.util.concurrent.CountDownLatch(1);
        W57Sync.queueWrite("c", () -> { inC.countDown(); try { relC.await(2, TimeUnit.SECONDS); } catch (InterruptedException e) { } cw.add("C1"); });
        inC.await(2, TimeUnit.SECONDS);
        int co = W57Sync.saveCoalesced.get();
        W57Sync.queueWrite("c", () -> cw.add("C2")); W57Sync.queueWrite("c", () -> cw.add("C3")); W57Sync.queueWrite("c", () -> { cw.add("C4"); doneC.countDown(); });
        relC.countDown(); doneC.await(2, TimeUnit.SECONDS); Thread.sleep(50);
        check("saves: coalescing keeps the newest (" + cw + ")", cw.equals(java.util.Arrays.asList("C1", "C4")) && W57Sync.saveCoalesced.get() == co + 2);

        // never two writes of one file at once: 4 threads x 200 queued writes
        final AtomicInteger inFlight = new AtomicInteger(), maxIn = new AtomicInteger();
        ExecutorService qs = Executors.newFixedThreadPool(4);
        for (int t = 0; t < 4; t++) qs.execute(() -> { for (int i = 0; i < 200; i++) W57Sync.queueWrite("o", () -> { maxIn.accumulateAndGet(inFlight.incrementAndGet(), Math::max); Thread.yield(); inFlight.decrementAndGet(); }); });
        qs.shutdown(); qs.awaitTermination(5, TimeUnit.SECONDS);
        java.util.concurrent.CountDownLatch lastO = new java.util.concurrent.CountDownLatch(1);
        W57Sync.queueWrite("o", lastO::countDown);
        check("saves: never two writes of one file at once (max in flight " + maxIn + "), the last queued is written", maxIn.get() == 1 && lastO.await(3, TimeUnit.SECONDS));

        // bytes: a snapshot built now and written later (the live bank changed in between) == the old serializer's bytes at build time
        final List<int[]> liveBank = new ArrayList<>(); liveBank.add(new int[]{995, 12345}); liveBank.add(new int[]{1511, 27});
        java.util.function.Supplier<org.json.simple.JSONArray> build = () -> { // the shape of Artisans.buildSave
            org.json.simple.JSONArray arr = new org.json.simple.JSONArray(); org.json.simple.JSONObject j = new org.json.simple.JSONObject();
            j.put("name", "Smith \"Ada\""); j.put("trade", "SMITHING");
            org.json.simple.JSONArray bank = new org.json.simple.JSONArray();
            for (int[] it : liveBank) { org.json.simple.JSONArray e = new org.json.simple.JSONArray(); e.add(it[0]); e.add(it[1]); bank.add(e); }
            j.put("bank", bank); j.put("xp", Math.floor(1234.56 * 10) / 10.0); arr.add(j); return arr; };
        java.io.File tdir = Files.createTempDirectory("w57f").toFile(), fOld = new java.io.File(tdir, "old.json"), fNew = new java.io.File(tdir, "new.json");
        Ledger.writeAtomic(fOld, build.get().toJSONString()); // the old saveAll: build + serialise + write in one go
        java.util.concurrent.CountDownLatch inB = new java.util.concurrent.CountDownLatch(1), relB = new java.util.concurrent.CountDownLatch(1), doneB = new java.util.concurrent.CountDownLatch(1);
        W57Sync.queueWrite("hold", () -> { inB.countDown(); try { relB.await(2, TimeUnit.SECONDS); } catch (InterruptedException e) { } });
        inB.await(2, TimeUnit.SECONDS);
        final org.json.simple.JSONArray snapB = build.get(); // BUILD now
        W57Sync.queueWrite("bytes", () -> { try { Ledger.writeAtomic(fNew, snapB.toJSONString()); } catch (java.io.IOException e) { throw new RuntimeException(e); } doneB.countDown(); });
        liveBank.get(0)[1] = 1; liveBank.add(new int[]{4151, 1}); // the live bank changes before the WRITE
        relB.countDown(); doneB.await(3, TimeUnit.SECONDS);
        check("saves: written bytes == the old serializer's bytes for the same data", java.util.Arrays.equals(Files.readAllBytes(fOld.toPath()), Files.readAllBytes(fNew.toPath())));
        fOld.delete(); fNew.delete(); tdir.delete();

        // ---------------------------------------------------------------- economy (G5.3): BUILD on the game thread, WRITE on the writer
        // a fake data source with the shape of Economy.buildEconomy (ledger totals, per-bot rows, money, deaths), fixed clock
        final Map<String, Long> liveCoins = new java.util.TreeMap<>(); liveCoins.put("Ada", 12_345L); liveCoins.put("Bo \"B\"", 999L); liveCoins.put("Cy", 250_000L);
        final List<String[]> liveDeaths = new ArrayList<>(); liveDeaths.add(new String[]{"Ada", "a goblin", "1700000000000"});
        final long[] liveLedger = {41, 7_000_000L};
        final Map<String, String> ebuildOn = new ConcurrentHashMap<>();
        java.util.function.Supplier<org.json.simple.JSONObject> ebuild = () -> {
            ebuildOn.put("t", Thread.currentThread().getName());
            org.json.simple.JSONObject root = new org.json.simple.JSONObject(); root.put("updated", "2026-11-27T12:00:00Z");
            org.json.simple.JSONObject ledger = new org.json.simple.JSONObject(); ledger.put("lots", (int) liveLedger[0]); ledger.put("earned", liveLedger[1]); root.put("ledger", ledger);
            org.json.simple.JSONArray bots = new org.json.simple.JSONArray(); long online = 0; int[] wealth = new int[4];
            for (Map.Entry<String, Long> e : liveCoins.entrySet()) { long c = e.getValue(); online += c; wealth[c < 1_000 ? 0 : c < 10_000 ? 1 : c < 100_000 ? 2 : 3]++;
                org.json.simple.JSONObject j = new org.json.simple.JSONObject(); j.put("name", e.getKey()); j.put("coins", c); j.put("high", c > 100_000); bots.add(j); }
            org.json.simple.JSONObject money = new org.json.simple.JSONObject(); money.put("bots_online", online); root.put("money", money);
            org.json.simple.JSONObject w = new org.json.simple.JSONObject(); w.put("under_1k", wealth[0]); w.put("over_100k", wealth[3]); root.put("wealth", w);
            root.put("bots", bots);
            org.json.simple.JSONArray deaths = new org.json.simple.JSONArray();
            for (String[] d : liveDeaths) { org.json.simple.JSONArray row = new org.json.simple.JSONArray(); row.add(d[0]); row.add(d[1]); row.add(Long.parseLong(d[2])); deaths.add(row); }
            root.put("deaths", deaths); return root; };
        java.io.File edir = Files.createTempDirectory("w57g").toFile(), eOld = new java.io.File(edir, "old.json"), eNew = new java.io.File(edir, "new.json");
        Ledger.writeAtomic(eOld, ebuild.get().toJSONString()); // the old write(): build + serialise + write in one go, same data
        ebuildOn.clear();
        final Map<String, String> ewriteOn = new ConcurrentHashMap<>();
        java.util.concurrent.CountDownLatch inE = new java.util.concurrent.CountDownLatch(1), relE = new java.util.concurrent.CountDownLatch(1), builtE = new java.util.concurrent.CountDownLatch(1), doneE = new java.util.concurrent.CountDownLatch(1);
        W57Sync.queueWrite("hold", () -> { inE.countDown(); try { relE.await(3, TimeUnit.SECONDS); } catch (InterruptedException e) { } }); // the writer is busy
        inE.await(2, TimeUnit.SECONDS);
        int eb = W57Sync.econBuilt.get(), ew = W57Sync.saveWrites.get();
        W57Sync.economy(() -> { org.json.simple.JSONObject r = ebuild.get(); builtE.countDown();
            return () -> { ewriteOn.put("t", Thread.currentThread().getName()); try { Ledger.writeAtomic(eNew, r.toJSONString()); } catch (java.io.IOException e) { throw new RuntimeException(e); } doneE.countDown(); }; });
        final boolean callerIo = eNew.exists(); // economy() returned: nothing written on the caller
        builtE.await(2, TimeUnit.SECONDS); Thread.sleep(50);
        liveCoins.put("Ada", 1L); liveCoins.put("Dee", 5L); liveDeaths.clear(); liveLedger[0] = 0; // the live state changes after the BUILD, before the WRITE
        relE.countDown(); doneE.await(3, TimeUnit.SECONDS); Thread.sleep(50);
        check("economy: built on the game thread (" + ebuildOn + ")", "Major Update Worker (test)".equals(ebuildOn.get("t")) && W57Sync.econBuilt.get() == eb + 1);
        check("economy: written on the writer thread (" + ewriteOn + ")", "w57-save-writer".equals(ewriteOn.get("t")) && W57Sync.saveWrites.get() >= ew + 2);
        check("economy: no build and no I/O on the caller thread", !callerIo && !callerName.equals(ebuildOn.get("t")) && !callerName.equals(ewriteOn.get("t")));
        check("economy: snapshot bytes == the old write()'s bytes for the same data", java.util.Arrays.equals(Files.readAllBytes(eOld.toPath()), Files.readAllBytes(eNew.toPath())));
        eOld.delete(); eNew.delete(); edir.delete();
        // coalescing: the writer is busy while E1..E3 are built; only E3 (the newest) is written
        final List<String> ec = java.util.Collections.synchronizedList(new ArrayList<>());
        java.util.concurrent.CountDownLatch inE2 = new java.util.concurrent.CountDownLatch(1), relE2 = new java.util.concurrent.CountDownLatch(1), doneE2 = new java.util.concurrent.CountDownLatch(1);
        W57Sync.queueWrite("hold", () -> { inE2.countDown(); try { relE2.await(3, TimeUnit.SECONDS); } catch (InterruptedException e) { } });
        inE2.await(2, TimeUnit.SECONDS);
        int eco = W57Sync.saveCoalesced.get();
        W57Sync.economy(() -> () -> ec.add("E1")); W57Sync.economy(() -> () -> ec.add("E2")); W57Sync.economy(() -> () -> { ec.add("E3"); doneE2.countDown(); });
        Thread.sleep(150); relE2.countDown(); doneE2.await(3, TimeUnit.SECONDS); Thread.sleep(50);
        check("economy: coalescing writes only the newest (" + ec + ")", ec.equals(java.util.Collections.singletonList("E3")) && W57Sync.saveCoalesced.get() == eco + 2);
        int ef = W57Sync.econFailed.get(), eb2 = W57Sync.econBuilt.get(), ew2 = W57Sync.saveWrites.get();
        W57Sync.economy(() -> { throw new RuntimeException("bad brain"); }); Thread.sleep(150);
        check("economy: a failing build is caught and counted, nothing written", W57Sync.econFailed.get() == ef + 1 && W57Sync.econBuilt.get() == eb2 && W57Sync.saveWrites.get() == ew2);
        W57Sync.POSTER = r -> { throw new IllegalStateException("no world"); };
        final Map<String, String> noWorld = new ConcurrentHashMap<>(); java.util.concurrent.CountDownLatch nw = new java.util.concurrent.CountDownLatch(1);
        W57Sync.economy(() -> { noWorld.put("b", Thread.currentThread().getName()); return () -> { noWorld.put("w", Thread.currentThread().getName()); nw.countDown(); }; });
        nw.await(2, TimeUnit.SECONDS);
        check("economy: no world -> built on the caller, still written on the writer (" + noWorld + ")", callerName.equals(noWorld.get("b")) && "w57-save-writer".equals(noWorld.get("w")));
        W57Sync.POSTER = game::execute;

        // shutdown: closeSaves waits out the write in progress, drops the stale pending one, then the final save runs synchronously
        final List<String> sh = java.util.Collections.synchronizedList(new ArrayList<>());
        java.util.concurrent.CountDownLatch inS = new java.util.concurrent.CountDownLatch(1), relS = new java.util.concurrent.CountDownLatch(1);
        W57Sync.queueWrite("s", () -> { inS.countDown(); try { relS.await(3, TimeUnit.SECONDS); } catch (InterruptedException e) { } sh.add("S1"); });
        inS.await(2, TimeUnit.SECONDS);
        W57Sync.queueWrite("s", () -> sh.add("S2-stale"));
        final AtomicBoolean closedNow = new AtomicBoolean();
        Thread closer = new Thread(() -> { W57Sync.closeSaves(); closedNow.set(true); sh.add("FINAL@" + Thread.currentThread().getName()); }, "shutdown-test");
        closer.start(); Thread.sleep(200);
        check("shutdown: closeSaves waits for the write in progress", !closedNow.get());
        relS.countDown(); closer.join(3000); Thread.sleep(100);
        check("shutdown: in-flight write kept, stale pending dropped, final save synchronous and last (" + sh + ")", sh.equals(java.util.Arrays.asList("S1", "FINAL@shutdown-test")));
        W57Sync.queueWrite("s", () -> sh.add("late")); Thread.sleep(100);
        check("shutdown: nothing is queued after close", sh.size() == 2);

        // ---------------------------------------------------------------- heat (G5.4)
        Map<Integer, Integer> old = new HashMap<>(), fresh = new HashMap<>();
        for (int i = 0; i < 50; i++) old.put(i, i);
        for (int i = 25; i < 80; i++) fresh.put(i, i * 2);
        Map<Integer, Integer> a = new ConcurrentHashMap<>(old), b = new ConcurrentHashMap<>(old);
        a.clear(); a.putAll(fresh);                  // Heat.java:56 as it was
        int[] r = W57Sync.replaceInPlace(b, fresh);   // the new update
        check("heat: replaceInPlace leaves the same map as clear()+putAll", a.equals(b) && b.equals(fresh));
        check("heat: counts +30 -25 =25", r[0] == 30 && r[1] == 25 && r[2] == 25);
        check("heat: fresh empty -> empty", W57Sync.replaceInPlace(new ConcurrentHashMap<>(old), new HashMap<Integer, Integer>())[1] == 50);

        // stress 1: a key in both old and new must never read null (ConcurrentHashMap, as DANGER is)
        int[] missOld = stressMissing(false), missNew = stressMissing(true);
        check("heat stress: replaceInPlace -> a kept key never missing (" + missNew[1] + " reads)", missNew[0] == 0 && missNew[1] > 0);
        if (missOld[0] > 0) check("heat stress: clear()+putAll -> kept key missing " + missOld[0] + " times (the G5 window, reproduced)", true);
        else info("heat stress: clear()+putAll showed no missing read this run (timing)");

        // stress 2: a plain map rebuilt by clear()+refill while another thread iterates -> CME; build fresh + volatile swap -> none
        int[] cmeOld = stressIterate(false), cmeNew = stressIterate(true);
        check("swap stress: fresh map + volatile swap -> 0 CME over " + cmeNew[1] + " iterations", cmeNew[0] == 0 && cmeNew[1] > 0);
        if (cmeOld[0] > 0) check("swap stress: clear()+refill of a HashMap -> " + cmeOld[0] + " CME (the old pattern)", true);
        else info("swap stress: clear()+refill threw no CME this run (timing)");
        Map<Integer, Integer> fr = W57Sync.frozen(fresh);
        boolean ro = false; try { fr.put(1, 1); } catch (UnsupportedOperationException e) { ro = true; }
        check("frozen: a copy that cannot change", ro && fr.equals(fresh));

        // ---------------------------------------------------------------- routes (G5.5)
        Map<Integer, RouteMap.Edge[]> e1 = edges(), e2 = edges();
        for (boolean walls : new boolean[]{false, true}) {
            for (RouteMap.Edge[] es : e1.values()) for (RouteMap.Edge e : es) if (e != null && e.ok == 0 && e.fail > 0 && (e.fail < 10 || walls)) synchronized (e) { e.fail--; } // RouteMap.java:499 as it was
            W57Sync.decay(e2, walls);
        }
        boolean eq = true;
        for (Integer k : e1.keySet()) for (int i = 0; i < 8; i++) { RouteMap.Edge x = e1.get(k)[i], y = e2.get(k)[i]; eq &= x == null ? y == null : y != null && x.ok == y.ok && x.fail == y.fail; }
        check("routes: decay under the lock = the old rule (walls off, then on)", eq);
        RouteMap.Edge ed = new RouteMap.Edge(); ed.ok = 3; ed.fail = 1; ed.ticks = 77; ed.minAgiOk = 12;
        String row = java.util.Arrays.toString(W57Sync.edgeCopy(ed)).replace(" ", "");
        check("routes: edgeCopy = [3,1,77,12,-1] (the old row order)", row.equals("[3,1,77,12,-1]"));
        { RouteMap.Edge ne = W57Sync.newEdge(); check("routes: newEdge = a new Edge (0,0,0,999,-1)", ne.ok == 0 && ne.fail == 0 && ne.ticks == 0 && ne.minAgiOk == 999 && ne.maxAgiFail == -1); }
        { // review: publication stress - a game-like writer fills fresh Edge[] slots with newEdge(), a timer-like reader copies whatever it finds
            final RouteMap.Edge[][] slots = new RouteMap.Edge[64][]; final AtomicBoolean done = new AtomicBoolean(); final long[] bad = {0}, seen = {0};
            Thread rd = new Thread(() -> { while (!done.get()) for (RouteMap.Edge[] es : slots) { if (es == null) continue; for (RouteMap.Edge x : es) { if (x == null) continue; long[] c = W57Sync.edgeCopy(x); seen[0]++; if (c[3] != 999 || c[4] != -1) bad[0]++; } } });
            rd.start();
            for (int round = 0; round < 3000; round++) { RouteMap.Edge[] es = new RouteMap.Edge[8]; slots[round % 64] = es; for (int d = 0; d < 8; d++) es[d] = W57Sync.newEdge(); }
            done.set(true); rd.join();
            check("routes stress: a published newEdge never reads 0/0 gates (" + seen[0] + " reads)", bad[0] == 0);
        }
        check("routes: a new edge saves 999/-1", java.util.Arrays.toString(W57Sync.edgeCopy(new RouteMap.Edge())).replace(" ", "").equals("[0,0,0,999,-1]"));

        // ---------------------------------------------------------------- nav (G5.6)
        int[] ta = {1, 2, 3}, tb = {4, 5, 6};
        boolean tollSame = true;
        for (int u = 0; u < 8; u++) for (int v = 0; v < 8; v++) tollSame &= oldToll(ta, tb, u, v) == W57Sync.isToll(ta, tb, u, v);
        check("nav: isToll = the old loop for matched arrays", tollSame);
        boolean threw = false; try { oldToll(new int[]{1, 2, 3}, new int[]{4}, 2, 9); } catch (ArrayIndexOutOfBoundsException x) { threw = true; }
        check("nav: the old loop throws on a new tollA with an old tollB", threw);
        check("nav: isToll bounded by both arrays (no throw, pair 1-4 found)", !W57Sync.isToll(new int[]{1, 2, 3}, new int[]{4}, 2, 9) && W57Sync.isToll(new int[]{1, 2, 3}, new int[]{4}, 4, 1));
        final int[] gen = {5};
        check("nav: genGuard passes the answer through", W57Sync.genGuard(() -> gen[0], () -> true) && !W57Sync.genGuard(() -> gen[0], () -> false));
        check("nav: genGuard drops an answer that overlapped a swap", !W57Sync.genGuard(() -> gen[0], () -> { gen[0]++; return true; }));
        check("nav: genGuard drops an exception that overlapped a swap", !W57Sync.genGuard(() -> gen[0], () -> { gen[0]++; throw new ArrayIndexOutOfBoundsException(); }));
        boolean re = false; try { W57Sync.genGuard(() -> gen[0], () -> { throw new IllegalStateException(); }); } catch (IllegalStateException x) { re = true; }
        check("nav: genGuard rethrows when no swap happened (as plan())", re);

        // ---------------------------------------------------------------- hook lines (source)
        String pwa = read(dir, "PrivateWorldAddons.java"), heat = read(dir, "Heat.java"), rm = read(dir, "RouteMap.java"), np = read(dir, "NavPlanner.java"),
                mb = read(dir, "MarketBrain.java"), led = read(dir, "Ledger.java"), art = read(dir, "Artisans.java");
        check("hook: spawn guarded, old run kept", lineWith(pwa, "W57Sync").contains("if (W57Sync.SPAWN) { W57Sync.spawnOnGame(spawn); return; }") && pwa.contains("                try {\n                    spawn.run();"));
        check("hook: heat else = old clear+putAll", lineWith(heat, "W57Sync").contains("if (W57Sync.HEAT) W57Sync.heat(DANGER, d); else { DANGER.clear(); DANGER.putAll(d); }"));
        check("hook: edge() newEdge line guarded, old line kept below it", lineWith(rm, "W57Sync.newEdge").contains("if (W57Sync.ROUTES && es[dir] == null && make) es[dir] = W57Sync.newEdge();") && rm.contains("if (es[dir] == null && make) es[dir] = new Edge();"));
        check("hook: decay else = old loop", lineWith(rm, "W57Sync.decay").contains("if (W57Sync.ROUTES) W57Sync.decay(EDGES, walls); else for (Edge[] es : EDGES.values()) for (Edge e : es) if (e != null && e.ok == 0 && e.fail > 0 && (e.fail < 10 || walls)) synchronized (e) { e.fail--; }"));
        check("hook: save row guarded, old row kept", lineWith(rm, "W57Sync.edgeRow").contains("if (W57Sync.ROUTES) { arr.add(W57Sync.edgeRow(x)); continue; } JSONArray v = new JSONArray(); v.add(x.ok);"));
        check("hook: isToll + reachable guarded", lineWith(np, "W57Sync.isToll").contains("if (W57Sync.NAV) return") && lineWith(np, "W57Sync.reachable").contains("if (W57Sync.NAV) return"));
        check("hook: fleetIn guarded", lineWith(mb, "W57Sync.fleetIn").contains("W57Sync.MARKET ? W57Sync.fleetIn() : CoinWatch.fleetIn()"));
        check("hook: econRoundStart guarded", lineWith(mb, "W57Sync.fleetTotal").contains("if (W57Sync.MARKET) Ledger.econRoundStart(W57Sync.fleetTotal()); else Ledger.econRoundStart();"));
        check("hook: clerk coinsOf guarded, old lambda kept", lineWith(led, "W57Sync.coinsOf").contains("W57Sync.MARKET ? W57Sync.coinsOf(wealth) : n -> wealth.computeIfAbsent(n.toLowerCase(Locale.ROOT), k -> Wallet.coinsOf(n));"));
        check("hook: saves guarded, old saves kept", lineWith(art, "W57Sync.saves").contains("if (W57Sync.SAVES) { W57Sync.saves(); return; } try { saveAll(); ServiceBots.saveAll(); }"));
        String sb = read(dir, "ServiceBots.java"), sa = read(dir, "SmartAdventurers.java");
        check("hook: Artisans.saveAll = buildSave then writeSave", art.contains("    static synchronized void saveAll() {\n        org.json.simple.JSONArray arr = buildSave();") && art.contains("        if (arr == null) return;\n        writeSave(arr);\n    }"));
        check("hook: ServiceBots.saveAll = buildSave then writeSave", sb.contains("    static synchronized void saveAll() {\n        JSONObject d = buildSave();") && sb.contains("        if (d == null) return;\n        writeSave(d);\n    }"));
        check("hook: shutdown closeSaves guarded, just before the old synchronous saves", sa.contains("        if (W57Sync.SAVES) W57Sync.closeSaves();") && sa.contains("W57Sync.closeSaves(); // w57: no queued save may land after the synchronous final saves below\n        try { Artisans.saveAll(); }"));

        String eco2 = read(dir, "Economy.java");
        check("hook: Economy timer guarded, old write() kept", lineWith(eco2, "W57Sync.economy").contains("return; } /* w64 D2: flag on, the ledger is saved before the build is posted, so the game-thread build never waits on the fsync of this save */ try { write(); } catch (Throwable t) { System.out.println(\"[Economy] snapshot failed: \" + t); } try { Ledger.save(); }") && lineWith(eco2, "W57Sync.economy").contains("{ if (W57Sync.ECONOMY) { try { Ledger.save(); } catch (Throwable t) { System.out.println(\"[Economy] ledger save: \" + t); } try { W57Sync.economy(); }"));
        check("hook: Economy.write = buildEconomy then writeEconomy", eco2.contains("    static synchronized void write() { writeEconomy(buildEconomy()); }") && eco2.contains("        if (hubs != null) root.put(\"hubs\", hubs);\n        return root;\n    }"));

        // w64 follow-ups (D3 wording, D4 clerk online set from the snapshot, D5 stall warning)
        String w57 = read(dir, "W57Sync.java");
        check("w64 D3: a closed economy write is reported as dropped at shutdown", w57.contains("(\"economy\".equals(key) ? \"dropped at shutdown\" : \"the shutdown save writes it\")"));
        check("w64 D4: clerk online lookup guarded, old lookup kept", lineWith(led, "W57Sync.clerkOnline").contains("TEST_ONLINE != null ? TEST_ONLINE.contains(k) : W57Sync.MARKET ? W57Sync.clerkOnline(k, n) : Wallet.findOnline(n) != null);"));
        W57Sync.clerkSnap = java.util.Map.of("w64on", 5L);
        check("w64 D4: online = in the round snapshot", W57Sync.clerkOnline("w64on", "W64on") && !W57Sync.clerkOnline("w64off", "W64off"));
        W57Sync.coinsOf(new java.util.HashMap<>(), null, n -> 0L);
        W57Sync.clerkSnap = null;
        check("w64 D4: snapshot missed -> the live lookup (nobody online here)", !W57Sync.clerkOnline("w64on", "W64on"));
        W57Sync.stallSeen = -1; W57Sync.stallPeriods = 0;
        boolean s1 = W57Sync.savesStall(0), s2 = W57Sync.savesStall(1), s3 = W57Sync.savesStall(1), s4 = W57Sync.savesStall(1), s5 = W57Sync.savesStall(1), s6 = W57Sync.savesStall(2), s7 = W57Sync.savesStall(2), s8 = W57Sync.savesStall(2);
        check("w64 D5: stall warned once after two periods without a build, re-armed when builds resume", !s1 && !s2 && !s3 && s4 && !s5 && !s6 && !s7 && s8);

        game.shutdownNow();
        System.out.println("[TestW57Sync] " + pass + " pass, " + fail + " fail");
        if (fail > 0) { System.out.println("FAIL"); System.exit(1); }
        System.exit(0);
    }

    static boolean oldToll(int[] a, int[] b, int u, int v) { for (int i = 0; i < a.length; i++) if (a[i] == u && b[i] == v || a[i] == v && b[i] == u) return true; return false; } // NavPlanner.isToll as it was

    static Map<Integer, RouteMap.Edge[]> edges() {
        Map<Integer, RouteMap.Edge[]> m = new HashMap<>();
        java.util.Random rnd = new java.util.Random(57);
        for (int c = 0; c < 40; c++) {
            RouteMap.Edge[] es = new RouteMap.Edge[8];
            for (int i = 0; i < 8; i++) if (rnd.nextInt(3) > 0) { RouteMap.Edge e = new RouteMap.Edge(); e.ok = rnd.nextInt(3) == 0 ? rnd.nextInt(4) : 0; e.fail = rnd.nextInt(14); es[i] = e; }
            m.put(c, es);
        }
        return m;
    }

    /** {missing reads of a key in both maps, reads}: one thread rebuilds (old: clear+putAll; new: replaceInPlace), one reads key 10. */
    static int[] stressMissing(boolean neu) throws InterruptedException {
        final Map<Integer, Integer> m = new ConcurrentHashMap<>();
        final Map<Integer, Integer> f1 = new HashMap<>(), f2 = new HashMap<>();
        for (int i = 0; i < 400; i++) { f1.put(i, 1); f2.put(i + 5, 2); }
        m.putAll(f1);
        final AtomicBoolean stop = new AtomicBoolean();
        Thread w = new Thread(() -> { boolean t = false; while (!stop.get()) { Map<Integer, Integer> f = (t = !t) ? f2 : f1; if (neu) W57Sync.replaceInPlace(m, f); else { m.clear(); m.putAll(f); } } });
        w.setDaemon(true); w.start();
        int miss = 0, reads = 0; long end = System.currentTimeMillis() + 400;
        while (System.currentTimeMillis() < end) for (int i = 0; i < 1000; i++) { reads++; if (m.get(10) == null) miss++; }
        stop.set(true); w.join(2000);
        return new int[]{miss, reads};
    }

    static volatile Map<Integer, Integer> SWAPPED;

    /** {CMEs, iterations}: one thread rebuilds a plain map (old: clear+refill in place; new: build fresh, publish by volatile write), one iterates. */
    static int[] stressIterate(boolean neu) throws InterruptedException {
        final Map<Integer, Integer> plain = new HashMap<>();
        for (int i = 0; i < 300; i++) plain.put(i, i);
        SWAPPED = W57Sync.frozen(plain);
        final AtomicBoolean stop = new AtomicBoolean();
        Thread w = new Thread(() -> { int g = 0; while (!stop.get()) { g++; Map<Integer, Integer> f = new HashMap<>(); for (int i = 0; i < 300; i++) f.put(i + (g & 1), i); if (neu) SWAPPED = W57Sync.frozen(f); else { plain.clear(); plain.putAll(f); } } });
        w.setDaemon(true); w.start();
        int cme = 0, it = 0; long end = System.currentTimeMillis() + 400;
        while (System.currentTimeMillis() < end) {
            it++;
            try { long s = 0; for (Map.Entry<Integer, Integer> e : (neu ? SWAPPED : plain).entrySet()) s += e.getKey(); if (s < 0) System.out.print(""); }
            catch (ConcurrentModificationException e) { cme++; }
            catch (RuntimeException e) { if (!neu) cme++; else throw e; } // the old pattern can also NPE inside HashMap's iterator
        }
        stop.set(true); w.join(2000);
        return new int[]{cme, it};
    }
}
