package content.custom;

import core.game.node.entity.player.Player;
import core.game.world.map.Location;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * w127 (live audit 2026-12-05 rows 6 and 8, quick win 3; the test notes). Two default-off flags:
 *
 * -Dbots.jobs.dropNoRoute: when the planner reads "no planned route" for a job spot (SmartAdventurers.plannedTiles), the job is
 *  dropped for that bot from that start (its stuckLegs entry, DROP_MIN minutes, -Dbots.jobs.dropNoRouteMin, default 60) and the
 *  choice in hand sees it at DEAD_TILES (scored near 0; under 5k gp the walker rule skips it) instead of its straight distance.
 *  Not dropped: a walk across the Shantay Pass while slayer9b is off (the runner hops the pass; the planner can't, the desert
 *  spots read "no route" though p38-navport plans them from the pass), a spot off the nav grid (the essence mine, reached
 *  by Aubury's teleport), a start off the grid (Zanaris), and a start that reads "no route" to more than ISOLATED distinct
 *  jobs (an island such as Miscellania: the bot sails or teleports off, the spots themselves are fine). Only a start at a bank
 *  (SmartAdventurers.origin "b<i>") drops: an 8x8-cell start is a bot out in the field (ab120: Barbarian Outpost, Karamja)
 *  whose no-route reads say more about where it stands than about the spot.
 *
 * -Dbots.nav.rescueTraps: four tiles where the loop rescue fired again and again (paid teleports) get a walk-out waypoint: a bot
 *  caught looping within 2 tiles of one is walked to the waypoint (the ladder foot in the Dwarven mine: climbed, as the ladder
 *  does) instead of the rescue; once per bot per trap per 15 min, then the rescue as before.
 *
 * One "[DeadSpot] hour: ..." line an hour, only with a flag on. Flags off: nothing here is called.
 */
public final class W127DeadSpot {
    static final boolean ON = Boolean.getBoolean("bots.jobs.dropNoRoute");
    static final boolean TRAPS_ON = Boolean.getBoolean("bots.nav.rescueTraps");
    static final long DROP_MS = Math.max(1L, Long.getLong("bots.jobs.dropNoRouteMin", 60L)) * 60_000L;
    static final int DEAD_TILES = 1_000_000;
    /** The nav grid's north edge (nav-p0.bin: y0 2496 + 1664 rows): a surface spot past it is a teleport-only area. */
    static final int GRID_Y1 = 4160;
    static final long WALKOUT_MS = 15 * 60_000L;
    static final int TRAP_R = 2;
    /** More distinct no-route jobs than this from one start = the start is cut off, not the spots (ab120 logs: 2528,3887 -> Cows, Chickens...). */
    static final int ISOLATED = 8;

    /** {x0, y0, x1, y1, plane-y offset none} trap box, and its waypoint {x, y, z, climb 0/1}. From the audit's rescue tiles and p38-navport hops. */
    static final int[][] TRAP_BOX = {
            {2838, 3549, 2838, 3549}, // fire giants / blue dragons / ice giants trips loop west of Burthorpe; route out east (planner hops 2855,2875 -> 2899,3544)
            {2924, 3216, 2925, 3217}, // pirates trips loop at the shore west of Rimmington; route out east (hops 2943,3218 -> 2962,3219)
            {2497, 3503, 2498, 3504}, // north of the Baxtorian falls; route out north-east (hops 2504,3518 -> 2521,3519)
            {3016, 9738, 3018, 9742}, // Dwarven mine by the Mining Guild ladder (MineGuild.FOOT 3021,9739): climbed to its top
    };
    static final int[][] TRAP_OUT = {
            {2899, 3544, 0, 0},
            {2962, 3219, 0, 0},
            {2521, 3519, 0, 0},
            {3017, 3339, 0, 1}, // MineGuild.TOP
    };

    static final AtomicInteger DROPPED = new AtomicInteger(), KEPT_PASS = new AtomicInteger(), KEPT_OFFGRID = new AtomicInteger(), WALKED = new AtomicInteger(), RESCUED_AFTER = new AtomicInteger();
    static final Map<String, Integer> BY_JOB = new ConcurrentHashMap<>();
    static final Map<String, Long> WALKOUTS = new ConcurrentHashMap<>();
    static final Map<String, java.util.Set<String>> ORIGIN_DEAD = new ConcurrentHashMap<>();
    static final AtomicInteger KEPT_START = new AtomicInteger(), SEED_SKIPS = new AtomicInteger();
    static volatile long nextHour;

    private W127DeadSpot() { }

    // ---------------------------------------------------------------- pure rules

    /** 0 = keep (as before), 1 = drop, 2 = kept: Shantay Pass crossing, 3 = kept: spot off the nav grid, 4 = kept: start off the
     *  grid, cut off (originDead = distinct no-route jobs seen from this start, this one included) or not a bank start. Pure. */
    static int rule(int tiles, boolean passCross, int toY, int fromY, int originDead, boolean bankStart) {
        if (tiles != -1) return 0;
        if (toY >= GRID_Y1 && toY < 6400) return 3;
        if (passCross) return 2;
        if (fromY >= GRID_Y1 && fromY < 6400 || originDead > ISOLATED || !bankStart) return 4;
        return 1;
    }

    /** Index into TRAP_BOX of the trap within TRAP_R of (x, y), else -1. Pure. */
    static int trapAt(int x, int y) {
        for (int i = 0; i < TRAP_BOX.length; i++) {
            int[] b = TRAP_BOX[i];
            if (x >= b[0] - TRAP_R && x <= b[2] + TRAP_R && y >= b[1] - TRAP_R && y <= b[3] + TRAP_R) return i;
        }
        return -1;
    }

    /** A walk-out is due: no walk-out for this bot at this trap within WALKOUT_MS. Pure. */
    static boolean walkOutDue(Long last, long now) { return last == null || now - last >= WALKOUT_MS; }

    // ---------------------------------------------------------------- glue (flags on only)

    /** SmartAdventurers.plannedTiles: the planned tiles, or DEAD_TILES for a dropped spot (and its stuckLegs entry). Off: tiles. */
    static int planned(Player bot, String job, Location from, Location start, Location to, int tiles) {
        if (!ON || tiles != -1 || bot == null || to == null) return tiles;
        tick();
        boolean pass = false;
        try { pass = !Slayer.FIX9B && AfkTasks.Runner.passVia(start != null ? start : from, to) != null; } catch (Throwable ignored) { }
        Location fs = start != null ? start : from;
        int od = 0; boolean bank = false;
        try {
            String og = fs != null ? SmartAdventurers.origin(fs) : "";
            bank = og.startsWith("b");
            if (fs != null && !(to.getY() >= GRID_Y1 && to.getY() < 6400) && !pass) {
                java.util.Set<String> js = ORIGIN_DEAD.computeIfAbsent(og, k -> ConcurrentHashMap.newKeySet());
                js.add(String.valueOf(job)); od = js.size();
            }
        } catch (Throwable ignored) { }
        int r = rule(tiles, pass, to.getY(), fs != null ? fs.getY() : 0, od, bank);
        if (r == 2) { KEPT_PASS.incrementAndGet(); return tiles; }
        if (r == 4) { KEPT_START.incrementAndGet(); return tiles; }
        if (r == 3) { KEPT_OFFGRID.incrementAndGet(); return tiles; }
        if (r != 1) return tiles;
        try {
            SmartAdventurers.Brain br = SmartAdventurers.brainOf(bot);
            if (br != null && from != null) {
                String k = SmartAdventurers.legKey(job, from);
                long now = System.currentTimeMillis();
                if (br.stuckLegs.getOrDefault(k, 0L) <= now) {
                    br.stuckLegs.put(k, now + DROP_MS);
                    DROPPED.incrementAndGet();
                    if (BY_JOB.merge(String.valueOf(job), 1, Integer::sum) == 1) System.out.println("[DeadSpot] first drop: " + job + " from " + SmartAdventurers.origin(from) + " (" + bot.getUsername() + ")"); // review should-fix: a fire before the first hour line
                }
            }
        } catch (Throwable ignored) { }
        return DEAD_TILES;
    }

    /** review must-fix 1 (ab127): SmartAdventurers.chooseJob's seeded-hunt return, seed worlds only (Seed.ON): plan the seeded spot
     *  (so the "[Jobs] no planned route" line prints in both arms) and, with the flag on, skip the seed when the spot is dropped
     *  for this bot from here (DEAD_TILES now or a live stuckLegs entry); the bot then takes the normal pick. Off: false. */
    static boolean seedSkip(SmartAdventurers.Brain br, Player bot, SmartAdventurers.Job j) {
        if (bot == null || j == null || j.hunt == null || j.hunt.spot == null) return false;
        int t;
        try { t = SmartAdventurers.plannedTiles(bot, j.hunt.spot, new int[]{1}, j.label()); } catch (Throwable e) { return false; }
        if (!ON) return false;
        boolean skip = seedDropped(t, br != null ? br.stuckLegs.getOrDefault(SmartAdventurers.legKey(j.label(), bot.getLocation()), 0L) : 0L, System.currentTimeMillis());
        if (skip) SEED_SKIPS.incrementAndGet();
        return skip;
    }

    /** Pure: the seeded spot is dropped (planned at DEAD_TILES, or its stuckLegs entry still live). */
    static boolean seedDropped(int tiles, long legUntil, long now) { return tiles == DEAD_TILES || legUntil > now; }

    /** Watchdog.loopFound: true = walked out (the rescue is skipped this time). Off: false. */
    static boolean walkOut(Player p, Location at) {
        if (!TRAPS_ON || p == null || at == null || !p.isArtificial()) return false;
        tick();
        int i = trapAt(at.getX(), at.getY());
        if (i < 0 || (at.getY() > 6400) != (TRAP_BOX[i][1] > 6400)) return false;
        String k = p.getUsername() + "|" + i;
        long now = System.currentTimeMillis();
        if (!walkOutDue(WALKOUTS.get(k), now)) { RESCUED_AFTER.incrementAndGet(); return false; }
        WALKOUTS.put(k, now);
        int[] o = TRAP_OUT[i];
        Location to = Location.create(o[0], o[1], o[2]);
        try {
            p.getWalkingQueue().reset();
            if (o[3] == 1) Spectacle.teleport(p, to); else NavWalker.walkTo(p, to);
        } catch (Throwable t) { return false; }
        WALKED.incrementAndGet();
        System.out.println("[DeadSpot] " + p.getUsername() + " looping at " + at + ": " + (o[3] == 1 ? "climbed to " : "walked out to ") + to + " (trap " + i + ")");
        return true;
    }

    /** One "[DeadSpot] hour:" line an hour (flags on only; called from the two hooks). */
    static void tick() {
        long now = System.currentTimeMillis();
        if (nextHour == 0) { nextHour = now + 3_600_000L; return; }
        if (now < nextHour) return;
        nextHour = now + 3_600_000L;
        System.out.println(hourLine());
    }

    static String hourLine() {
        StringBuilder top = new StringBuilder();
        BY_JOB.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8)
                .forEach(e -> top.append(top.length() == 0 ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue()));
        return "[DeadSpot] hour: dropped " + DROPPED.get() + " (" + top + "), kept pass " + KEPT_PASS.get() + ", kept off-grid " + KEPT_OFFGRID.get() + ", kept cut-off start " + KEPT_START.get()
                + ", walked out " + WALKED.get() + ", rescued after walk-out " + RESCUED_AFTER.get() + ", seed skips " + SEED_SKIPS.get() + " (dropNoRoute " + ON + ", rescueTraps " + TRAPS_ON + ")";
    }
}
