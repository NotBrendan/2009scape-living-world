package content.custom;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * w77 (the test notes): -Dclerk.sinkRoute (default off). The gp a bot buyer paid in Ledger.consume for "world" units
 * (settle paid nobody, w74) is owed to the item's supplier of record (the bot that last stocked it; items no fleet bot stocked go to
 * the recent suppliers in turn) and paid straight into its purse at the next clerk round: paid == sink up to -Dclerk.sinkRoute.cap,
 * never past the band middle, fleet bots only, no carry-over. Plain java, no world: the REAL Ledger.clerkRound against TestEcon1's
 * fake ledger, run on a thread named MarketBrain. Payments to bots that are not online land in Wallet.OFFLINE, which is read here.
 *   java -cp "out;server.jar" content.custom.TestW77SinkRoute [addons custom dir]
 */
public final class TestW77SinkRoute {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW77SinkRoute] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static void eq(String what, long got, long want) { check(what + " = " + want + (got == want ? "" : " (got " + got + ")"), got == want); }

    public static void main(String[] a) throws Exception {
        try { pure(a.length > 0 ? a[0] : "deployment/addons-src/content/custom"); } catch (Throwable ex) { fail++; System.out.println("[TestW77SinkRoute] FAIL error " + ex); }
        Thread th = new Thread(() -> { try { wired(); } catch (Throwable ex) { fail++; System.out.println("[TestW77SinkRoute] FAIL error wired " + ex); ex.printStackTrace(System.out); } }, "MarketBrain");
        th.start(); th.join();
        System.out.println("[TestW77SinkRoute] DONE " + pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }

    static java.util.Map<String, Long> m(Object... kv) { java.util.Map<String, Long> r = new java.util.LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], ((Number) kv[i + 1]).longValue()); return r; }

    static void pure(String dir) throws Exception {
        String prop = System.getProperty("clerk.sinkRoute");
        check("flag follows its property, default off (property " + prop + ")", Ledger.SINK_ROUTE == "true".equalsIgnoreCase(prop));
        if (System.getProperty("clerk.sinkRoute.cap") == null) eq("cap default", Ledger.SINK_ROUTE_CAP, 40_000);
        boolean r0 = Ledger.SINK_ROUTE, c0 = Ledger.SINK_RECYCLE;
        Ledger.SINK_ROUTE = true; Ledger.SINK_RECYCLE = true; check("mutually exclusive: recycle on, route off", !Ledger.routeOn());
        Ledger.SINK_RECYCLE = false; check("route alone: on", Ledger.routeOn());
        Ledger.SINK_ROUTE = false; check("off: off", !Ledger.routeOn());
        Ledger.SINK_ROUTE = r0; Ledger.SINK_RECYCLE = c0;
        // routeSplit: all of it under the budget, pro rata (floor) over it, nothing with no budget
        java.util.Map<String, Long> s = Ledger.routeSplit(m("b1", 6_000, "b2", 4_000), 40_000);
        eq("split under budget: b1 in full", s.get("b1"), 6_000); eq("split under budget: b2 in full", s.get("b2"), 4_000);
        s = Ledger.routeSplit(m("b1", 60_000, "b2", 40_000), 40_000);
        eq("split over budget: b1 pro rata", s.get("b1"), 24_000); eq("split over budget: b2 pro rata", s.get("b2"), 16_000);
        s = Ledger.routeSplit(m("b1", 1, "b2", 2, "b3", 3), 4);
        long sum = 0; for (long v : s.values()) sum += v; check("split floor never pays over the budget (" + sum + " <= 4)", sum <= 4);
        check("split: no budget, nobody paid", Ledger.routeSplit(m("b1", 5_000), 0).isEmpty());
        // source: the hooks are behind the flag and under the Ledger lock
        String led = new String(Files.readAllBytes(Paths.get(dir, "Ledger.java")), "UTF-8");
        check("consume: accrual only with the flag", led.contains("if (!routeOn()) noteWorldSink(id, lastNobody, unit);") && led.contains("else routeAfterPay(id, lastNobody, unit, buyer.getUsername(), paidOk, buyer.isArtificial());"));
        check("w78 D1: consume keeps Wallet.pay's result", led.contains("boolean paidOk = Wallet.pay(buyer, (long) unit * (taken - own));"));
        check("w78: routeAfterPay synchronized (Ledger.class)", led.contains("static synchronized boolean routeAfterPay("));
        check("supply: record only with the flag", led.contains("if (who != null && routeOn()) routeRecord(id, s);"));
        check("clerkRound: route only with the flag", led.contains("if (SINK_ROUTE) try { sinkRoute(); }"));
        check("routeAccrue / routeRecord synchronized (Ledger.class)", led.contains("static synchronized void routeAccrue(") && led.contains("static synchronized void routeRecord("));
        check("hourly line", led.contains("\"[Economy] sink route: gp=\" + paid + \" to=\" + to + \" bots"));
    }

    // ---- wired: TestEcon1's fake ledger (guide 100 gp, the clerk pays 60 a unit, 5 broke suppliers with 100-unit lots = 30,000 gp)
    static void lot(int id, String who, int qty, long time) { synchronized (Ledger.class) { Ledger.QUEUES.computeIfAbsent(id, k -> new java.util.ArrayDeque<>()).addLast(new Ledger.Entry(who, qty, time)); } }
    static long owed(String who) { return Ledger.Wallet.OFFLINE.getOrDefault(who, 0L); }
    static long owedAll() { long s = 0; for (int i = 0; i < 5; i++) s += owed("tr" + i); return s; }
    static long bots() { return owed("b1") + owed("b2") + owed("b3"); }
    static void reset(String day, boolean route) {
        synchronized (Ledger.class) { Ledger.QUEUES.clear(); Ledger.clerkDay = day; Ledger.clerkPaidToday = 0; Ledger.recycleToday = 0; Ledger.ROUTE_OF.clear(); Ledger.ROUTE_RECENT.clear(); Ledger.ROUTE_OWED.clear(); Ledger.routeSink = 0; Ledger.routePool = 0; }
        Ledger.Wallet.OFFLINE.clear(); Ledger.TEST_ONLINE = null; Ledger.TEST_FLEET = new java.util.HashSet<>(java.util.Arrays.asList("b1", "b2", "b3"));
        Ledger.CLERK_BOOT_GRACE = false; Ledger.CLERK_WEALTH_LIVE = false; Ledger.CLERK_BAND_BUDGET = true; Ledger.EXPORT_PAY = true; Ledger.SINK_RECYCLE = false; Ledger.SINK_ROUTE = route;
    }
    static void wired() {
        final long H = 3_600_000L, real = System.currentTimeMillis();
        final String today = new java.text.SimpleDateFormat("yyyyMMdd").format(new java.util.Date());
        if (Ledger.BAND_TOP != 350_000 || Ledger.BAND_MID != 300_000 || Ledger.EXPORT_ROUND_MAX != 30_000 || Ledger.BAND_ROUND_MAX != 60_000 || Ledger.EXPORT_PCT != 50 || Ledger.BAND_FLEET != 102
                || Ledger.BAND_DIV != 2 || Ledger.BAND_DAY_ROUNDS != 12 || Ledger.CLERK_ROUND_CAP != 0 || Ledger.SINK_ROUTE_CAP != 40_000 || !Ledger.QUEUES.isEmpty()) {
            System.out.println("[TestW77SinkRoute] wired checks skipped: non-default band/route settings or a loaded ledger"); return;
        }
        final boolean g0 = Ledger.CLERK_BOOT_GRACE, w0 = Ledger.CLERK_WEALTH_LIVE, b0 = Ledger.CLERK_BAND_BUDGET, x0 = Ledger.EXPORT_PAY, r0 = Ledger.SINK_RECYCLE, s0 = Ledger.SINK_ROUTE;
        final long boot0 = Ledger.bootAt, paid0 = Ledger.clerkPaidToday; final String day0 = Ledger.clerkDay;
        final int A = 997_001, B = 997_002, N = 997_009, C = 997_003;
        for (int id = A; id <= C + 10; id++) MarketBrain.VALUE_CACHE.put(id, new long[]{100, real});
        Ledger.TEST_STOCK = (id, n) -> n; Ledger.bootAt = real;
        final Runnable five = () -> { for (int i = 0; i < 5; i++) lot(C + i, "tr" + i, 100, real - 25 * H); };
        // b3 buys world units: 50 x A (stocked by b1), 30 x B (stocked by b2), 20 x N (never stocked by a bot: recent suppliers in turn)
        final Runnable buys = () -> { Ledger.routeRecord(A, "b1"); Ledger.routeRecord(B, "b2"); if (Ledger.routeOn()) { Ledger.routeAccrue(A, 50, 100, "b3"); Ledger.routeAccrue(B, 30, 100, "b3"); Ledger.routeAccrue(N, 20, 100, "b3"); } };
        try {
            // 1. off: nothing accrues, the round is train-93's (TestEcon1 band case: 19,980 bought), no bot is paid
            reset(today, false); lot(A, "ta", 1000, real - H); five.run(); buys.run();
            Ledger.econRoundStart(new long[]{255_000, 102});
            eq("off: export pay first", Ledger.trimPaid(A, 50), 2_500);
            Ledger.clerkRound(real);
            eq("off: budget 22,500 less 2,500 export, lots cut to fit (train-93)", owedAll(), 19_980);
            eq("off: day total (train-93)", Ledger.clerkPaidToday, 22_480);
            eq("off: daily cap unchanged", Ledger.dailyCap(), 720_000);
            eq("off: no bot paid", bots(), 0);
            eq("off: nothing accrued", Ledger.routeSink, 0);
            eq("off: sinkRoute is a no-op", Ledger.sinkRoute(), 0);
            reset(today, false); Ledger.CLERK_BAND_BUDGET = false; Ledger.EXPORT_PAY = false;
            Ledger.econRoundStart(new long[]{255_000, 102}); eq("off: econRoundStart still a no-op with band/export off", Ledger.econTotal, -1);
            // 2. on, same fleet: the clerk spends what train-93 spends; the 10,000 sink goes to the bots of record
            reset(today, true); lot(A, "ta", 1000, real - H); five.run(); buys.run();
            eq("on: sink accrued", Ledger.routeSink, 10_000);
            Ledger.econRoundStart(new long[]{255_000, 102});
            Ledger.trimPaid(A, 50);
            Ledger.clerkRound(real);
            eq("on: clerk lots unchanged (train-93)", owedAll(), 19_980);
            eq("on: paid == sink", bots(), 10_000);
            eq("on: b1 = 5,000 (A) + 1,000 (N in turn)", owed("b1"), 6_000);
            eq("on: b2 = 3,000 (B) + 1,000 (N in turn)", owed("b2"), 4_000);
            eq("on: the buyer gets nothing back", owed("b3"), 0);
            eq("on: route day cap untouched", Ledger.dailyCap(), 720_000);
            check("on: total + export + clerk + route <= the middle", 255_000 + 2_500 + 19_980 + 10_000 <= 300_000);
            eq("on: owed cleared after the round", Ledger.routeSink + Ledger.ROUTE_OWED.size(), 0);
            // 3. sink above the knob: stops at 40,000, pro rata (fleet 150k: band 60,000, room to the middle 90,000)
            reset(today, true); Ledger.routeRecord(A, "b1"); Ledger.routeRecord(B, "b2");
            Ledger.routeAccrue(A, 600, 100, "b3"); Ledger.routeAccrue(B, 400, 100, "b3");
            Ledger.econRoundStart(new long[]{150_000, 102});
            Ledger.clerkRound(real);
            eq("cap: paid 40,000", bots(), 40_000);
            eq("cap: b1 pro rata", owed("b1"), 24_000);
            eq("cap: b2 pro rata", owed("b2"), 16_000);
            eq("cap: the rest is not carried over", Ledger.sinkRoute(), 0);
            // 4. band ceiling: fleet at 280k (band budget 10,000), sink 30,000 -> route 10,000; with lots the clerk takes its 10,000 too
            reset(today, true); five.run(); Ledger.routeRecord(A, "b1"); Ledger.routeAccrue(A, 300, 100, "b3");
            Ledger.econRoundStart(new long[]{280_000, 102});
            Ledger.clerkRound(real);
            eq("ceiling: route 10,000", bots(), 10_000);
            check("ceiling: 280,000 + clerk + route <= 300,000 (" + (280_000 + owedAll() + bots()) + ")", 280_000 + owedAll() + bots() <= 300_000);
            // 5. at the middle: nothing routed, owed dropped
            reset(today, true); Ledger.routeRecord(A, "b1"); Ledger.routeAccrue(A, 300, 100, "b3");
            Ledger.econRoundStart(new long[]{300_000, 102});
            Ledger.clerkRound(real);
            eq("middle: nothing routed", bots(), 0);
            eq("middle: no carry-over", Ledger.routeSink, 0);
            // 6. recipients are fleet bots: a record held by a non-bot goes to the recent fleet suppliers; no fleet supplier at all = unrouted
            reset(today, true); Ledger.routeRecord(B, "b2"); Ledger.routeRecord(A, "someplayer"); Ledger.routeAccrue(A, 40, 100, "b3");
            Ledger.econRoundStart(new long[]{255_000, 102});
            Ledger.clerkRound(real);
            eq("bots only: the non-bot gets nothing", owed("someplayer"), 0);
            eq("bots only: b2 (recent fleet supplier) gets the 4,000", owed("b2"), 4_000);
            reset(today, true); Ledger.routeRecord(A, "someplayer"); Ledger.routeAccrue(A, 40, 100, "b3");
            Ledger.econRoundStart(new long[]{255_000, 102});
            Ledger.clerkRound(real);
            eq("no fleet supplier: nothing paid (unrouted)", owed("someplayer") + bots(), 0);
            // 7. own record: a bot buying world units of an item it stocked itself is not owed to itself; that gp goes to the pool (recent suppliers in turn)
            reset(today, true); Ledger.routeRecord(B, "b2"); Ledger.routeRecord(A, "b1"); Ledger.routeAccrue(A, 10, 100, "b1");
            Ledger.econRoundStart(new long[]{255_000, 102});
            Ledger.clerkRound(real);
            eq("own record: whole sink paid (to the recent suppliers in turn)", owed("b1") + owed("b2"), 1_000);
            // 8. both flags: the route stays off (recycle wins)
            reset(today, true); Ledger.SINK_RECYCLE = true; Ledger.routeRecord(A, "b1"); Ledger.routeAccrue(A, 10, 100, "b3");
            Ledger.econRoundStart(new long[]{255_000, 102});
            eq("both flags: route off", Ledger.sinkRoute(), 0);
            // 9. w78 (the test notes), consume's flag-on tail executed through routeAfterPay
            reset(today, true); Ledger.routeRecord(A, "b1");
            final long sinkGp0, sinkU0; synchronized (Ledger.class) { sinkGp0 = Ledger.worldSinkGp; sinkU0 = Ledger.worldSinkUnits; }
            // D1: the pay failed (buyer kept its coins): nothing noted, nothing owed, nothing paid at the round
            check("D1: failed pay not accrued", !Ledger.routeAfterPay(A, 30, 100, "b3", false, true));
            eq("D1: failed pay, route sink 0", Ledger.routeSink, 0);
            eq("D1: failed pay, nothing owed to b1", Ledger.ROUTE_OWED.getOrDefault("b1", 0L), 0);
            eq("D1: failed pay, world sink gp not noted", Ledger.worldSinkGp - sinkGp0, 0);
            eq("D1: failed pay, world sink units not noted", Ledger.worldSinkUnits - sinkU0, 0);
            Ledger.econRoundStart(new long[]{255_000, 102}); Ledger.clerkRound(real);
            eq("D1: failed pay, no bot paid at the round (no minted gp)", bots(), 0);
            // D2: a human buyer paid: noted as sink (as with the flag off) but not owed to the fleet
            reset(today, true); Ledger.routeRecord(A, "b1");
            check("D2: human buyer not accrued", !Ledger.routeAfterPay(A, 30, 100, "someplayer", true, false));
            eq("D2: human buyer, route sink 0", Ledger.routeSink, 0);
            eq("D2: human buyer, route pool 0", Ledger.routePool, 0);
            eq("D2: human buyer, world sink still noted", Ledger.worldSinkGp - sinkGp0, 3_000);
            Ledger.econRoundStart(new long[]{255_000, 102}); Ledger.clerkRound(real);
            eq("D2: human buyer, no bot paid at the round", bots(), 0);
            // both fixed paths leave the good case as w77: a bot buyer whose pay went through is noted and owed
            reset(today, true); Ledger.routeRecord(A, "b1");
            check("bot buyer, pay ok: accrued", Ledger.routeAfterPay(A, 30, 100, "b3", true, true));
            eq("bot buyer, pay ok: route sink", Ledger.routeSink, 3_000);
            eq("bot buyer, pay ok: owed to b1", Ledger.ROUTE_OWED.getOrDefault("b1", 0L), 3_000);
            eq("bot buyer, pay ok: world sink noted", Ledger.worldSinkGp - sinkGp0, 6_000);
            Ledger.econRoundStart(new long[]{255_000, 102}); Ledger.clerkRound(real);
            eq("bot buyer, pay ok: b1 paid at the round", owed("b1"), 3_000);
            // human whose pay failed: nothing at all
            reset(today, true);
            check("D1+D2: human, failed pay: not accrued", !Ledger.routeAfterPay(A, 30, 100, "someplayer", false, false));
            eq("D1+D2: human, failed pay: world sink not noted", Ledger.worldSinkGp - sinkGp0, 6_000);
            synchronized (Ledger.class) { Ledger.worldSinkGp = sinkGp0; Ledger.worldSinkUnits = sinkU0; Ledger.WORLD_SINK.remove(A); }
        } finally {
            reset(day0, s0);
            synchronized (Ledger.class) { Ledger.clerkPaidToday = paid0; Ledger.recycleToday = 0; }
            Ledger.TEST_FLEET = null;
            Ledger.CLERK_BOOT_GRACE = g0; Ledger.CLERK_WEALTH_LIVE = w0; Ledger.CLERK_BAND_BUDGET = b0; Ledger.EXPORT_PAY = x0; Ledger.SINK_RECYCLE = r0; Ledger.SINK_ROUTE = s0; Ledger.bootAt = boot0; Ledger.TEST_STOCK = null;
            for (int id = A; id <= C + 10; id++) MarketBrain.VALUE_CACHE.remove(id);
            Ledger.econRoundStart(new long[]{0, 0});
        }
    }
}
