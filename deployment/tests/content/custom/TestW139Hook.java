package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * item track w139 A1 batch-2 hook (-Dartisans.a1.p3b / -Dartisans.a1.p1b, default off; review the test notes).
 * Plain java (no world): java -cp "<build>;server.jar" content.custom.TestW139Hook <addons-src>/content/custom
 * Checks: flags follow their properties; the base [A1Rows] text is unchanged (judge regexes); the choose-time guard
 * passes every non-batch-2 row; ratio()/margin() on a fixed price table.
 */
public final class TestW139Hook {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW139Hook] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean p3b = Boolean.getBoolean("artisans.a1.p3b"), p1b = Boolean.getBoolean("artisans.a1.p1b");
        check("H1 W130Rows.P3B / P1B follow their properties (default off)", W130Rows.P3B == p3b && W130Rows.P1B == p1b);
        String a = new String(Files.readAllBytes(Paths.get(dir, "Artisans.java")), StandardCharsets.UTF_8);
        check("H2 Artisans.choose guard is behind A1ROWS", a.contains("if (A1ROWS && !W130Rows.marginOk(r)) continue;"));
        String w = new String(Files.readAllBytes(Paths.get(dir, "W130Rows.java")), StandardCharsets.UTF_8);
        check("H3 base [A1Rows] text kept (p3=... : rows added N, skipped N), batch-2 fields only as a suffix",
                w.contains("\" p3=\" + P3\n") || w.contains("\" p3=\" + P3\r\n"));
        if (!p3b && !p1b) {
            check("H4 flags off: stubs return no rows", W139P3b.rows().isEmpty() && W140P1b.rows().isEmpty());
        }
        Artisans.Recipe plain = W130Rows.row("COOKING", 100, "Plain", 1, 1, 200, 1);
        check("H5 a row that is not batch 2 always passes marginOk", W130Rows.marginOk(plain) && W130Rows.marginOk(null));
        Map<Integer, Integer> px = new HashMap<>();
        px.put(100, 30); px.put(200, 10); px.put(300, 50); px.put(400, 5); px.put(500, 1);
        Artisans.Recipe ok2 = W130Rows.row("COOKING", 100, "Ok2", 1, 1, 200, 1);      // 30 / 10 = 3.0
        Artisans.Recipe low = W130Rows.row("COOKING", 400, "Low", 1, 1, 200, 1);      // 5 / 10 = 0.5
        Artisans.Recipe high = W130Rows.row("COOKING", 300, "High", 1, 1, 200, 1);    // 50 / 10 = 5.0
        Artisans.Recipe unk = W130Rows.row("COOKING", 500, "Unknown", 1, 1, 200, 1);  // price 1 = unknown
        java.util.function.IntUnaryOperator f = id -> px.getOrDefault(id, 0);
        check("H6 ratio 3.0 / 0.5 / 5.0 / unknown=null",
                Math.abs(W130Rows.ratio(ok2, f) - 3.0) < 1e-9 && Math.abs(W130Rows.ratio(low, f) - 0.5) < 1e-9
                        && Math.abs(W130Rows.ratio(high, f) - 5.0) < 1e-9 && W130Rows.ratio(unk, f) == null);
        List<Artisans.Recipe> kept = W130Rows.margin(new ArrayList<>(Arrays.asList(ok2, low, high, unk)), f);
        check("H7 margin keeps [1,3] and unknown, drops < 1 and > 3", kept.size() == 2 && kept.contains(ok2) && kept.contains(unk));
        System.out.println("[TestW139Hook] done: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
