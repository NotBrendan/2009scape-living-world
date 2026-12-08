package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Random;

/**
 * w147 artisan working capital (-Dartisans.capital, W147Capital; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW147Capital <addons-src>/content/custom
 * Run bare (flag off) and with -Dartisans.capital=true. Pure rules only (loanSize, repaySize, chooseLender, split, move,
 * book json, fit) plus the Artisans wiring read from source (Artisans cannot class-init outside a world).
 */
public final class TestW147Capital {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW147Capital] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }

    /** A purse in memory; failAdd makes every add into it fail. */
    static final class P implements W147Capital.Coins {
        long b, i; boolean failAdd;
        P(long b, long i) { this.b = b; this.i = i; }
        public long bank() { return b; }
        public long pack() { return i; }
        public boolean removeBank(int n) { if (n > b) return false; b -= n; return true; }
        public boolean removePack(int n) { if (n > i) return false; i -= n; return true; }
        public boolean addBank(int n) { if (failAdd) return false; b += n; return true; }
        public boolean addPack(int n) { if (failAdd) return false; i += n; return true; }
        long sum() { return b + i; }
    }

    static final long S = W147Capital.SEED, H = W147Capital.HOUR_MS, NOW = 1_000L * H;
    /** A plain loan ask: broke cook (6 gp), cost 3,000, rich lender, nothing lent yet. */
    static long ask(long purse, long cost, long debt, long hour, long out, long day, long lender, long last) {
        return W147Capital.loanSize(true, true, purse, cost, debt, hour, out, day, true, lender, last, NOW);
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean flag = Boolean.getBoolean("artisans.capital");
        String ar = read(dir, "Artisans.java"), cap = read(dir, "W147Capital.java");

        // 0. flag and defaults
        check("ON follows -Dartisans.capital (" + flag + ")", W147Capital.ON == flag);
        check("defaults SEED 5000 perBot 5000 hour 10000 fleet 25000 day 50000 floor 500000 repay 10000",
                S == 5_000 && W147Capital.PER_BOT_CAP == 5_000 && W147Capital.HOUR_CAP == 10_000 && W147Capital.FLEET_CAP == 25_000
                        && W147Capital.DAY_CAP == 50_000 && W147Capital.LENDER_FLOOR == 500_000 && W147Capital.REPAY_LINE == 10_000);
        check("trades default COOKING; listed() case-insensitive, CRAFTING not listed",
                "COOKING".equals(W147Capital.TRADES) && W147Capital.listed("COOKING", "cooking") && W147Capital.listed("SMITHING, COOKING", "COOKING") && !W147Capital.listed("COOKING", "CRAFTING") && !W147Capital.listed("COOKING", null));

        // F. flag off identical: Artisans wiring is exactly three lines, each behind W147_CAP &&
        check("Artisans declares W147_CAP from artisans.capital", ar.contains("static final boolean W147_CAP = Boolean.getBoolean(\"artisans.capital\");"));
        int refs = 0, guarded = 0;
        for (String l : ar.split("\n")) {
            if (!l.contains("W147Capital.")) continue;
            refs++;
            int a = l.indexOf("W147_CAP && "), b = l.indexOf("W147Capital.");
            if (a >= 0 && a < b) guarded++;
        }
        check("Artisans calls W147Capital on 2 lines, both after 'W147_CAP && ' (flag off: never loads)", refs == 2 && guarded == 2);
        check(":479 shrink clause keeps the w60 clause first and appends the w147 one",
                ar.contains("if (W60_ENCH && \"CRAFTING\".equals(plan.r.trade)") && ar.contains("|| W147_CAP && W147Capital.fitToPurse(who)) W60Fire.shrinkCrafting(plan, who);"));
        int sv = ar.indexOf("W147Capital.service(bot, plan, now);"), bi = ar.indexOf("if (plan == null || !buyInputs(plan, bot)) {");
        check("service() is the line right before 'if (plan == null || !buyInputs(plan, bot))'", sv > 0 && bi > sv && ar.substring(sv, bi).split("\n").length == 2);
        check("W147Capital mints nothing (no Wallet.give/pay/credit call)", !cap.contains("Wallet.give(") && !cap.contains("Wallet.pay(") && !cap.contains("Wallet.credit("));

        // 1. loanSize gates
        check("1 flag off -> 0", W147Capital.loanSize(false, true, 6, 3_000, 0, 0, 0, 0, true, 9_000_000, -1, NOW) == 0);
        check("1 purse >= cost -> 0", ask(3_000, 3_000, 0, 0, 0, 0, 9_000_000, -1) == 0);
        check("1 purse >= SEED -> 0", ask(S, 50_000, 0, 0, 0, 0, 9_000_000, -1) == 0);
        check("1 trade not listed -> 0", W147Capital.loanSize(true, false, 6, 3_000, 0, 0, 0, 0, true, 9_000_000, -1, NOW) == 0);
        check("1 broke cook gets SEED - purse = 4994", ask(6, 3_000, 0, 0, 0, 0, 9_000_000, -1) == S - 6);

        // 2. every cap, each binding in turn
        check("2 per-bot: debt 4000 -> 1000", ask(6, 3_000, 4_000, 0, 4_000, 0, 9_000_000, -1) == 1_000);
        check("2 per-bot: debt 5000 -> 0", ask(6, 3_000, 5_000, 0, 5_000, 0, 9_000_000, -1) == 0);
        check("2 hour: lent 8000 this hour -> 2000", ask(6, 3_000, 0, 8_000, 8_000, 8_000, 9_000_000, -1) == 2_000);
        check("2 hour: lent 10000 -> 0", ask(6, 3_000, 0, 10_000, 10_000, 10_000, 9_000_000, -1) == 0);
        check("2 fleet: outstanding 23000 -> 2000", ask(6, 3_000, 0, 0, 23_000, 23_000, 9_000_000, -1) == 2_000);
        check("2 fleet: outstanding 25000 -> 0", ask(6, 3_000, 0, 0, 25_000, 25_000, 9_000_000, -1) == 0);
        check("2 day: lent 48500 today -> 1500", ask(6, 3_000, 0, 0, 0, 48_500, 9_000_000, -1) == 1_500);
        check("2 day: lent 50000 -> 0", ask(6, 3_000, 0, 0, 0, 50_000, 9_000_000, -1) == 0);
        check("2 lender floor: lender 501000 -> 1000", ask(6, 3_000, 0, 0, 0, 0, 501_000, -1) == 1_000);
        Random rnd = new Random(147);
        boolean capsOk = true;
        for (int t = 0; t < 20_000; t++) {
            long purse = rnd.nextInt(6_000), cost = rnd.nextInt(20_000), debt = rnd.nextInt(6_000), hour = rnd.nextInt(12_000), out = debt + rnd.nextInt(26_000),
                    day = rnd.nextInt(55_000), lender = 400_000 + rnd.nextInt(200_000);
            long n = ask(purse, cost, debt, hour, out, day, lender, -1);
            if (n < 0 || n > 0 && (purse + n > S || debt + n > W147Capital.PER_BOT_CAP || hour + n > W147Capital.HOUR_CAP || out + n > W147Capital.FLEET_CAP
                    || day + n > W147Capital.DAY_CAP || lender - n < W147Capital.LENDER_FLOOR)) { capsOk = false; break; }
        }
        check("2 random 20000 asks: a loan never breaks any cap and never lifts a purse over SEED", capsOk);

        // 3. lender choice
        check("3 no lender -> 0", W147Capital.loanSize(true, true, 6, 3_000, 0, 0, 0, 0, false, 0, -1, NOW) == 0);
        check("3 lender under floor -> 0", ask(6, 3_000, 0, 0, 0, 0, 499_999, -1) == 0);
        long[] purses = {8_873_591, 6, 2_894_136, 15, 499_999};
        check("3 chooseLender picks the richest", W147Capital.chooseLender(purses, 1, 500_000) == 0);
        check("3 chooseLender never the borrower", W147Capital.chooseLender(purses, 0, 500_000) == 2);
        check("3 chooseLender: all under floor -> -1", W147Capital.chooseLender(new long[]{499_999, 6, 15}, 1, 500_000) == -1);

        // 4. one loan per borrower per hour
        check("4 second ask 59 min after the loan -> 0", ask(6, 3_000, 0, 0, 0, 0, 9_000_000, NOW - 59 * 60_000L) == 0);
        check("4 ask 60 min after the loan -> lends", ask(6, 3_000, 4_994, 0, 4_994, 4_994, 9_000_000, NOW - H) == 6);

        // 5. repay path
        check("5 under REPAY_LINE -> 0", W147Capital.repaySize(5_000, 9_999) == 0);
        check("5 debt 0 -> 0", W147Capital.repaySize(0, 50_000) == 0);
        check("5 purse 12000 debt 5000 -> 5000", W147Capital.repaySize(5_000, 12_000) == 5_000);
        check("5 purse 10000 debt 7000 -> 5000 (SEED stays)", W147Capital.repaySize(7_000, 10_000) == 5_000);
        boolean rpOk = true;
        for (int t = 0; t < 20_000; t++) { long d = rnd.nextInt(30_000), p = rnd.nextInt(40_000), r = W147Capital.repaySize(d, p); if (r < 0 || r > d || r > 0 && p - r < S) { rpOk = false; break; } }
        check("5 random: repay never over the debt, never leaves the purse under SEED", rpOk);
        P cook = new P(12_000, 0), lend = new P(600_000, 0);
        long r5 = W147Capital.repaySize(4_994, cook.sum()), m5 = W147Capital.move(cook, lend, r5);
        check("5 repay move 4994 cook -> lender, pool 612000 kept", m5 == 4_994 && cook.sum() == 7_006 && lend.sum() == 604_994 && cook.sum() + lend.sum() == 612_000);

        // 6. conservation of split and move
        boolean consOk = true;
        for (int t = 0; t < 20_000; t++) {
            long bank = rnd.nextInt(100_000), pack = rnd.nextInt(100_000), n = rnd.nextInt(250_000);
            long[] s = W147Capital.split(bank, pack, n);
            if (s[0] + s[1] != Math.min(n, bank + pack) || s[0] > bank || s[1] > pack || s[0] < 0 || s[1] < 0) { consOk = false; break; }
            P a = new P(bank, pack), b = new P(rnd.nextInt(10), rnd.nextInt(10)); long before = a.sum() + b.sum();
            long mv = W147Capital.move(a, b, n);
            if (a.sum() + b.sum() != before || mv != Math.min(n, bank + pack)) { consOk = false; break; }
        }
        check("6 random split/move: b + i == n (or the purse), lender + borrower sum unchanged", consOk);
        P l6 = new P(3_000, 2_000), b6 = new P(6, 0);
        check("6 bank first then pack: 4000 = 3000 bank + 1000 pack", W147Capital.move(l6, b6, 4_000) == 4_000 && l6.b == 0 && l6.i == 1_000 && b6.b == 4_006);

        // 7. failed borrower add
        P l7 = new P(900_000, 100), b7 = new P(6, 0); b7.failAdd = true;
        long m7 = W147Capital.move(l7, b7, 4_994);
        check("7 failed add: 0 moved, coins back on the lender, pool unchanged", m7 == 0 && l7.b == 900_000 && l7.i == 100 && b7.sum() == 6);

        // 8. book round trip, fail closed, day rollover
        W147Capital.Book bk = new W147Capital.Book(); bk.roll(NOW); bk.lentToday = 9_988;
        bk.debts.put("eeveeeee61", new W147Capital.Debt("Coolgasje58", 4_994)); bk.debts.put("zoli467", new W147Capital.Debt("Coolgasje58", 4_985));
        W147Capital.Book bk2 = W147Capital.fromJson(W147Capital.toJson(bk));
        check("8 book round trip equal", bk2 != null && bk2.day == bk.day && bk2.lentToday == 9_988 && bk2.debts.size() == 2 && bk2.debt("Eeveeeee61") == 4_994 && "Coolgasje58".equals(bk2.debts.get("zoli467").lender) && bk2.outstanding() == 9_979);
        check("8 unreadable json -> null (fail closed)", W147Capital.fromJson("{not json") == null && W147Capital.fromJson("{\"day\":1}") == null && W147Capital.fromJson("{\"day\":1,\"lentToday\":0,\"debts\":{\"x\":{\"lender\":\"y\",\"gp\":-5}}}") == null);
        check("8 empty book reads", W147Capital.fromJson("{\"day\":3,\"lentToday\":0,\"debts\":{}}") != null);
        bk.roll(NOW + 12 * H / 24); boolean same = bk.lentToday == 9_988;
        bk.roll(NOW + 25 * H); check("8 day rollover resets lentToday only, debts kept", same && bk.lentToday == 0 && bk.outstanding() == 9_979 && bk.debts.size() == 2);
        check("8 W147Capital.service fails closed: 'if (b == null) return;' before any move", cap.indexOf("if (b == null) return; // fail closed") > 0 && cap.indexOf("if (b == null) return; // fail closed") < cap.indexOf("move(coins("));

        // 9. an unspawned borrower's debt still counts
        W147Capital.Book bk9 = new W147Capital.Book(); bk9.debts.put("ghost", new W147Capital.Debt("Coolgasje58", 5_000));
        for (int i = 0; i < 4; i++) bk9.debts.put("g" + i, new W147Capital.Debt("Coolgasje58", 5_000));
        check("9 ghost debts count: outstanding 25000 -> a new cook gets 0", bk9.outstanding() == 25_000 && ask(6, 3_000, 0, 0, bk9.outstanding(), 0, 9_000_000, -1) == 0);

        // 10. ping-pong: 1000 random lend/repay steps through the pure rules
        P lender = new P(2_000_000, 0); P[] cooks = {new P(6, 0), new P(15, 0), new P(98, 0)};
        long[] debt = new long[3], last = {-1, -1, -1}; long out = 0, pool0 = lender.sum() + cooks[0].sum() + cooks[1].sum() + cooks[2].sum(), maxOut = 0, now = NOW, hourLent = 0, hb = now / H, dayLent = 0;
        boolean ppOk = true;
        for (int t = 0; t < 1_000; t++) {
            now += rnd.nextInt(20) * 60_000L; if (now / H != hb) { hb = now / H; hourLent = 0; }
            int c = rnd.nextInt(3);
            if (rnd.nextBoolean()) { long sale = rnd.nextInt(8_000); P buyer = new P(sale, 0); W147Capital.move(buyer, cooks[c], sale); pool0 += sale; } // sales from outside the pool
            else { long spend = Math.min(cooks[c].b, rnd.nextInt(6_000)); if (cooks[c].removeBank((int) spend)) pool0 -= spend; } // input spend leaves the pool (cooks hold bank coins only here)
            long rp = W147Capital.repaySize(debt[c], cooks[c].sum());
            if (rp > 0) { long m = W147Capital.move(cooks[c], lender, rp); debt[c] -= m; out -= m; }
            else {
                long n = W147Capital.loanSize(true, true, cooks[c].sum(), 3_000, debt[c], hourLent, out, dayLent, true, lender.sum(), last[c], now);
                if (n > 0) { long m = W147Capital.move(lender, cooks[c], n); debt[c] += m; out += m; hourLent += m; dayLent += m; last[c] = now; }
            }
            maxOut = Math.max(maxOut, out);
            long pool = lender.sum() + cooks[0].sum() + cooks[1].sum() + cooks[2].sum();
            if (pool != pool0 || out > W147Capital.FLEET_CAP || hourLent > W147Capital.HOUR_CAP || lender.sum() < W147Capital.LENDER_FLOOR) { ppOk = false; break; }
        }
        check("10 ping-pong 1000 steps: outstanding <= FLEET_CAP (max " + maxOut + "), hour cap kept, pool moves only by outside sales/spend", ppOk);

        // 12. review 12-06: a MISMATCH or a failed save halts lending
        W147Capital.halted = false;
        check("12 noteMove equal pool -> true, not halted", W147Capital.noteMove(9_000, 9_000) && !W147Capital.halted);
        check("12 noteMove MISMATCH -> halted", !W147Capital.noteMove(9_000, 8_999) && W147Capital.halted);
        W147Capital.halted = false;
        check("12 noteSave ok -> not halted", W147Capital.noteSave(true) && !W147Capital.halted);
        check("12 noteSave failed -> halted", !W147Capital.noteSave(false) && W147Capital.halted);
        W147Capital.halted = false;
        int lo2 = cap.indexOf("// 2. a loan"), hl = cap.indexOf("if (halted) return;"), mv2 = cap.indexOf("move(coins(lender), coins(bot)");
        check("12 service: 'if (halted) return;' after '// 2. a loan' and before the loan move", lo2 > 0 && hl > lo2 && mv2 > hl);
        check("12 both moves run noteMove; save() failure runs noteSave(false)", cap.split(java.util.regex.Pattern.quote("long after = pool(); noteMove(before, after);"), -1).length == 3 && cap.contains("noteSave(false);"));

        // 11. fit
        check("11 fit: flag off -> false even with a debt", !W147Capital.fit(false, 5_000, true));
        check("11 fit: on, no debt, no loan -> false", !W147Capital.fit(true, 0, false));
        check("11 fit: on and a debt -> true; on and lent this plan -> true", W147Capital.fit(true, 1, false) && W147Capital.fit(true, 0, true));
        check("11 fitToPurse(null) false", !W147Capital.fitToPurse(null));

        System.out.println("[TestW147Capital] " + pass + " passed, " + fail + " failed (flag " + flag + ")");
        System.exit(fail == 0 ? 0 : 1);
    }
}
