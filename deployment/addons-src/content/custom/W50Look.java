package content.custom;

import core.game.node.entity.player.Player;
import core.game.world.map.Location;

import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * w50-realism-look (the test notes): six realism fixes from the 11-26 audit cross-check, each behind its own
 * default-off flag. Flags are read once here; every hook in other classes is a whole line guarded by one of them, so with all
 * six off nothing here runs, no RNG is drawn (the lane has its own Randoms, never the shared bot RNG) and no line is logged.
 *   bots.stableLook            R-07  a look of its own per name (gender, all 7 styles, 5 colours), the same every login
 *   bots.realTeleAnim          R-09  a watched teleport plays TeleportType.NORMAL's 4-tick cast (lands on tick 3)
 *   bots.magic.alchPace        R-10c High Alchemy at 5 ticks a cast, coins and xp per cast, the bot held until it is done
 *   bots.watchdog.spotCooldown R-11b after a Watchdog idle give-up the bot skips that spot for 30 min
 *   bots.logoutStagger         R-08a a waiting tired bot logs out 0-15 min after a slot frees, not on the next think
 *   bots.jobLevelFloor         R-04b combat 60+ bots score hunts of monsters under level 15 at x0.15 (not broke, not crew/errand)
 */
final class W50Look {
    static final boolean STABLE = Boolean.getBoolean("bots.stableLook");
    static final boolean REAL_TELE = Boolean.getBoolean("bots.realTeleAnim");
    static final boolean ALCH_PACE = Boolean.getBoolean("bots.magic.alchPace");
    static final boolean SPOT_COOLDOWN = Boolean.getBoolean("bots.watchdog.spotCooldown");
    static final boolean STAGGER = Boolean.getBoolean("bots.logoutStagger");
    static final boolean LEVEL_FLOOR = Boolean.getBoolean("bots.jobLevelFloor");
    static final boolean ANY = STABLE || REAL_TELE || ALCH_PACE || SPOT_COOLDOWN || STAGGER || LEVEL_FLOOR;

    static volatile int looks, teleCasts, teleRetargets, teleDupFares, alchBatches, alchCasts, alchFlushed, alchOffline, spotCooled, spotSkips, staggers, staggerOuts, floored, flooredPicks;

    static {
        if (ANY) { // the hour line only with a lane flag on (own daemon timer, like W6Magic's)
            long ms = Long.getLong("w50.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w50-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String hourLine() {
        return "[W50] hour: look=" + looks + " teleCast=" + teleCasts + " teleRetarget=" + teleRetargets + " teleDupFare=" + teleDupFares
                + " alchBatch=" + alchBatches + " alchCast=" + alchCasts + " alchFlushed=" + alchFlushed + " alchOffline=" + alchOffline + " spotCooldown=" + spotCooled + " spotSkip=" + spotSkips
                + " stagger=" + staggers + " staggerOut=" + staggerOuts + " levelFloor=" + floored + " levelFloorPick=" + flooredPicks
                + " flags=" + (STABLE ? "L" : "-") + (REAL_TELE ? "T" : "-") + (ALCH_PACE ? "A" : "-") + (SPOT_COOLDOWN ? "S" : "-") + (STAGGER ? "G" : "-") + (LEVEL_FLOOR ? "F" : "-");
    }

    // ------------------------------------------------------------------ R-07 bots.stableLook
    // The engine's style tables (tutisland CharacterDesign, private there), copied. Its bot randomiser steps +-1 from index 0, so
    // only array[1] or array[len-1] were ever used for torso/arms/hands/legs/feet; here every entry can come up.
    static final int[][] MALE_LOOK = {
            {0, 1, 2, 3, 4, 5, 6, 7, 8, 91, 92, 93, 94, 95, 96, 97, 261, 262, 263, 264, 265, 266, 267, 268},
            {10, 11, 12, 13, 14, 15, 16, 17, 98, 99, 100, 101, 102, 103, 104, 305, 306, 307, 308},
            {18, 19, 20, 21, 22, 23, 24, 25, 111, 112, 113, 114, 115, 116},
            {26, 27, 28, 29, 30, 31, 105, 106, 107, 108, 109, 110},
            {33, 34, 84, 117, 118, 119, 120, 121, 122, 123, 124, 125, 126},
            {36, 37, 38, 39, 40, 85, 86, 87, 88, 89, 90},
            {42, 43}};
    static final int[][] FEMALE_LOOK = {
            {45, 46, 47, 48, 49, 50, 51, 52, 53, 54, 135, 136, 137, 138, 139, 140, 141, 142, 143, 144, 145, 146, 269, 270, 271, 272, 273, 274, 275, 276, 277, 278, 279, 280},
            {1000},
            {56, 57, 58, 59, 60, 153, 154, 155, 156, 157, 158},
            {61, 62, 63, 64, 65, 147, 148, 149, 150, 151, 152},
            {67, 68, 127, 159, 160, 161, 162, 163, 164, 165, 166, 167, 168},
            {70, 71, 72, 73, 74, 75, 76, 77, 128, 129, 130, 131, 132, 133, 134},
            {79, 80}};
    static final int[] HAIR_COLORS = {20, 19, 10, 18, 4, 5, 15, 7, 0, 6, 21, 9, 22, 17, 8, 16, 11, 24, 23, 3, 2, 1, 14, 13, 12};
    static final int[] TORSO_COLORS = {24, 23, 2, 22, 12, 11, 6, 19, 4, 0, 9, 13, 25, 8, 15, 26, 21, 7, 20, 14, 10, 28, 27, 3, 5, 18, 17, 1, 16};
    static final int[] LEG_COLORS = {26, 24, 23, 3, 22, 13, 12, 7, 19, 5, 1, 10, 14, 25, 9, 0, 21, 8, 20, 15, 11, 28, 27, 4, 6, 18, 17, 2, 16};
    static final int[] FEET_COLORS = {0, 1, 2, 3, 4, 5};
    static final int[] SKIN_COLORS = {7, 6, 5, 4, 3, 2, 1, 0};
    /** body-part slot of each colour in {@link #look}: hair 0, torso 2, legs 5, feet 6, skin 4 (the engine's changeColor slots). */
    static final int[] COLOR_SLOT = {0, 2, 5, 6, 4};

    /** The look for a name: [0] 1 = female, [1..7] style ids for slots 0..6, [8..12] colours (hair, torso, legs, feet, skin). Pure, its own Random. */
    static int[] look(String name) {
        String k = name == null ? "" : name.toLowerCase(Locale.ROOT);
        long seed = 0x5DEECE66DL; for (int i = 0; i < k.length(); i++) seed = seed * 1_000_003L + k.charAt(i); // not String.hashCode: a longer mix, stable across JVMs
        Random r = new Random(seed ^ 0x77A50L);
        int[] out = new int[13];
        boolean female = r.nextInt(100) < 30;
        out[0] = female ? 1 : 0;
        int[][] t = female ? FEMALE_LOOK : MALE_LOOK;
        for (int i = 0; i < 7; i++) out[1 + i] = t[i][r.nextInt(t[i].length)];
        out[8] = HAIR_COLORS[r.nextInt(HAIR_COLORS.length)];
        out[9] = TORSO_COLORS[r.nextInt(TORSO_COLORS.length)];
        out[10] = LEG_COLORS[r.nextInt(LEG_COLORS.length)];
        out[11] = FEET_COLORS[r.nextInt(FEET_COLORS.length)];
        out[12] = SKIN_COLORS[r.nextInt(SKIN_COLORS.length)];
        return out;
    }

    /** Sets the bot's gender, styles and colours from its name, then syncs (called after create/restore; no save field). */
    static void applyLook(Player bot) {
        if (!STABLE || bot == null) return;
        try {
            int[] l = look(bot.getUsername());
            core.game.node.entity.player.link.appearance.Appearance a = bot.getAppearance();
            a.setGender(l[0] == 1 ? core.game.node.entity.player.link.appearance.Gender.FEMALE : core.game.node.entity.player.link.appearance.Gender.MALE); // a fresh body-part cache
            bot.setAttribute("male", l[0] == 0); // the engine's design screen reads this, keep the two agreeing
            core.game.node.entity.player.link.appearance.BodyPart[] c = a.getAppearanceCache();
            for (int i = 0; i < 7 && i < c.length; i++) c[i].changeLook(l[1 + i]);
            for (int i = 0; i < 5; i++) if (COLOR_SLOT[i] < c.length) c[COLOR_SLOT[i]].changeColor(l[8 + i]);
            a.sync();
            looks++;
            System.out.println("[W50] look " + bot.getUsername() + " " + (l[0] == 1 ? "female" : "male") + " torso " + l[3] + " legs " + l[6] + " hair " + l[1]);
        } catch (Throwable t) { System.out.println("[W50] look " + bot.getUsername() + " failed: " + t); }
    }

    // ------------------------------------------------------------------ R-09 bots.realTeleAnim
    /** bot -> where its pending cast lands (a second teleport inside the 3 ticks only moves the landing). */
    static final Map<Player, Location[]> TELE = new ConcurrentHashMap<>();

    static boolean telePending(Player p) { return p != null && TELE.containsKey(p); }

    /** The 4 ticks of TeleportType.NORMAL for a watched bot. False = take the old instant path (shutdown, not a bot). */
    static boolean teleCast(Player bot, Location to) {
        if (!REAL_TELE || bot == null || to == null || Ledger.Wallet.SHUTTING_DOWN) return false;
        Location[] held = TELE.get(bot);
        if (held != null) { held[0] = to; teleRetargets++; return true; } // already casting: the new landing, no second cast
        final Location[] dest = {to};
        TELE.put(bot, dest);
        try { bot.getWalkingQueue().reset(); } catch (Throwable ignored) { }
        try { bot.lock(4); } catch (Throwable ignored) { }
        castStart(bot);
        teleCasts++;
        System.out.println("[W50] tele cast " + bot.getUsername() + " " + bot.getLocation() + " -> " + to);
        final Player b = bot;
        core.game.world.GameWorld.getPulser().submit(new core.game.system.task.Pulse(1) {
            int tick = 1; // tick 0 ran above
            @Override public boolean pulse() {
                try {
                    if (!b.isActive() || Ledger.Wallet.SHUTTING_DOWN) { b.getProperties().setTeleportLocation(dest[0]); TELE.remove(b); return true; } // gone: land as before, at once
                    if (tick == 3) b.getProperties().setTeleportLocation(dest[0]);
                    else if (tick == 4) {
                        try { core.api.ContentAPIKt.playGlobalAudio(b.getLocation(), 201); } catch (Throwable ignored) { }
                        b.getAnimator().forceAnimation(new core.game.world.update.flag.context.Animation(8941, core.game.node.entity.impl.Animator.Priority.HIGH));
                        b.graphics(new core.game.world.update.flag.context.Graphics(1577));
                        TELE.remove(b);
                        return true;
                    }
                } catch (Throwable t) { try { b.getProperties().setTeleportLocation(dest[0]); } catch (Throwable ignored) { } TELE.remove(b); return true; }
                tick++;
                return false;
            }
        });
        return true;
    }

    static void castStart(Player bot) {
        try { core.api.ContentAPIKt.playGlobalAudio(bot.getLocation(), 200); } catch (Throwable ignored) { }
        try { bot.getAnimator().forceAnimation(new core.game.world.update.flag.context.Animation(8939)); bot.graphics(new core.game.world.update.flag.context.Graphics(1576)); } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ R-10c bots.magic.alchPace
    static final int ALCH_TICKS = 5;
    /** bot -> casts left; the pulse and the shutdown flush both take casts from it, so none is paid twice. */
    static final Map<Player, Alch> ALCH = new ConcurrentHashMap<>();

    static final class Alch {
        final AtomicInteger left; final long coins; final double xp;
        Alch(int n, long coins, double xp) { this.left = new AtomicInteger(n); this.coins = coins; this.xp = xp; }
        /** Takes up to {@code k} casts; returns how many were taken. */
        int take(int k) { while (true) { int l = left.get(); if (l <= 0) return 0; int t = Math.min(l, k); if (left.compareAndSet(l, l - t)) return t; } }
    }

    /** Coins for a batch paid cast by cast: the per-cast amounts sum to exactly what the old one-off give paid (alch x n). */
    static long[] perCast(long alch, int n) { long[] c = new long[n]; for (int i = 0; i < n; i++) c[i] = alch; return c; }

    static boolean alching(Player bot) { Alch a = ALCH.get(bot); return a != null && a.left.get() > 0; }

    /** Starts the paced casts (the items were already used and the day's allowance booked by highAlch, unchanged). */
    static void alchPace(Player bot, int n, long alchEach, double xpEach) {
        final Alch a = new Alch(n, alchEach, xpEach);
        ALCH.put(bot, a);
        try { bot.getWalkingQueue().reset(); bot.getPulseManager().clear(); } catch (Throwable ignored) { } // it stands where it is for the casts
        alchBatches++;
        System.out.println("[W50] alch cast " + bot.getUsername() + " " + n + " x " + alchEach + " gp over " + (n * ALCH_TICKS) + " ticks");
        cast(bot, a, 1); // the first cast now, the rest every 5 ticks
        if (a.left.get() <= 0) { ALCH.remove(bot, a); return; }
        final Player b = bot;
        core.game.world.GameWorld.getPulser().submit(new core.game.system.task.Pulse(ALCH_TICKS) {
            @Override public boolean pulse() {
                try {
                    if (!b.isActive() || Ledger.Wallet.SHUTTING_DOWN) { int k = a.take(Integer.MAX_VALUE); pay(b, a, k); alchFlushed += k; ALCH.remove(b, a); return true; } // gone: the rest paid at once
                    cast(b, a, 1);
                } catch (Throwable t) { int k = a.take(Integer.MAX_VALUE); pay(b, a, k); ALCH.remove(b, a); return true; }
                if (a.left.get() <= 0) { ALCH.remove(b, a); return true; }
                return false;
            }
        });
    }

    static void cast(Player b, Alch a, int k) {
        int t = a.take(k); if (t <= 0) return;
        try { b.getAnimator().animate(new core.game.world.update.flag.context.Animation(713)); b.graphics(new core.game.world.update.flag.context.Graphics(113, 96)); } catch (Throwable ignored) { }
        pay(b, a, t);
        alchCasts += t;
    }

    static void pay(Player b, Alch a, int k) {
        if (k <= 0) return;
        payTo(b.getUsername(), b.isActive(), a, k, c -> Ledger.Wallet.give(b, c));
        if (a.xp > 0) try { b.getSkills().addExperience(core.game.node.entity.skill.Skills.MAGIC, a.xp * k, true); } catch (Throwable ignored) { }
    }

    /**
     * Where k casts' coins go (merge review lane finding B). An active bot: its bank, as the old one-off give (saved by
     * saveProfiles or at logout). A bot no longer active: its profile was already written at logout, so a bank credit would
     * never be saved; the coins go to Wallet.OFFLINE instead (saved by Ledger.save, collected at the next login). Counted the
     * way Wallet.owe counts an overflow: GIVEN (non-sale, so still a mint) now, GIVEN_CREDITS when collected. Returns the
     * coins queued offline (0 when paid to the bank).
     */
    static long payTo(String name, boolean active, Alch a, int k, java.util.function.LongConsumer bank) {
        if (k <= 0) return 0;
        long coins = a.coins * k;
        if (active || name == null) { bank.accept(coins); return 0; }
        Ledger.addGiven(coins, false);
        Ledger.Wallet.OFFLINE.merge(name.toLowerCase(Locale.ROOT), coins, Long::sum);
        alchOffline += k;
        System.out.println("[W50] alch offline " + name + " " + k + " casts " + coins + " gp owed");
        return coins;
    }

    /** Shutdown (after SHUTTING_DOWN is set): every unpaid cast paid; an active bot's to its bank (saveProfiles runs before Ledger.save), a gone bot's to the offline queue. */
    static void flushAlch() {
        int n = 0;
        for (Map.Entry<Player, Alch> e : ALCH.entrySet()) { int k = e.getValue().take(Integer.MAX_VALUE); pay(e.getKey(), e.getValue(), k); n += k; }
        ALCH.clear();
        alchFlushed += n;
        if (n > 0) System.out.println("[W50] alch flush at shutdown: " + n + " casts paid");
    }

    // ------------------------------------------------------------------ R-11b bots.watchdog.spotCooldown
    static final long SPOT_MS = 30 * 60_000L;
    static final int SPOT_TILES = 15;
    /** lower-case name -> {x, y, z, until} per spot it gave up on. */
    static final Map<String, java.util.List<long[]>> SPOTS = new ConcurrentHashMap<>();

    static void spotGaveUp(String name, Location at, Location goal, long now) {
        if (name == null) return;
        java.util.List<long[]> l = SPOTS.computeIfAbsent(name.toLowerCase(Locale.ROOT), k -> new java.util.concurrent.CopyOnWriteArrayList<>());
        l.removeIf(s -> s[3] <= now);
        if (at != null) l.add(new long[]{at.getX(), at.getY(), at.getZ(), now + SPOT_MS});
        if (goal != null && (at == null || goal.getDistance(at) > SPOT_TILES)) l.add(new long[]{goal.getX(), goal.getY(), goal.getZ(), now + SPOT_MS}); // walking TO the spot when it stalled (Onemannoob258)
        spotCooled++;
        System.out.println("[W50] spotCooldown " + name + " skips " + at + (goal != null ? " / goal " + goal : "") + " for " + SPOT_MS / 60_000 + " min");
    }

    /** Pure: is (x, y, z) within SPOT_TILES of a cooled spot of this bot at {@code now}? */
    static boolean cooled(String name, int x, int y, int z, long now) {
        java.util.List<long[]> l = name == null ? null : SPOTS.get(name.toLowerCase(Locale.ROOT));
        if (l == null) return false;
        for (long[] s : l) if (s[3] > now && s[2] == z && Math.max(Math.abs(s[0] - x), Math.abs(s[1] - y)) <= SPOT_TILES) return true;
        return false;
    }

    static boolean spotCooled(Player bot, Location spot, long now) {
        if (bot == null || spot == null) return false;
        boolean c = cooled(bot.getUsername(), spot.getX(), spot.getY(), spot.getZ(), now);
        if (c) spotSkips++;
        return c;
    }

    // ------------------------------------------------------------------ R-08a bots.logoutStagger
    static final long STAGGER_MS = 15 * 60_000L;
    static final Random STAGGER_RNG = new Random(0x50A66E5L); // its own: the shared bot RNG keeps its draw order
    /** lower-case name -> 0 waiting for a slot, or the time it may take a freed slot. */
    static final Map<String, Long> WAIT = new ConcurrentHashMap<>();

    /** The shift is over and every offline slot is taken: this bot is waiting. */
    static void staggerWait(String name) { if (name != null) WAIT.putIfAbsent(name.toLowerCase(Locale.ROOT), 0L); }

    /** A slot is free: may this bot take it now? A bot that never waited takes it as before; a waiting one first draws 0-15 min. */
    static boolean staggerOk(String name, long now, Random rng) {
        if (name == null) return true;
        String k = name.toLowerCase(Locale.ROOT);
        Long w = WAIT.get(k);
        if (w == null) return true;
        if (w == 0L) {
            long d = (long) (rng.nextDouble() * STAGGER_MS);
            WAIT.put(k, now + d);
            staggers++;
            System.out.println("[W50] stagger " + name + " waits " + d / 1000 + " s before taking the free offline slot");
            return false;
        }
        if (now < w) return false;
        WAIT.remove(k);
        staggerOuts++;
        return true;
    }

    static boolean staggerOk(String name, long now) { return staggerOk(name, now, STAGGER_RNG); }

    // ------------------------------------------------------------------ R-04b bots.jobLevelFloor
    static final double FLOOR_X = 0.15;

    /** Pure: the score factor for a hunt. A combat 60+ bot leaves monsters under level 15 to newer players unless broke or on someone else's plan. */
    static double levelFloor(boolean on, int npcLevel, int combat, boolean broke, boolean exempt) {
        if (!on || npcLevel >= 15 || combat < 60 || broke || exempt) return 1.0;
        return FLOOR_X;
    }

    /** One choice's hook: the factor, counted. */
    static double levelFloor(int npcLevel, int combat, boolean broke, boolean exempt) {
        double f = levelFloor(LEVEL_FLOOR, npcLevel, combat, broke, exempt);
        if (f != 1.0) { floored++; floorNow++; }
        return f;
    }
    static int floorNow; // game thread only: hunts floored in the current chooseJob

    /** After a choice's loop: one line when the floor touched it. */
    static void floorDone(Player bot, int combat, String best) {
        if (floorNow == 0) return;
        flooredPicks++;
        System.out.println("[W50] levelFloor " + (bot != null ? bot.getUsername() : "?") + " cb " + combat + " floored " + floorNow + " low hunts, picked " + best);
        floorNow = 0;
    }
}
