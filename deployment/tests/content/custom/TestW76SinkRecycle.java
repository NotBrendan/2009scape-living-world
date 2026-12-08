package content.custom;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * w76 (the test notes): -Dclerk.sinkRecycle (default off). The world-stock gp bots paid to nobody since the last clerk
 * round (Ledger.worldSinkGp, w74) raises the round's clerk budget and the day cap by that much, capped by -Dclerk.sinkRecycle.cap and,
 * with clerk.bandBudget, never past the band middle. Plain java, no world: the REAL Ledger.clerkRound against a small fake ledger
 * (the TestEcon1 seams), run on a thread named MarketBrain.
 *   java -cp "out;server.jar" content.custom.TestW76SinkRecycle [addons custom dir]
 */
public final class TestW76SinkRecycle {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW76SinkRecycle] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static void eq(String what, long got, long want) { check(what + " = " + want + (got == want ? "" : " (got " + got + ")"), got == want); }

    public static void main(String[] a) throws Exception {
        try { pure(a.length > 0 ? a[0] : "deployment/addons-src/content/custom"); } catch (Throwable ex) { fail++; System.out.println("[TestW76SinkRecycle] FAIL error " + ex); }
        Thread th = new Thread(() -> { try { wired(); } catch (Throwable ex) { fail++; System.out.println("[TestW76SinkRecycle] FAIL error wired " + ex); ex.printStackTrace(System.out); } }, "MarketBrain");
        th.start(); th.join();
        System.out.println("[TestW76SinkRecycle] DONE " + pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }

    static void pure(String dir) throws Exception {
        String prop = System.getProperty("clerk.sinkRecycle");
        check("flag follows its property, default off (property " + prop + ")", Ledger.SINK_RECYCLE == "true".equalsIgnoreCase(prop));
        if (System.getProperty("clerk.sinkRecycle.cap") == null) eq("cap default", Ledger.SINK_RECYCLE_CAP, 40_000);
        // recycleBudget: band off = min(sink, cap); band on = also never past the middle
        eq("band off: the sink, under the cap", Ledger.recycleBudget(15_000, 40_000, false, -1, 0, 300_000, 102, 0, 0), 15_000);
        eq("band off: cut to the cap", Ledger.recycleBudget(100_000, 40_000, false, -1, 0, 300_000, 102, 0, 0), 40_000);
        eq("no sink, no recycle", Ledger.recycleBudget(0, 40_000, true, 200_000, 102, 300_000, 102, 50_000, 0), 0);
        eq("band: room to the middle is wide, cut to the cap", Ledger.recycleBudget(100_000, 40_000, true, 200_000, 102, 300_000, 102, 50_000, 0), 40_000);
        eq("band: never past the middle (280k + 10k band + 10k recycle = 300k)", Ledger.recycleBudget(30_000, 40_000, true, 280_000, 102, 300_000, 102, 10_000, 0), 10_000);
        eq("band: export paid over the band budget counts first", Ledger.recycleBudget(30_000, 40_000, true, 280_000, 102, 300_000, 102, 10_000, 15_000), 5_000);
        eq("band: at the middle, nothing", Ledger.recycleBudget(30_000, 40_000, true, 300_000, 102, 300_000, 102, 0, 0), 0);
        eq("band: above the middle, nothing (no negative)", Ledger.recycleBudget(30_000, 40_000, true, 1_000_000, 102, 300_000, 102, 0, 0), 0);
        eq("band: no fleet total read, nothing", Ledger.recycleBudget(30_000, 40_000, true, -1, 102, 300_000, 102, 0, 0), 0);
        eq("band: mid scaled to 51 bots (150k)", Ledger.recycleBudget(30_000, 40_000, true, 130_000, 51, 300_000, 102, 10_000, 0), 10_000);
        // counter: taken once per round, then reset
        long g0, m0; synchronized (Ledger.class) { g0 = Ledger.worldSinkGp; m0 = Ledger.worldSinkMark; Ledger.worldSinkMark = Ledger.worldSinkGp; }
        Ledger.noteWorldSink(995_001, 5, 1_000); Ledger.noteWorldSink(995_002, 3, 500);
        eq("since the last round: 5,000 + 1,500", Ledger.sinkSinceRound(), 6_500);
        eq("taken: reset for the next round", Ledger.sinkSinceRound(), 0);
        Ledger.noteWorldSink(995_001, 2, 1_000);
        eq("new sink after the reset only", Ledger.sinkSinceRound(), 2_000);
        synchronized (Ledger.class) { Ledger.worldSinkGp = g0; Ledger.worldSinkMark = m0; Ledger.WORLD_SINK.remove(995_001); Ledger.WORLD_SINK.remove(995_002); }
        // source: the counters are read under the Ledger lock; off = no recycle field in the kinds line
        String led = new String(Files.readAllBytes(Paths.get(dir, "Ledger.java")), "UTF-8");
        check("sinkSinceRound is synchronized (Ledger.class)", led.contains("static synchronized long sinkSinceRound()"));
        check("kinds line: recycle only with the flag", led.contains("(SINK_RECYCLE ? \" recycle=\" + recycled"));
        check("round cap: off = the train-93 cap", led.contains("final long cap = capOn ? baseCap + recycle : baseCap;") && led.contains("final long recycle = SINK_RECYCLE ? "));
    }

    // ---- wired: TestEcon1's fake ledger (guide 100 gp, the clerk pays 60 a unit, 5 broke suppliers with 100-unit lots = 30,000 gp)
    static void lot(int id, String who, int qty, long time) { synchronized (Ledger.class) { Ledger.QUEUES.computeIfAbsent(id, k -> new java.util.ArrayDeque<>()).addLast(new Ledger.Entry(who, qty, time)); } }
    static long owed(String who) { return Ledger.Wallet.OFFLINE.getOrDefault(who, 0L); }
    static long owedAll() { long s = 0; for (int i = 0; i < 5; i++) s += owed("tr" + i); return s; }
    static void reset(String day, boolean recycle, long sinkSinceRound) {
        synchronized (Ledger.class) { Ledger.QUEUES.clear(); Ledger.clerkDay = day; Ledger.clerkPaidToday = 0; Ledger.recycleToday = 0; Ledger.worldSinkMark = Ledger.worldSinkGp - sinkSinceRound; }
        Ledger.Wallet.OFFLINE.clear(); Ledger.TEST_ONLINE = null;
        Ledger.CLERK_BOOT_GRACE = false; Ledger.CLERK_WEALTH_LIVE = false; Ledger.CLERK_BAND_BUDGET = true; Ledger.EXPORT_PAY = true; Ledger.SINK_RECYCLE = recycle;
    }
    static void wired() {
        final long H = 3_600_000L, real = System.currentTimeMillis();
        final String today = new java.text.SimpleDateFormat("yyyyMMdd").format(new java.util.Date());
        if (Ledger.BAND_TOP != 350_000 || Ledger.BAND_MID != 300_000 || Ledger.EXPORT_ROUND_MAX != 30_000 || Ledger.BAND_ROUND_MAX != 60_000 || Ledger.EXPORT_PCT != 50 || Ledger.BAND_FLEET != 102
                || Ledger.BAND_DIV != 2 || Ledger.BAND_DAY_ROUNDS != 12 || Ledger.CLERK_ROUND_CAP != 0 || Ledger.SINK_RECYCLE_CAP != 40_000 || !Ledger.QUEUES.isEmpty()) {
            System.out.println("[TestW76SinkRecycle] wired checks skipped: non-default band/recycle settings or a loaded ledger"); return;
        }
        final boolean g0 = Ledger.CLERK_BOOT_GRACE, w0 = Ledger.CLERK_WEALTH_LIVE, b0 = Ledger.CLERK_BAND_BUDGET, x0 = Ledger.EXPORT_PAY, r0 = Ledger.SINK_RECYCLE;
        final long boot0 = Ledger.bootAt, paid0 = Ledger.clerkPaidToday, gp0, mark0; final String day0 = Ledger.clerkDay;
        synchronized (Ledger.class) { gp0 = Ledger.worldSinkGp; mark0 = Ledger.worldSinkMark; Ledger.worldSinkGp += 1_000_000; } // room for the marks below
        final int A = 996_001, C = 996_003;
        for (int id = A; id <= C + 5; id++) MarketBrain.VALUE_CACHE.put(id, new long[]{100, real});
        Ledger.TEST_STOCK = (id, n) -> n; Ledger.bootAt = real;
        final Runnable five = () -> { for (int i = 0; i < 5; i++) lot(C + i, "tr" + i, 100, real - 25 * H); };
        try {
            // 1. off: 10,000 gp of sink waiting, the round is train-93's (TestEcon1 band case: 19,980 bought), the mark does not move
            reset(today, false, 10_000); lot(A, "ta", 1000, real - H); five.run();
            Ledger.econRoundStart(new long[]{255_000, 102});
            eq("off: export pay first", Ledger.trimPaid(A, 50), 2_500);
            Ledger.clerkRound(real);
            eq("off: budget 22,500 less 2,500 export, lots cut to fit (train-93)", owedAll(), 19_980);
            eq("off: day total (train-93)", Ledger.clerkPaidToday, 22_480);
            eq("off: daily cap unchanged", Ledger.dailyCap(), 720_000);
            long mk; synchronized (Ledger.class) { mk = Ledger.worldSinkGp - Ledger.worldSinkMark; }
            eq("off: the sink counter is not taken", mk, 10_000);
            // 2. on, same fleet: the 10,000 sink comes back through the clerk (cap 20,000 + 10,000 = all 5 lots)
            reset(today, true, 10_000); lot(A, "ta", 1000, real - H); five.run();
            Ledger.econRoundStart(new long[]{255_000, 102});
            Ledger.trimPaid(A, 50);
            Ledger.clerkRound(real);
            eq("on: recycle = the sink (10,000 under the 40,000 cap): 30,000 bought", owedAll(), 30_000);
            eq("on: day total", Ledger.clerkPaidToday, 32_500);
            eq("on: day cap lifted by the recycled gp only", Ledger.dailyCap(), 730_000);
            eq("on: counter reset after the round", Ledger.sinkSinceRound(), 0);
            check("on: total + band spending + recycle stays under the middle", 255_000 + 2_500 + 30_000 <= 300_000);
            // 3. on, sink above the knob: recycle stops at 40,000 (fleet 150k: band budget 60,000, room to the middle 90,000)
            reset(today, true, 100_000);
            for (int i = 0; i < 20; i++) lot(C + (i % 5), "tr" + (i % 5), 100, real - 25 * H); // 120,000 gp of broke lots
            Ledger.econRoundStart(new long[]{150_000, 102});
            Ledger.clerkRound(real);
            eq("on: capped at 60,000 band + 40,000 recycle, last lot cut to fit", owedAll(), 99_960);
            eq("on: the uncapped rest of the sink is not carried over", Ledger.sinkSinceRound(), 0);
            // 4. band ceiling: fleet at 280k (band budget 10,000, room to the middle 10,000), sink 30,000 -> recycle 10,000
            reset(today, true, 30_000); five.run();
            Ledger.econRoundStart(new long[]{280_000, 102});
            Ledger.clerkRound(real);
            eq("ceiling: 10,000 band + 10,000 recycle, total ends at the middle", owedAll(), 19_980);
            check("ceiling: 280,000 + paid <= 300,000", 280_000 + owedAll() <= 300_000);
            // 5. at the middle: no band budget, no recycle, nothing bought
            reset(today, true, 30_000); five.run();
            Ledger.econRoundStart(new long[]{300_000, 102});
            check("ceiling: fleet at the middle, nothing bought with a sink waiting", Ledger.clerkRound(real) == null && owedAll() == 0);
            eq("ceiling: the day cap is not lifted", Ledger.dailyCap(), 720_000);
            // 6. unspent recycle: one 6,000 lot under a 22,500 budget -> nothing recycled, no day-cap lift kept
            reset(today, true, 10_000); lot(C, "tr0", 100, real - 25 * H);
            Ledger.econRoundStart(new long[]{255_000, 102});
            Ledger.clerkRound(real);
            eq("unspent: the lot alone", owedAll(), 6_000);
            eq("unspent: recycleToday back to 0", Ledger.recycleToday, 0);
            eq("unspent: next round starts from 0", Ledger.sinkSinceRound(), 0);
        } finally {
            reset(day0, r0, 0);
            synchronized (Ledger.class) { Ledger.clerkPaidToday = paid0; Ledger.worldSinkGp = gp0; Ledger.worldSinkMark = mark0; Ledger.recycleToday = 0; }
            Ledger.CLERK_BOOT_GRACE = g0; Ledger.CLERK_WEALTH_LIVE = w0; Ledger.CLERK_BAND_BUDGET = b0; Ledger.EXPORT_PAY = x0; Ledger.SINK_RECYCLE = r0; Ledger.bootAt = boot0; Ledger.TEST_STOCK = null;
            for (int id = A; id <= C + 5; id++) MarketBrain.VALUE_CACHE.remove(id);
            Ledger.econRoundStart(new long[]{0, 0});
        }
    }
}
