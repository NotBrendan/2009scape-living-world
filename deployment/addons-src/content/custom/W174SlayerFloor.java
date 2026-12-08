package content.custom;

import content.global.skill.slayer.Master;
import core.game.node.entity.player.Player;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * w174 (-Dbots.slayer.masterFloor, default off; the test notes). COMBAT LANE lever 4.
 *
 * Live 12-05 (journal-24h-20261205-2230Z): 131 "[Slayer] ... errand skipped: no master for combat N" lines a day, every one at
 * combat 108-116. Why: Slayer.masterFor stops at VANNAKA_MAX (99), the Chaeldar switch lets combat 100+ bots into the errand
 * (W9Chaeldar.eligible, "no top"), and W9Chaeldar / W13Duradel keep the ladder's null when the bot fails their gates (Lost City,
 * Shilo Village, food, open tasks). In 2009 a master has a combat minimum and no maximum, so such a player can still take a
 * Vannaka (combat 40) or Turael (none) task. With the flag on, Slayer.errand asks pick() when chooseMaster says null: the highest
 * master the errand can already walk to whose requirement the bot meets: Vannaka, then Mazchna (only with the W47 ladder on,
 * which owns his stand tile and the Priest in Peril way in), then Turael. No RNG draw, no coins, no static state outside this class.
 * Off: Slayer's one hook tests ON first, so this class is never initialised; behaviour, lines and RNG order are unchanged.
 * Lines: "[W174] floor <bot> -> <Master> (combat N, was none)" and, once per clock hour with a floor in it, "[W174] hourly ...".
 */
final class W174SlayerFloor {
    private W174SlayerFloor() { }

    static final boolean ON = Boolean.getBoolean("bots.slayer.masterFloor");
    static final int TURAEL = 0, MAZCHNA = 1, VANNAKA = 2;
    static final String[] NAME = {"Turael", "Mazchna", "Vannaka"};

    static final AtomicInteger FLOORS = new AtomicInteger(), HOUR_FLOORS = new AtomicInteger();
    static final AtomicInteger[] BY = {new AtomicInteger(), new AtomicInteger(), new AtomicInteger()};
    private static volatile long hour = -1;

    /** Pure: the rung the floor gives. Vannaka when his requirement is met, else Mazchna when he is usable, else Turael. */
    static int floor(boolean vannakaReq, boolean mazchnaOk) { return vannakaReq ? VANNAKA : mazchnaOk ? MAZCHNA : TURAEL; }

    static Master master(int r) { return r == VANNAKA ? Master.VANNAKA : r == MAZCHNA ? Master.MAZCHNA : Master.TURAEL; }

    static String line(String bot, int r, int combat) { return "[W174] floor " + bot + " -> " + NAME[r] + " (combat " + combat + ", was none)"; }

    static String hourlyLine(long h, int n, int total, int t, int m, int v) {
        return "[W174] hourly hour=" + h + " floors=" + n + " total=" + total + " turael=" + t + " mazchna=" + m + " vannaka=" + v;
    }

    /** Clock-hour book: true when this call starts a new hour (the hour before it is printed). Pure on its argument. */
    static synchronized boolean roll(long now) {
        long h = now / 3_600_000L;
        if (h == hour) return false;
        long was = hour; hour = h;
        int n = HOUR_FLOORS.getAndSet(0);
        if (was >= 0 && n > 0) System.out.println(hourlyLine(was, n, FLOORS.get(), BY[0].get(), BY[1].get(), BY[2].get()));
        return was >= 0;
    }

    /** Slayer.errand, chooseMaster returned null (flag on). Never null; on any error, Turael (no requirement). */
    static Master pick(SmartAdventurers.Brain b) {
        Player bot = b.bot; int r = TURAEL, combat = 0;
        try {
            combat = bot.getProperties().getCurrentCombatLevel();
            boolean v = Master.VANNAKA.hasRequirements(bot);
            boolean m = false;
            if (!v && W47Slayer.ON) { try { m = Gates.canEnter(bot, W47Hooks.AT) && Master.MAZCHNA.hasRequirements(bot); } catch (Throwable ignored) { } }
            r = floor(v, m);
        } catch (Throwable t) { r = TURAEL; }
        roll(System.currentTimeMillis());
        FLOORS.incrementAndGet(); HOUR_FLOORS.incrementAndGet(); BY[r].incrementAndGet();
        System.out.println(line(bot.getUsername(), r, combat));
        return master(r);
    }
}
