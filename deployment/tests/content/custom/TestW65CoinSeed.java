package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * w65 item 1: the CoinWatch baseline waits for a coin seed (-Dsmartbots.seed.coins) so a seeded scenario world does not take a
 * pre-seed baseline and ALARM on the purse reset (gems2/potions2, next.md 2026-11-26 4:50 PM EST). Plain java, no world.
 * args[0] = the content/custom source dir (run-units.sh default). Checks:
 *   D:  defaults: the hold is on by default but Seed is off here (no seed flags), cap 60 min.
 *   N:  no coin seed (seedCoins -1): never holds, whatever the counts (live and every unseeded farm world).
 *   H:  coin seed 4500, 12 of 48 seeded at minute 5: holds; 47 of 48: holds; 48 of 48: released; 0 coins (broke seed) also holds.
 *   T:  a bot that never spawns: released at the cap (60 min), held one ms before.
 *   R:  the gems2 shape: a 48-bot roster seeded one bot a minute -> the baseline minute is the one where the last bot is seeded.
 *   S:  source: the hold sits before baselineReady in tick, only under Seed.ON && Seed.COINS >= 0 and the kill switch.
 * Prints one PASS/FAIL line per check and "[TestW65CoinSeed] DONE n pass, m fail"; exit code 1 on any fail.
 */
public class TestW65CoinSeed {
    static int pass, fail;
    static final long MIN = 60_000L;
    static void check(String what, boolean ok) { if (ok) pass++; else fail++; System.out.println("[TestW65CoinSeed] " + (ok ? "PASS " : "FAIL ") + what); }

    public static void main(String[] args) throws Exception {
        check("D defaults: seedBaseline " + CoinWatch.SEED_BASE + " (expect true), cap " + CoinWatch.SEED_MAX_MS / MIN + " min (expect 60), Seed.ON " + Seed.ON + " (expect false), Seed.COINS " + Seed.COINS + " (expect -1)",
                CoinWatch.SEED_BASE && CoinWatch.SEED_MAX_MS == 60 * MIN && !Seed.ON && Seed.COINS == -1);

        boolean n = false;
        for (int seeded = 0; seeded <= 60; seeded += 12) for (long m = 0; m <= 120; m += 30) n |= CoinWatch.seedHold(-1, seeded, 48, m * MIN, 60 * MIN);
        check("N no coin seed: never holds", !n);

        check("H coin seed 4500: 12/48 holds, 47/48 holds, 48/48 and 49/48 released; a 0-coin seed holds too",
                CoinWatch.seedHold(4500, 12, 48, 5 * MIN, 60 * MIN) && CoinWatch.seedHold(4500, 47, 48, 5 * MIN, 60 * MIN)
                        && !CoinWatch.seedHold(4500, 48, 48, 5 * MIN, 60 * MIN) && !CoinWatch.seedHold(4500, 49, 48, 5 * MIN, 60 * MIN)
                        && CoinWatch.seedHold(0, 12, 48, 5 * MIN, 60 * MIN));

        check("T a bot that never spawns: held at 60 min - 1 ms, released at 60 min",
                CoinWatch.seedHold(4500, 47, 48, 60 * MIN - 1, 60 * MIN) && !CoinWatch.seedHold(4500, 47, 48, 60 * MIN, 60 * MIN));

        int at = -1;
        for (int m = 5; m <= 120 && at < 0; m++) if (!CoinWatch.seedHold(4500, Math.min(48, m), 48, m * MIN, 60 * MIN)) at = m;
        check("R 48-bot roster seeded one a minute: released at minute " + at + " (expect 48, the last bot's seed)", at == 48);

        if (args.length > 0) {
            String s = new String(Files.readAllBytes(Paths.get(args[0], "CoinWatch.java")), StandardCharsets.UTF_8);
            int tick = s.indexOf("static void tick(long now)"), hold = s.indexOf("if (SEED_BASE && Seed.ON && Seed.COINS >= 0)", tick), ready = s.indexOf("String ready = baselineReady(", tick), base = s.indexOf("log(\"baseline \"", tick);
            check("S source: hold at " + hold + " after tick " + tick + ", before baselineReady " + ready + " and the baseline line " + base, tick > 0 && hold > tick && ready > hold && base > ready);
        } else System.out.println("[TestW65CoinSeed] SKIP S (no source dir given)");

        System.out.println("[TestW65CoinSeed] DONE " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
