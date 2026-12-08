package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w141 plank supply (-Dbots.con.plankSupply, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW141Plank <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.con.plankSupply=true. Pure rules (W141Plank, W46Con) are called; the W46 wiring is read
 * from the source.
 */
public final class TestW141Plank {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW141Plank] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String hk = read(dir, "W46Hooks.java"), con = read(dir, "W46Con.java"), w = read(dir, "W141Plank.java");
        boolean on = Boolean.getBoolean("bots.con.plankSupply");
        boolean knob = System.getProperty("bots.con.ladder.reserve") != null || System.getProperty("bots.con.plankSupply.reserve") != null;
        System.out.println("[TestW141Plank] flag: plankSupply=" + on);

        // ---------------------------------------------------------------- flag and defaults
        check("F1 W141Plank.ON follows its property (default off)", W141Plank.ON == on && "bots.con.plankSupply".equals(W141Plank.FLAG));
        check("F2 W46Con.RESERVE: 5,000 flag off, 2,500 flag on (unless a reserve knob is set)", knob || W46Con.RESERVE == (on ? 2_500L : 5_000L));
        check("F3 defaults: reach 1500, 1200 ms a tile", W141Plank.REACH == 1_500 && W141Plank.MS_PER_TILE == 1_200 || System.getProperty("bots.con.plankSupply.reach") != null);

        // ---------------------------------------------------------------- pure rules
        check("R1 reach: base when off, at least the base and REACH when on", W141Plank.reach(false, 300) == 300 && W141Plank.reach(true, 300) == Math.max(300, W141Plank.REACH)
                && W141Plank.reach(true, 99_999) == 99_999);
        check("R2 deadline: never below the old clock, grows with distance, capped", W141Plank.deadline(10, false, 480_000) == 480_000
                && W141Plank.deadline(1_000, false, 480_000) > 480_000 && W141Plank.deadline(1_000, false, 480_000) <= W141Plank.MAX_MS
                && W141Plank.deadline(1e9, false, 480_000) == W141Plank.MAX_MS && W141Plank.deadline(1e9, true, 180_000) == W141Plank.FAST_MAX_MS
                && W141Plank.deadline(-5, false, 480_000) == 480_000);
        // the purse wall (diagnosis): no house -> 2,000 more; 10 sawn plain planks ~ 1,150 gp
        long need = 1_150;
        long poorFloor = 5_000 + 2_000 + need; // flag off: about 8,150 gp
        check("R3 flag off the purse wall stands: 8,000 gp and no house gives under 10 sawn planks of budget", on || W46Con.budget(8_000, 2_000, 10_000) < need);
        check("R4 flag on a 6,000 gp bot with no house can afford 10 sawn planks; 4,000 gp cannot", !on || knob || W46Con.budget(6_000, 2_000, 10_000) >= need && W46Con.budget(4_000, 2_000, 10_000) < need);
        check("R5 every other cap holds flag on: RUN_CAP, a quarter of the purse, the hour", W46Con.budget(1_000_000, 0, 10_000) <= W46Con.RUN_CAP
                && W46Con.budget(8_000, 0, 10_000) <= 8_000 * W46Con.PURSE_PCT / 100 && W46Con.budget(1_000_000, 0, 500) <= 500 && W46Con.budget(0, 0, 10_000) == 0);
        check("R6 poorFloor flag off is above every live trip purse seen (8,131 gp)", poorFloor > 8_131);

        // ---------------------------------------------------------------- miss reasons
        int a0 = W141Plank.atGE, p0 = W141Plank.poor, n0 = W141Plank.none;
        W141Plank.miss(true, false, 0); W141Plank.miss(false, true, 9_999); W141Plank.miss(false, false, 500); W141Plank.miss(false, false, 3_000);
        check("M1 miss: a refused walk is geTrip's; at the Exchange, poor and none counted apart", W141Plank.atGE == a0 + 1 && W141Plank.poor == p0 + 1 && W141Plank.none == n0 + 1);
        check("M2 the tally names the flag", W141Plank.line().startsWith(" w141=[plankSupply reach="));

        // ---------------------------------------------------------------- wiring (source)
        check("W1 W46Con.RESERVE reads W141Plank only for its default", con.contains("static final long RESERVE = Math.max(0, Long.getLong(FLAG + \".reserve\", W141Plank.ON ? W141Plank.RESERVE : 5_000L));"));
        check("W2 the W46 tally adds the w141 part only flag on", con.contains(".append(W141Plank.ON ? W141Plank.line() : \"\")"));
        check("W3 geTrip keeps the old reach check verbatim flag off", hk.contains("if (!W141Plank.ON) { if (bot.getLocation().getZ() != 0 || bot.getLocation().getDistance(SmartAdventurers.GRAND_EXCHANGE) > W46Con.TRIP_REACH) return false; }"));
        int refs = 0, guarded = 0;
        for (String line : hk.split("\n")) if (line.contains("W141Plank.")) { refs++; if (line.contains("W141Plank.ON") || line.trim().startsWith("else if (")) guarded++; }
        check("W4 every W141Plank line in W46Hooks sits behind W141Plank.ON (or the else of the !ON check): " + guarded + "/" + refs, refs == 6 && guarded == refs);
        check("W5 W141Plank is world-free and moves no coins", !w.contains("import ") && !w.contains("Random") && !w.contains("Wallet") && !w.contains("Ledger") && count(w, "Boolean.getBoolean(") == 1);
        check("W6 W46Hooks still buys only through Ledger.consume / payFee (no new money path)", count(hk, "Ledger.consume(") == 2 && count(hk, "Ledger.Wallet.payFee(p,") == 2);

        System.out.println("[TestW141Plank] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
