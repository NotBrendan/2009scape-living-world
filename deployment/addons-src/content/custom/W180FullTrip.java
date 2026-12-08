package content.custom;

import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.node.item.Item;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;

/**
 * w180-fulltrip (the test notes, 2026-12-06): -Dbots.fight.fullTrip, default OFF.
 *
 * Why: a hunt or FIGHT trip stops at the runner's loot target, min(tripMax, max(min(14, tripMax), want)) (SmartAdventurers
 * Brain.start), and want is 0 for most drops, so 374 hunt trips a day stop at 14 loot or fewer after a mean 8 fight minutes.
 * With the flag on, a non-errand, non-chain fight trip that sets out with food in the pack and HP at half or more gets
 * want = max(want, min(tripMax, LOOT)) (LOOT 36 = about 20 fight minutes at the observed 1.75 loot a minute). The runner's
 * own rules still end it early: eating, flee, teleport, "Out of food." (no food in pack or bank), a full pack banks and the
 * trip goes on as before. Coin jobs (THIEVE, STALL), skilling jobs, errands and chains are never touched.
 *
 * Logging: one line per extended trip when its loot passes the old target with the runner still fighting:
 *   [W180] fullTrip <bot> kept fighting: <reason> (loot n, min m)
 * and an hourly counter line [W180] on=[fullTrip] ... (printed lazily at the next trip start or watch end after an hour).
 * Flag off: SmartAdventurers' hook is a constant-false test; nothing here runs, no line, no counter, no RNG.
 * No RNG anywhere in this class.
 */
final class W180FullTrip {
    private W180FullTrip() { }

    static final String FLAG = "bots.fight.fullTrip";
    static final boolean ON = Boolean.getBoolean(FLAG);
    /** The loot floor of an extended trip (capped by tripMax). */
    static final int LOOT = Math.max(15, Integer.getInteger("bots.fight.fullTrip.loot", 36));
    /** The runner's old target floor (SmartAdventurers L6644: min(14, tripMax)). */
    static final int OLD_FLOOR = 14;
    static final long HOUR_MS = 3_600_000L;

    // ------------------------------------------------------------------ pure rules (TestW180FullTrip)
    /** The runner's stop count for a want (same formula as SmartAdventurers' Runner construction). */
    static int stopFor(int want, int tripMax) { return Math.min(tripMax, Math.max(Math.min(OLD_FLOOR, tripMax), want)); }

    /** The want a trip starts with. Unchanged unless on, a fight trip, not an errand or chain, food in the pack, HP at half+. */
    static int want(boolean on, boolean fight, boolean errand, boolean chain, int food, int hp, int maxHp, int want, int tripMax) {
        if (!on || !fight || errand || chain || food <= 0 || maxHp <= 0 || hp * 2 < maxHp) return want;
        return Math.max(want, Math.min(tripMax, LOOT));
    }

    /** Why the gate refused (for counters): 0 extended, 1 no food, 2 low HP, 3 target already at the floor, 4 not eligible. */
    static int why(boolean on, boolean fight, boolean errand, boolean chain, int food, int hp, int maxHp, int want, int tripMax) {
        if (!on || !fight || errand || chain) return 4;
        if (food <= 0) return 1;
        if (maxHp <= 0 || hp * 2 < maxHp) return 2;
        return stopFor(want(on, fight, errand, chain, food, hp, maxHp, want, tripMax), tripMax) > stopFor(want, tripMax) ? 0 : 3;
    }

    static String keptLine(String bot, int oldStop, int newStop, int food, int hp, int maxHp, int loot, double min) {
        return "[W180] fullTrip " + bot + " kept fighting: loot target " + oldStop + " passed, stop " + newStop + ", food " + food + ", hp " + hp + "/" + maxHp
                + " (loot " + loot + ", min " + String.format(java.util.Locale.ROOT, "%.1f", min) + ")";
    }

    // ------------------------------------------------------------------ counters and the hourly line
    static volatile int starts, noFood, lowHp, atFloor, kept, endedShort, lost;
    static volatile long lastHour;

    static synchronized void count(int why) { if (why == 0) starts++; else if (why == 1) noFood++; else if (why == 2) lowHp++; else if (why == 3) atFloor++; }

    static String line() {
        return "[W180] on=[fullTrip] starts=" + starts + " kept=" + kept + " endedShort=" + endedShort + " lost=" + lost
                + " noFood=" + noFood + " lowHp=" + lowHp + " atFloor=" + atFloor + " loot=" + LOOT;
    }

    static void hourly(long now) {
        if (lastHour == 0) { lastHour = now; return; }
        if (now - lastHour >= HOUR_MS) { lastHour = now; System.out.println(line()); }
    }

    // ------------------------------------------------------------------ the hook (SmartAdventurers Brain.start, fight trips only)
    static int food(Player p) {
        int c = 0;
        for (Item it : p.getInventory().toArray()) if (it != null && AfkTasks.has(AfkTasks.Runner.FOOD, it.getId())) c++;
        return c;
    }

    /** Called with the flag on for a non-errand, non-chain fight trip, before the runner is made. Returns the trip's want. */
    static int trip(Player p, int want, int tripMax) {
        try {
            long now = System.currentTimeMillis();
            hourly(now);
            int food = food(p), hp = p.getSkills().getLifepoints(), maxHp = p.getSkills().getStaticLevel(Skills.HITPOINTS);
            int w = why(true, true, false, false, food, hp, maxHp, want, tripMax);
            count(w);
            if (w != 0) return want;
            int nw = want(true, true, false, false, food, hp, maxHp, want, tripMax);
            watch(p, stopFor(want, tripMax), stopFor(nw, tripMax), now);
            return nw;
        } catch (Throwable t) {
            System.out.println("[W180] fullTrip " + p.getUsername() + " skipped: " + t);
            return want;
        }
    }

    /** Watches the runner Brain.start launches next: one line when its loot passes the old target and it is still fighting. */
    static void watch(Player p, int oldStop, int newStop, long startMs) {
        final String k = AfkTasks.key(p);
        GameWorld.getPulser().submit(new Pulse(5) {
            AfkTasks.Runner r;
            int waits;
            @Override public boolean pulse() {
                try {
                    AfkTasks.Runner cur = AfkTasks.RUNNING.get(k);
                    if (r == null) {
                        if (cur != null && cur.startedAt >= startMs - 2_000L) r = cur;
                        else { if (++waits > 12) { synchronized (W180FullTrip.class) { lost++; } return true; } return false; } // the launch failed (no runner stored)
                    }
                    if (cur != r || r.halted || !p.isActive() || r.finishing) { // food, flee, teleport or an engine end came first
                        synchronized (W180FullTrip.class) { endedShort++; }
                        hourly(System.currentTimeMillis());
                        return true;
                    }
                    if (r.collected >= oldStop && !r.finishing) {
                        synchronized (W180FullTrip.class) { kept++; }
                        System.out.println(keptLine(p.getUsername(), oldStop, newStop, r.foodCount(), p.getSkills().getLifepoints(),
                                p.getSkills().getStaticLevel(Skills.HITPOINTS), r.collected, (System.currentTimeMillis() - r.startedAt) / 60000.0));
                        hourly(System.currentTimeMillis());
                        return true;
                    }
                    return false;
                } catch (Throwable t) {
                    System.out.println("[W180] fullTrip watch " + k + ": " + t);
                    return true;
                }
            }
        });
    }
}
