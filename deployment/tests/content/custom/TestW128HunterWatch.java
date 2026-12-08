package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w128 (-Dbots.hunter.watchFix, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW128HunterWatch <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.hunter.watchFix=true. Pure rules are called; the Hunter.tick0 hook is read from the source.
 */
public final class TestW128HunterWatch {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW128HunterWatch] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String h = read(dir, "Hunter.java"), w = read(dir, "W128HunterWatch.java"), wd = read(dir, "Watchdog.java");
        boolean on = Boolean.getBoolean("bots.hunter.watchFix");
        System.out.println("[TestW128HunterWatch] flag: watchFix=" + on);

        check("F1 ON follows its property (default off)", W128HunterWatch.ON == on);
        check("F2 counters start at 0", W128HunterWatch.kept == 0 && W128HunterWatch.outside == 0 && W128HunterWatch.noKit == 0 && W128HunterWatch.hour == -1 && W128HunterWatch.BOTS.isEmpty());
        W128HunterWatch.keep(null, null, 1L);
        check("F3 keep(null) is a no-op in both states", W128HunterWatch.kept == 0 && W128HunterWatch.outside == 0 && W128HunterWatch.hour == -1);
        check("F4 cap = RUN_MS + 10 min, box = RADIUS + 3", W128HunterWatch.CAP_MS == Hunter.RUN_MS + 600_000L && W128HunterWatch.BOX == Hunter.RADIUS + 3);

        // ---------------------------------------------------------------- waiting rule
        long cap = W128HunterWatch.CAP_MS;
        check("R1 hunting with a snare out at the spot = waiting", W128HunterWatch.waiting(Hunter.HUNT, 1, 2.0, 5 * 60_000L, cap));
        check("R2 collecting with a snare out = waiting", W128HunterWatch.waiting(Hunter.COLLECT, 2, 7.9, 21 * 60_000L, cap));
        check("R3 no trap laid = not waiting (the normal Watchdog)", !W128HunterWatch.waiting(Hunter.HUNT, 0, 1.0, 60_000L, cap));
        check("R4 walking or banking = not waiting", !W128HunterWatch.waiting(Hunter.WALK, 1, 1.0, 60_000L, cap) && !W128HunterWatch.waiting(Hunter.BANK, 1, 1.0, 60_000L, cap));
        check("R5 outside the spot box = not waiting", !W128HunterWatch.waiting(Hunter.HUNT, 1, W128HunterWatch.BOX + 0.1, 60_000L, cap) && W128HunterWatch.waiting(Hunter.HUNT, 1, W128HunterWatch.BOX, 60_000L, cap));
        check("R6 past the cap (a stuck COLLECT) = not waiting", !W128HunterWatch.waiting(Hunter.COLLECT, 1, 1.0, cap + 1, cap) && W128HunterWatch.waiting(Hunter.COLLECT, 1, 1.0, cap, cap));
        check("R7 negative hunt time = not waiting", !W128HunterWatch.waiting(Hunter.HUNT, 1, 1.0, -1, cap));

        check("K1 fix1 no trap out and no snare = no kit", W128HunterWatch.noKit(0, 0));
        check("K2 a trap out or a snare held = kit", !W128HunterWatch.noKit(1, 0) && !W128HunterWatch.noKit(0, 1) && !W128HunterWatch.noKit(2, 3));

        // ---------------------------------------------------------------- hour line
        long t0 = 500L * 3_600_000L + 10;
        check("H1 first hour prints nothing", W128HunterWatch.count("a", true, t0) == null && W128HunterWatch.count("a", true, t0 + 1) == null
                && W128HunterWatch.count("b", true, t0 + 2) == null && W128HunterWatch.count("c", false, t0 + 3) == null);
        W128HunterWatch.noKitEnd(); W128HunterWatch.noKitEnd();
        String o = W128HunterWatch.count("a", false, t0 + 3_600_000L);
        check("H2 next hour prints the last hour and resets", "[HunterWatch] hour: kept=3 bots=2 outside=1 noKit=2".equals(o) && W128HunterWatch.kept == 0 && W128HunterWatch.noKit == 0 && W128HunterWatch.outside == 1 && W128HunterWatch.BOTS.isEmpty());
        check("H3 line form", "[HunterWatch] hour: kept=7 bots=4 outside=0 noKit=5".equals(W128HunterWatch.line(7, 4, 0, 5)));

        // ---------------------------------------------------------------- wiring (source)
        String hook = "if (W128HunterWatch.ON) W128HunterWatch.keep(p, r, now);";
        check("W1 one guarded hook in Hunter.tick0, after the logged-out check", count(h, hook) == 1 && count(h, "W128HunterWatch.") == 5
                && h.contains("if (!p.isActive()) { end(r, \"logged out\"); return false; }\n            " + hook));
        String kit = "if (W128HunterWatch.ON && W128HunterWatch.noKit(have, p.getInventory().getAmount(item))) { W128HunterWatch.noKitEnd(); r.phase = COLLECT; return; }";
        check("W1b fix1: one guarded no-kit line in Hunter.hunt, before the wait-for-a-catch return", count(h, kit) == 1
                && h.contains("int have = traps(p).size(), item = trapItem(r.kind);\n        " + kit) && h.indexOf(kit) < h.indexOf("return; // wait for a catch"));
        check("W2 Watchdog.java untouched by w128", !wd.contains("W128"));
        check("W3 keep returns at once when off; one print", w.contains("if (!ON || p == null || r == null) return;") && count(w, "System.out.println") == 1);
        check("W4 no coin or item movement", !w.contains("Wallet.pay(") && !w.contains("Ledger.consume(") && !w.contains("getBank()") && !w.contains("getInventory()") && !w.contains("TRAPS.merge"));

        System.out.println("[TestW128HunterWatch] " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
