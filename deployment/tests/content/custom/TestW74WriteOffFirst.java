package content.custom;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w74 item 2 (the test notes): -Dcoinwatch.writeOffFirst (default false since the 11-30 review). CoinWatch runs Ledger's dead-name write-off
 * before its boot roster line and baseline, so a later write-off is not counted as a drop. Plain java, no world:
 * the write-off runs on Ledger.Wallet.OFFLINE with a test keep-rule (the real one looks up on-line players).
 *   java -cp "out;server.jar" content.custom.TestW74WriteOffFirst [addons custom dir]
 */
public final class TestW74WriteOffFirst {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW74WriteOffFirst] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static void eq(String what, long got, long want) { check(what + " = " + want + (got == want ? "" : " (got " + got + ")"), got == want); }
    static long owed() { long s = 0; for (Long v : Ledger.Wallet.OFFLINE.values()) if (v != null) s += v; return s; }
    static final java.util.function.Predicate<String> KEEP = k -> k.startsWith("w74alive");
    static void seed() { Ledger.Wallet.OFFLINE.clear(); Ledger.Wallet.OFFLINE.put("w74alive1", 1_000L); Ledger.Wallet.OFFLINE.put("w74alive2", 2_000L); Ledger.Wallet.OFFLINE.put("w74dead1", 30_000L); Ledger.Wallet.OFFLINE.put("w74dead2", 15_000L); }

    public static void main(String[] args) throws Exception {
        String prop = System.getProperty("coinwatch.writeOffFirst");
        check("default off (property " + prop + ")", prop == null ? !CoinWatch.WRITE_OFF_FIRST : CoinWatch.WRITE_OFF_FIRST == "true".equalsIgnoreCase(prop));
        final long boot0 = Ledger.bootAt, wo0 = Ledger.WRITTEN_OFF;
        PrintStream out0 = System.out;
        try {
            CoinWatch.WRITE_OFF_FIRST = true;
            // 1. too early (inside 15 min of boot): wait, nothing written off
            seed(); Ledger.bootAt = System.currentTimeMillis(); CoinWatch.writtenOffFirst = false;
            check("early: start figures wait", !CoinWatch.writeOffFirst(KEEP));
            eq("early: owed untouched", owed(), 48_000);
            // 2. past 15 min: the write-off runs first, the owed sum a start total adds holds only live names
            Ledger.bootAt = System.currentTimeMillis() - 16 * 60_000L;
            ByteArrayOutputStream buf = new ByteArrayOutputStream(); System.setOut(new PrintStream(buf, true, "UTF-8"));
            boolean go = CoinWatch.writeOffFirst(KEEP);
            System.setOut(out0);
            String said = buf.toString("UTF-8").trim();
            check("ready: start figures go ahead", go);
            eq("ready: owed after = live names only", owed(), 3_000);
            eq("ready: WRITTEN_OFF grew by the dead credits", Ledger.WRITTEN_OFF - wo0, 45_000);
            check("boot line: " + said, said.equals("[Ledger] boot write-off: 45,000 gp owed to 2 dead names, before CoinWatch's start figures (not in them)"));
            check("boot line is not the judges' \"wrote off\" line (no double subtraction)", !Pattern.compile("\\[Ledger\\] wrote off ([\\d,]+) gp owed").matcher(said).find());
            // 3. once done, never again this boot; the clerk-round write-off then finds nothing (no drop later)
            Ledger.Wallet.OFFLINE.put("w74dead3", 9_000L);
            check("done: no second run", CoinWatch.writeOffFirst(KEEP) && Ledger.Wallet.OFFLINE.containsKey("w74dead3"));
            seed(); synchronized (Ledger.class) { Ledger.writeOffDead(false, KEEP); }
            long before = owed(); long again; synchronized (Ledger.class) { again = Ledger.writeOffDead(false, KEEP); }
            eq("clerk write-off after it: nothing left", again, 0); eq("owed unchanged", owed(), before);
            // 4. switch off: as before (start figures never wait, nothing written off by CoinWatch)
            CoinWatch.WRITE_OFF_FIRST = false; CoinWatch.writtenOffFirst = false; seed();
            check("off: start figures go ahead at once", CoinWatch.writeOffFirst(KEEP));
            eq("off: owed untouched (old behaviour)", owed(), 48_000);
            // 5. early with the switch off: still no wait
            Ledger.bootAt = System.currentTimeMillis();
            check("off, early: no wait", CoinWatch.writeOffFirst(KEEP));
        } finally { System.setOut(out0); Ledger.bootAt = boot0; Ledger.Wallet.OFFLINE.clear(); CoinWatch.writtenOffFirst = false; }
        // 6. source: both start figures call it before reading the total; the clerk path keeps its old line
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        String cw = new String(Files.readAllBytes(Paths.get(dir, "CoinWatch.java")), "UTF-8");
        int r = cw.indexOf("static void rosterLine(long now)"), rw = cw.indexOf("if (!writeOffFirst()) return;", r), rt = cw.indexOf("total(null, false)", r);
        check("rosterLine: write-off before the roster total", r > 0 && rw > r && rt > rw);
        int t = cw.indexOf("static void tick(long now)"), tw = cw.indexOf("if (!writeOffFirst()) return;", t), tt = cw.indexOf("long[] t = total();", t);
        check("tick: write-off before the baseline total", t > 0 && tw > t && tt > tw);
        String led = new String(Files.readAllBytes(Paths.get(dir, "Ledger.java")), "UTF-8");
        check("clerk path keeps the old \"wrote off\" line", led.contains("static void writeOffDeadCredits() { writeOffDead(false, null); }") && led.contains("\"[Ledger] wrote off \" + String.format(\"%,d\", total) + \" gp owed to \" + n + \" names that no longer exist\""));
        System.out.println("[TestW74WriteOffFirst] DONE " + pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }
}
