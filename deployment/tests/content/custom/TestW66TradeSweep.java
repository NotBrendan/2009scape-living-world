package content.custom;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * w66 (-Dbots.fix.tradeSweep, default off; the test notes): PlayerTrades.sweepMap, the pulse-map sweep.
 * 1. Deterministic interleave: the keep test writes the map mid-walk (what a Timer-thread bot spawn does to the engine's
 *    HashMap); the old live walk throws ConcurrentModificationException, the snapshot walk does not and still sweeps.
 * 2. Threaded stress: another thread puts/removes keys while the snapshot walk runs 2000 sweeps; it never throws.
 *    The old walk under the same stress is run and its CME count printed (informational: timing-dependent).
 * 3. The flag picks the path: sweepMap(.., PlayerTrades.FIX_SWEEP) throws in the interleave with the flag off, not on.
 *   java -cp "out;server.jar" [-Dbots.fix.tradeSweep=true] content.custom.TestW66TradeSweep
 * Prints PASS/FAIL lines and "[TestW66TradeSweep] DONE n pass, m fail"; exit 1 on any fail.
 */
public final class TestW66TradeSweep {
    static int pass, fail;
    static void check(String what, boolean ok) { if (ok) pass++; else fail++; System.out.println("[TestW66TradeSweep] " + (ok ? "PASS " : "FAIL ") + what); }

    static Map<String, Integer> fill() { Map<String, Integer> m = new HashMap<>(); for (int i = 0; i < 50; i++) m.put("bot" + i, i % 5 == 0 ? 1 : 0); return m; }

    /** Runs one interleaved sweep: the keep test puts a new key on its first call. Returns removed count, or -1 on CME. */
    static int interleave(Map<String, Integer> m, boolean fix) {
        boolean[] wrote = {false};
        Predicate<Integer> keep = v -> { if (!wrote[0]) { wrote[0] = true; m.put("spawned-elsewhere", 1); } return v != null && v == 1; };
        try { return PlayerTrades.sweepMap(m, keep, fix); } catch (java.util.ConcurrentModificationException e) { return -1; }
    }

    static volatile boolean stir;

    /** 2000 sweeps of a map another thread keeps writing; returns how many sweeps threw. */
    static int stress(boolean fix) throws Exception {
        Map<String, Integer> m = fill();
        stir = true;
        Thread t = new Thread(() -> { int i = 0; while (stir) { try { m.put("t" + (i % 400), 0); m.remove("t" + ((i + 200) % 400)); } catch (Throwable ignored) { } i++; } }, "w66-stir");
        t.setDaemon(true); t.start();
        int threw = 0;
        for (int k = 0; k < 2000; k++) {
            try { PlayerTrades.sweepMap(m, v -> v != null && v == 1, fix); } catch (Throwable e) { threw++; }
            if ((k & 63) == 0) for (int i = 0; i < 50; i++) try { m.put("bot" + i, 0); } catch (Throwable ignored) { }
        }
        stir = false; t.join(2000);
        return threw;
    }

    public static void main(String[] args) throws Exception {
        final boolean on = Boolean.getBoolean("bots.fix.tradeSweep");
        final String arm = on ? "on" : "off";
        check(arm + ": FIX_SWEEP matches -Dbots.fix.tradeSweep, sweepRaces 0", PlayerTrades.FIX_SWEEP == on && PlayerTrades.sweepRaces == 0);

        // plain sweeps, no interference: both paths remove the same 40 of 50 and keep the 10
        Map<String, Integer> a = fill(), b = fill();
        int na = PlayerTrades.sweepMap(a, v -> v != null && v == 1, false), nb = PlayerTrades.sweepMap(b, v -> v != null && v == 1, true);
        check(arm + ": quiet map, old and new remove 40 and keep 10", na == 40 && nb == 40 && a.size() == 10 && b.equals(a));
        Map<String, Integer> nul = new HashMap<>(); nul.put("x", null);
        check(arm + ": a null value is swept (no script = not DoublingMoney)", PlayerTrades.sweepMap(nul, v -> v != null && v == 1, true) == 1 && nul.isEmpty());

        // 1. deterministic interleave
        check(arm + ": old walk throws CME when the map is written mid-walk", interleave(fill(), false) == -1);
        Map<String, Integer> m = fill();
        int n = interleave(m, true);
        check(arm + ": snapshot walk does not throw, removes 40, keeps the 10 and the new key", n == 40 && m.size() == 11 && m.containsKey("spawned-elsewhere"));

        // 2. threaded stress
        int oldThrew = stress(false);
        System.out.println("[TestW66TradeSweep] info: old walk threw in " + oldThrew + " of 2000 sweeps under a writing thread");
        int newThrew = stress(true);
        check(arm + ": snapshot walk threw in 0 of 2000 sweeps under a writing thread (" + newThrew + ")", newThrew == 0);

        // 3. the flag picks the path
        int f = interleave(fill(), PlayerTrades.FIX_SWEEP);
        check(arm + ": flag-selected path " + (on ? "does not throw" : "throws (old behaviour kept)"), on ? f == 40 : f == -1);

        // 4. w71 D1: the fire lines (the flag-on path alone calls sweepNote): rate-limited to one per 10 minutes each
        Map<String, Integer> m4 = fill(); int n4 = PlayerTrades.sweepMap(m4, v -> v != null && v == 1, true);
        check(arm + ": the snapshot walk leaves its size for the line (" + PlayerTrades.sweepLastSnap + ")", PlayerTrades.sweepLastSnap == 50 && n4 == 40);
        long t0 = 1_000_000_000L;
        String l1 = PlayerTrades.sweepNote(50, 40, t0), l2 = PlayerTrades.sweepNote(10, 3, t0 + 30_000), l3 = PlayerTrades.sweepNote(-1, 0, t0 + 60_000), l4 = PlayerTrades.sweepNote(-1, 0, t0 + 90_000);
        String l5 = PlayerTrades.sweepNote(12, 2, t0 + PlayerTrades.SWEEP_LINE_MS);
        check(arm + ": first walk prints '" + l1 + "', the next inside 10 min is quiet", l1 != null && l1.matches("^\\[W66\\] tradeSweep walked a snapshot of 50, removed 40 \\(races \\d+, walks 1, skipped 0\\)$") && l2 == null && PlayerTrades.sweepBoot);
        check(arm + ": a sweep that gave up prints once per 10 min ('" + l3 + "')", l3 != null && l3.matches("^\\[PlayerTrades\\] w66 sweep skipped: map busy \\(races \\d+\\)$") && l4 == null);
        check(arm + ": after 10 min the line carries the totals since the last one ('" + l5 + "')", l5 != null && l5.contains("snapshot of 12, removed 5 (") && l5.endsWith(", walks 2, skipped 2)"));

        System.out.println("[TestW66TradeSweep] DONE " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
