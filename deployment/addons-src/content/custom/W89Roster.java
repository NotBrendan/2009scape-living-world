package content.custom;

import java.util.Random;

/**
 * w89 (farm only, default off): an equal roster for a farm A/B pair.
 *
 *   -Dsmartbots.seed.rng=<long>   each NEW bot SmartAdventurers.spawn / spawnHigh makes (the remembered profiles already come
 *                                 back the same) draws its tile, veteran roll, levels, wallet, trade, home and name from
 *                                 new Random(mix(seed, slot)), and the engine's RandomFunction.RANDOM is re-seeded from it
 *                                 just before CombatBotAssembler builds the body (combat levels, the assembler's name pick).
 *                                 Two arms with the same seed spawn the same bots in the same order.
 *
 * Why (the test notes): queue pairs q151/q151b ran 70 bots each, but only the 24 restored profiles were the same
 * bots: the 46 new ones came from SmartAdventurers.RNG = new Random(), so each arm had its own 46 (0 of 35 shared in ab87,
 * which passed -Dsmartbots.seed.rng=4242 believing it equalised them: t98 never read the flag). The q151 kill gap sat
 * entirely in those arm-only bots.
 *
 * Farm worlds only: Seed.ALLOWED (test.tickprobe + farm.gamePort + 127.0.0.1 bind). Unset or not a farm world = off,
 * and spawn() uses SmartAdventurers.RNG exactly as before. Gear the assembler picks with kotlin's Random.Default or its own
 * new Random() is not covered (logged as a known limit, not a failure).
 */
final class W89Roster {
    private W89Roster() { }

    static final String FLAG = "smartbots.seed.rng";
    static final Long SEED = parse(System.getProperty(FLAG));
    static final boolean ON = SEED != null && Seed.ALLOWED;
    static volatile int slots, engineSeeds, engineFails, names, nameFails;
    private static volatile java.util.List<String> NAMES; // botnames.txt in file order, read once (on only)
    static { if (SEED != null) System.out.println(bootLine()); } // one line at the first spawn; nothing printed with the flag unset

    static Long parse(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return null; }
    }

    /** The same slot under the same seed gives the same stream; high-tier slots are kept apart from the others. */
    static long mix(long seed, int slot, boolean high) {
        long z = seed * 0x9E3779B97F4A7C15L + (2L * slot + (high ? 1 : 0)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L; z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** The spawn stream for this slot, or the shared RNG when off. */
    static Random rng(Random shared, int slot, boolean high) {
        if (!ON) return shared;
        slots++;
        return new Random(mix(SEED, slot, high));
    }

    /** w89 fix1: a separate stream for the name (on), so pickHumanName's variable draws cannot shift the levels; off = r, no draw. */
    static Random split(Random r) { return ON && r != null ? new Random(r.nextLong()) : r; }

    /**
     * w89 fix1 (ab89 12-03: 1/46 shared): the base name from botnames.txt in file order by the name stream (on), not from the
     * engine's AIPlayer pool, which every AIPlayer (service bots, restores, other spawners) drains in its own order per arm.
     * Off, or the file unreadable: null (the engine's name is kept, as before).
     */
    static String base(Random n) {
        if (!ON || n == null) return null;
        java.util.List<String> l = NAMES;
        if (l == null) {
            try {
                l = new java.util.ArrayList<>();
                for (String x : java.nio.file.Files.readAllLines(java.nio.file.Paths.get(core.ServerConstants.BOT_DATA_PATH, "botnames.txt"), java.nio.charset.StandardCharsets.ISO_8859_1))
                    if (!x.trim().isEmpty()) l.add(x.trim());
            } catch (Throwable t) { l = java.util.Collections.emptyList(); System.out.println("[W89] roster names unreadable: " + t); }
            NAMES = l;
        }
        if (l.isEmpty()) { nameFails++; return null; }
        names++;
        return pickBase(l, n);
    }

    /** Pure: the list entry the stream picks (tests). */
    static String pickBase(java.util.List<String> l, Random n) { return l.get(n.nextInt(l.size())); }

    /** Re-seeds the engine's shared RandomFunction.RANDOM from the slot stream (on only). */
    static void engine(Random r) {
        if (!ON || r == null) return;
        try { core.tools.RandomFunction.RANDOM.setSeed(r.nextLong()); engineSeeds++; }
        catch (Throwable t) { engineFails++; }
    }

    static String bootLine() {
        return "[W89] roster " + (ON ? "seeded: " + FLAG + "=" + SEED + " (new bots by slot; assembler gear from kotlin Random.Default not covered)"
                : SEED != null ? "seed " + SEED + " ignored: not a farm world" : "off");
    }
}
