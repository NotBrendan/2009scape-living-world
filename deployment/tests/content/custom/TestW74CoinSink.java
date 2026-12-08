package content.custom;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * w74 item 1 (the test notes): the "[Economy] world stock sink" counter. Visibility only, no flag.
 * Runs the REAL Ledger.settle on fake lot queues (no Wallet.credit: the only lots are "world" and the buyer's own),
 * feeds lastNobody to noteWorldSink as consume does, and checks units/gp per item, the fleet total, the top-5 line,
 * thread safety, and (source read of args[0]) that consume still charges unit * (taken - own) before noting the sink.
 *   java -cp "out;server.jar" content.custom.TestW74CoinSink [addons custom dir]
 */
public final class TestW74CoinSink {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW74CoinSink] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static void eq(String what, long got, long want) { check(what + " = " + want + (got == want ? "" : " (got " + got + ")"), got == want); }

    static void reset() { synchronized (Ledger.class) { Ledger.WORLD_SINK.clear(); Ledger.worldSinkGp = 0; Ledger.worldSinkUnits = 0; Ledger.lastNobody = 0; } }
    static void lot(int id, String who, int n) { synchronized (Ledger.class) { Ledger.QUEUES.computeIfAbsent(id, k -> new ArrayDeque<>()).addLast(new Ledger.Entry(who, n, System.currentTimeMillis())); } }
    /** What consume does after takeFromStock: settle, then note lastNobody. Returns {own, nobody}. */
    static int[] buy(int id, int taken, int unit, String buyer) {
        synchronized (Ledger.class) {
            int own = Ledger.settle(id, taken, unit, "w74 test", buyer);
            int nobody = Ledger.lastNobody;
            Ledger.noteWorldSink(id, nobody, unit);
            return new int[]{own, nobody};
        }
    }

    public static void main(String[] args) throws Exception {
        reset();
        final int A = 990001, B = 990002, C = 990003;
        // 1. had queue: world 3, own 2, then 3 beyond the queue -> nobody 6, own 2
        lot(A, "world", 3); lot(A, "w74buyer", 2);
        int[] r = buy(A, 8, 10, "w74buyer");
        eq("had queue: own units", r[0], 2);
        eq("had queue: nobody units (world lot + beyond queue)", r[1], 6);
        // 2. no queue at all (the not-had case): every unit is nobody's
        r = buy(B, 4, 25, "w74buyer");
        eq("no queue: own", r[0], 0);
        eq("no queue: nobody units", r[1], 4);
        // 3. only own lots: nothing noted
        lot(C, "w74buyer", 5);
        r = buy(C, 5, 7, "w74buyer");
        eq("own lots only: nobody", r[1], 0);
        synchronized (Ledger.class) {
            eq("fleet units", Ledger.worldSinkUnits, 10);
            eq("fleet gp", Ledger.worldSinkGp, 6 * 10 + 4 * 25);
            eq("item A units", Ledger.WORLD_SINK.get(A)[0], 6);
            eq("item A gp", Ledger.WORLD_SINK.get(A)[1], 60);
            eq("item B gp", Ledger.WORLD_SINK.get(B)[1], 100);
            check("item C not listed", !Ledger.WORLD_SINK.containsKey(C));
        }
        String line = Ledger.worldSinkLine();
        check("line format: " + line, line.equals("world stock sink: gp=160 units=10 items=990002:100,990001:60 (paid to nobody)"));
        // 4. top 5 only, sorted by gp
        reset();
        for (int i = 1; i <= 7; i++) Ledger.noteWorldSink(i, i, 100);
        line = Ledger.worldSinkLine();
        check("top 5 by gp: " + line, line.equals("world stock sink: gp=2800 units=28 items=7:700,6:600,5:500,4:400,3:300 (paid to nobody)"));
        reset();
        check("empty line: " + Ledger.worldSinkLine(), Ledger.worldSinkLine().equals("world stock sink: gp=0 units=0 items=- (paid to nobody)"));
        // 5. thread safety: 4 threads x 20,000 notes on 3 items
        Thread[] ts = new Thread[4];
        for (int t = 0; t < ts.length; t++) { ts[t] = new Thread(() -> { for (int i = 0; i < 20_000; i++) Ledger.noteWorldSink(i % 3, 2, 5); }); ts[t].start(); }
        for (Thread t : ts) t.join();
        synchronized (Ledger.class) {
            eq("threads: units", Ledger.worldSinkUnits, 4L * 20_000 * 2);
            eq("threads: gp", Ledger.worldSinkGp, 4L * 20_000 * 10);
            long sum = 0; for (long[] c : Ledger.WORLD_SINK.values()) sum += c[1];
            eq("threads: per-item gp adds up", sum, 4L * 20_000 * 10);
        }
        // 6. source: consume's charge is unchanged and the sink is noted after it; the hourly hook prints the line
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        String led = new String(Files.readAllBytes(Paths.get(dir, "Ledger.java")), "UTF-8");
        int pay = led.indexOf("Wallet.pay(buyer, (long) unit * (taken - own));"), note = led.indexOf("noteWorldSink(id, lastNobody, unit);");
        check("consume still charges unit * (taken - own)", pay > 0);
        check("sink noted after the charge", note > pay);
        String mb = new String(Files.readAllBytes(Paths.get(dir, "MarketBrain.java")), "UTF-8");
        check("hourly hook prints worldSinkLine after the ledger line", mb.indexOf("Ledger.worldSinkLine()") > mb.indexOf("\"[Economy] ledger: \" + Ledger.summary()"));
        reset();
        System.out.println("[TestW74CoinSink] DONE " + pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }
}
