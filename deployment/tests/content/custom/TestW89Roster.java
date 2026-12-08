package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Random;

/**
 * w89 equal roster (-Dsmartbots.seed.rng, farm only, default off). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW89Roster <addons-src>/content/custom
 * Run bare (off: spawn draws from SmartAdventurers.RNG exactly as t98) and with
 * -Dsmartbots.seed.rng=4242 -Dtest.tickprobe=true -Dfarm.gamePort=43601 -D2009scape.bindAddress=127.0.0.1 (on).
 */
public final class TestW89Roster {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW89Roster] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static String body(String src, String start, String end) { int i = src.indexOf(start); int j = i < 0 ? -1 : src.indexOf(end, i + start.length()); return i < 0 || j < 0 ? "" : src.substring(i, j); }
    static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    static long[] draws(Random r) { long[] d = new long[8]; for (int i = 0; i < d.length; i++) d[i] = r.nextInt(1_000_000); return d; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sa = read(dir, "SmartAdventurers.java"), w = read(dir, "W89Roster.java");
        String raw = System.getProperty("smartbots.seed.rng");
        boolean farm = Seed.allowed(Boolean.getBoolean("test.tickprobe"), System.getProperty("farm.gamePort"), System.getProperty("2009scape.bindAddress"));
        boolean on = raw != null && !raw.trim().isEmpty() && farm;

        // F: the flag
        check("F ON=" + W89Roster.ON + " follows -Dsmartbots.seed.rng=" + raw + " AND the farm guard (" + farm + "); " + W89Roster.bootLine(),
                W89Roster.ON == on && (on ? W89Roster.bootLine().startsWith("[W89] roster seeded: smartbots.seed.rng=") : !W89Roster.bootLine().contains("seeded")));
        check("F parse: unset/blank/garbage = null, numbers parse", W89Roster.parse(null) == null && W89Roster.parse(" ") == null
                && W89Roster.parse("x1") == null && W89Roster.parse("4242") == 4242L && W89Roster.parse(" -7 ") == -7L);
        check("F live guard: a seed on a non-farm JVM stays off", !Seed.allowed(false, "43601", "127.0.0.1") && !Seed.allowed(true, null, "127.0.0.1")
                && !Seed.allowed(true, "43601", "0.0.0.0") && w.contains("static final boolean ON = SEED != null && Seed.ALLOWED;"));

        // O: off = today's behaviour (the shared RNG itself, no draw taken, engine untouched)
        Random shared = new Random(1);
        if (!on) {
            int s0 = W89Roster.slots, e0 = W89Roster.engineSeeds;
            Random got = W89Roster.rng(shared, 3, false);
            W89Roster.engine(got);
            check("O off: rng() returns the shared RNG (same object), no slot counted, engine not re-seeded",
                    got == shared && W89Roster.slots == s0 && W89Roster.engineSeeds == e0);
            check("O off: the shared stream is not advanced by rng()/engine()", got.nextLong() == new Random(1).nextLong());
            Random s2 = new Random(2);
            check("O off (fix1): split() returns the same object, base() = null, neither draws", W89Roster.split(s2) == s2 && W89Roster.base(s2) == null
                    && s2.nextLong() == new Random(2).nextLong());
        } else {
            Random a = W89Roster.rng(shared, 3, false), b = W89Roster.rng(shared, 3, false), c = W89Roster.rng(shared, 4, false), h = W89Roster.rng(shared, 3, true);
            check("N on: a slot stream is its own Random (not the shared one), the same slot twice = the same draws",
                    a != shared && b != shared && java.util.Arrays.equals(draws(a), draws(b)));
            check("N on: next slot and the high-tier slot differ", !java.util.Arrays.equals(draws(W89Roster.rng(shared, 3, false)), draws(c))
                    && !java.util.Arrays.equals(draws(W89Roster.rng(shared, 3, false)), draws(h)));
            int e0 = W89Roster.engineSeeds;
            W89Roster.engine(W89Roster.rng(shared, 5, false)); int x = core.tools.RandomFunction.RANDOM.nextInt(1_000_000);
            W89Roster.engine(W89Roster.rng(shared, 5, false)); int y = core.tools.RandomFunction.RANDOM.nextInt(1_000_000);
            check("N on: engine() re-seeds RandomFunction.RANDOM from the slot stream (same slot = same engine draw " + x + "/" + y + ")",
                    x == y && W89Roster.engineSeeds == e0 + 2 && W89Roster.engineFails == 0);
            // fix1: a name retry (any number of draws on the name stream) must not shift the slot's later draws
            Random p1 = W89Roster.rng(shared, 9, false), p2 = W89Roster.rng(shared, 9, false);
            Random n1 = W89Roster.split(p1), n2 = W89Roster.split(p2);
            for (int i = 0; i < 17; i++) n1.nextInt(99); // arm 1: a name taken, many retries; arm 2: none
            check("N on (fix1): split() is a separate stream; name draws do not shift the parent's level draws",
                    n1 != p1 && java.util.Arrays.equals(draws(p1), draws(p2)));
        }
        // fix1: the base name comes from the list by the name stream (pure)
        {
            java.util.List<String> l = java.util.Arrays.asList("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf");
            String a = W89Roster.pickBase(l, new Random(W89Roster.mix(4242, 3, false))), b = W89Roster.pickBase(l, new Random(W89Roster.mix(4242, 3, false)));
            check("B pickBase: same stream = same base (" + a + "), from the list", a.equals(b) && l.contains(a));
        }
        // P: pure mix (both runs)
        check("P mix: deterministic, slot- and tier-sensitive, seed-sensitive", W89Roster.mix(4242, 7, false) == W89Roster.mix(4242, 7, false)
                && W89Roster.mix(4242, 7, false) != W89Roster.mix(4242, 8, false) && W89Roster.mix(4242, 7, false) != W89Roster.mix(4242, 7, true)
                && W89Roster.mix(4242, 7, false) != W89Roster.mix(4343, 7, false));

        // S: wiring (source)
        String sp = body(sa, "    static void spawn() {", "    /** E27:"), sh = body(sa, "    static void spawnHigh() {", "    static ");
        check("S spawn(): first line takes the slot stream, every draw uses it, engine seeded right before the assembler, name from it",
                sp.contains("final Random R = W89Roster.rng(RNG, spawned, false);") && !sp.contains("RNG.") && count(sp, "R.nextInt(") >= 8
                        && sp.contains("W89Roster.engine(R); AIPlayer bot = new CombatBotAssembler().MeleeAdventurer(tier, start);") && sp.contains("final Random N = W89Roster.split(R);") && sp.contains("humanName(bot, N, W89Roster.base(N));"));
        check("S spawnHigh(): the same (high slots apart)", sh.contains("final Random R = W89Roster.rng(RNG, spawnedHigh, true);") && !sh.contains("RNG.")
                && sh.contains("W89Roster.engine(R); AIPlayer bot = new CombatBotAssembler().MeleeAdventurer(CombatBotAssembler.Tier.HIGH, start);") && sh.contains("final Random N = W89Roster.split(R);") && sh.contains("humanName(bot, N, W89Roster.base(N));"));
        check("S humanName(bot) = humanName(bot, RNG); the picker takes r", sa.contains("static void humanName(AIPlayer bot) { humanName(bot, RNG); }")
                && sa.contains("String n = pickHumanName(base, SmartAdventurers::nameTaken, r);") && count(sa, "W89Roster.") == 8
                && sa.contains("static void humanName(AIPlayer bot, Random r) { humanName(bot, r, null); }") && sa.contains("String base = seedBase != null ? seedBase :"));
        check("S W89Roster touches no wallet, ledger, save or switch", !w.contains("Ledger") && !w.contains("Wallet") && !w.contains("switches.json") && !w.contains("save("));

        System.out.println("[TestW89Roster] " + pass + " passed, " + fail + " failed (" + (on ? "on" : "off") + ")");
        System.exit(fail == 0 ? 0 : 1);
    }
}
