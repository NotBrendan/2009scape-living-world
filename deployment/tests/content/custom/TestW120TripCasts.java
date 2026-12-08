package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w120 (-Dbots.magic.tripCasts, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW120TripCasts <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.magic.tripCasts=true. Pure rules (W120TripCasts) are called; the SmartAdventurers
 * wiring is read from the source (supplyNeeds needs a world).
 */
public final class TestW120TripCasts {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW120TripCasts] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static String body(String src, String sig) { int i = src.indexOf(sig); if (i < 0) return ""; int j = src.indexOf("\n        }\n", i); return j < 0 ? src.substring(i) : src.substring(i, j); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String a = read(dir, "SmartAdventurers.java").replace("\r\n", "\n"), w = read(dir, "W120TripCasts.java").replace("\r\n", "\n");
        boolean on = Boolean.getBoolean("bots.magic.tripCasts");
        System.out.println("[TestW120TripCasts] flag: tripCasts=" + on);

        check("F1 ON follows its property (default off)", W120TripCasts.ON == on);
        check("F2 counters start at 0", W120TripCasts.RAISED.get() == 0 && W120TripCasts.SAME.get() == 0 && W120TripCasts.CAPPED.get() == 0 && W120TripCasts.BOOKED_GP.get() == 0);
        check("F3 cap default 8,000 gp/h", W120TripCasts.PER_HOUR == Long.getLong("bots.magic.tripCasts.perHour", 8_000L));

        // ---------------------------------------------------------------- pure rules
        check("R1 base = the old line: 925 gp budget / 7 gp = 132; 2,000 / 7 capped 150; 100 / 7 floor 40", W120TripCasts.baseCasts(925, 7) == 132 && W120TripCasts.baseCasts(2_000, 7) == 150 && W120TripCasts.baseCasts(100, 7) == 40);
        boolean same = true;
        for (long coins = 300; coins < 20_000; coins += 37) for (long cc = 1; cc < 40; cc += 3) { long b = Math.max(0, (coins - 300) / 4); if (W120TripCasts.baseCasts(b, cc) != (int) Math.max(40, Math.min(150, b / cc))) same = false; }
        check("R2 baseCasts equals max(40, min(150, b / cc)) over a grid", same);
        check("R3 want: purse 3,700 / 2 / 7 = 264; 10,000 / 7 capped 300; 300 / 7 floor 40", W120TripCasts.wantCasts(3_700, 7) == 264 && W120TripCasts.wantCasts(10_000, 7) == 300 && W120TripCasts.wantCasts(300, 7) == 40);
        boolean ge = true;
        for (long purse = 0; purse < 20_000; purse += 41) for (long cc = 1; cc < 40; cc += 3) if (W120TripCasts.wantCasts(purse, cc) < W120TripCasts.baseCasts(purse / 4, cc)) ge = false;
        check("R4 want is never below base (same purse)", ge);
        check("R5 negative purse / zero price safe", W120TripCasts.wantCasts(-50, 0) == 40 && W120TripCasts.baseCasts(-1, 0) == 40);
        check("R6 extra cost: (264-132) x 7 = 924; want <= base = 0", W120TripCasts.extraCost(132, 264, 7) == 924 && W120TripCasts.extraCost(150, 120, 7) == 0);
        long t0 = 9L * 3_600_000L + 10, cap = W120TripCasts.PER_HOUR;
        check("R7 hour book: cap-1 then 1 fit, 1 more refused and counted", W120TripCasts.book(t0, cap - 1) && W120TripCasts.book(t0 + 5, 1) && !W120TripCasts.book(t0 + 9, 1) && W120TripCasts.CAPPED.get() == 1 && W120TripCasts.BOOKED_GP.get() == cap);
        check("R8 next clock hour: the book resets", W120TripCasts.book(t0 + 3_600_000L, 1) && W120TripCasts.hourUsed(t0 + 3_600_000L) == 1 && W120TripCasts.hourUsed(t0) == 0 && W120TripCasts.BOOKED_GP.get() == cap + 1);
        String ln = W120TripCasts.line("Not Ice", 8, 132, 264, 7, 924, 924);
        check("R9 line form (names with spaces)", ln.startsWith("[TripCasts] Not Ice casts 132->264 spell=8 castGp=7 extraGp=924 hour=924/" + cap + " raised="));
        check("R10 capped line form", W120TripCasts.cappedLine("Not Ice", 1, 40, 80, 280, 7_900).startsWith("[TripCasts] capped Not Ice casts 40 (wanted 80) spell=1 extraGp=280 hour=7900/"));

        // ---------------------------------------------------------------- wiring (source)
        String need = body(a, "List<int[]> supplyNeeds() {");
        check("W1 supplyNeeds: one guarded hook right after the old casts line", count(a, "if (W120TripCasts.ON) casts = w120Casts(s, cc, purse, casts);") == 1
                && need.contains("int casts = (int) Math.max(40, Math.min(150, b / cc));\n                if (W120TripCasts.ON) casts = w120Casts(s, cc, purse, casts);"));
        check("W2 start(): per-trip reset guarded", count(a, "if (W120TripCasts.ON) w120Spell = -1;") == 1 && body(a, "void start(Job job) {").contains("if (W120TripCasts.ON) w120Spell = -1;"));
        String wc = body(a, "int w120Casts(int[] s, long cc, long purse, int base) {");
        check("W3 w120Casts books before it raises, keeps base on a refusal", wc.indexOf("W120TripCasts.book(") > 0 && wc.indexOf("W120TripCasts.book(") < wc.indexOf("w120Granted = want") && wc.contains("cappedLine(") && wc.contains("return base; }"));
        check("W4 no coin call in the w120 code", !wc.contains("Wallet") && !wc.contains("Ledger") && !w.contains("Wallet.pay(") && !w.contains("Wallet.coins(") && !w.contains("Ledger.consume(") && !w.contains("import core"));
        int refs = count(a, "W120TripCasts.");
        int guarded = count(a, "if (W120TripCasts.ON)");
        check("W5 SmartAdventurers names W120TripCasts only in the 2 guarded hooks and w120Casts (" + refs + " refs, " + guarded + " guards)", guarded == 2 && refs == count(wc, "W120TripCasts.") + 2);
        check("W6 the old base line is unchanged (150 cap, quarter budget)", a.contains("long supplyBudget() { return Math.max(0, (Ledger.Wallet.coins(bot) - 300) / 4); }") && count(a, "Math.min(150, b / cc)") == 1);

        System.out.println("[TestW120TripCasts] TOTAL " + pass + "/" + (pass + fail) + (fail == 0 ? " PASS" : " FAIL"));
        if (fail > 0) System.exit(1);
    }
}
