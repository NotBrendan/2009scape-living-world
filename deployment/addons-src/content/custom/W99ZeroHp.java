package content.custom;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * w99 (-Dbots.safe.zeroHpDeath, default off; the test notes, design the test notes). Pure: no engine import.
 * The engine's CombatBot.tick deregisters a bot whose lifepoints read 0 (diag88: 8 clears / 240 world-min, no death, no log).
 * SmartAdventurers puts a "w99zero" entry in Player.logoutListeners per brain bot (only with the flag on). The entry asks
 * decide() and, on QUEUE, only queues a pulse DELAY_TICKS later; that pulse rebuilds the profile from the cleared object and
 * logs the name back in at Lumbridge (the end-of-break path). No death drop in v1. SmartAdventurers loads this class only
 * behind W55Safe.ZERO_HP, so with the flag off nothing here runs and no line changes.
 */
final class W99ZeroHp {
    private W99ZeroHp() { }

    static final String KEY = "w99zero";
    /** Ticks from the clear to the recovery pulse. DeathTask.stop runs on the next tick (Pulse.hasInactiveNode) but its
     *  finalizeDeath returns at once (isPlaying false after finishClear), so nothing drops after the clear: 1 tick is enough. */
    static final int DELAY_TICKS = 1;
    static final long COOLDOWN_MS = 10 * 60_000L;
    static final int CAP = 50;

    static final String QUEUE = "queue", IGNORE = "ignore", INFLIGHT = "inflight", COOLDOWN = "cooldown", CAPPED = "cap";

    static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    static final Map<String, Long> LAST = new ConcurrentHashMap<>();
    static volatile int seen, queued, respawned, skipCooldown, skipCap, skipInflight, failed, deathState;

    /** Pure rule. IGNORE = not ours (old behaviour, no count): flag off, a logout asked (key gone from BRAINS), LP above 0, shutdown. */
    static String decide(boolean on, boolean inBrains, int lp, boolean shutdown, boolean inFlight, boolean cooldown, boolean capHit) {
        if (!on || !inBrains || lp != 0 || shutdown) return IGNORE;
        if (inFlight) return INFLIGHT;
        if (cooldown) return COOLDOWN;
        if (capHit) return CAPPED;
        return QUEUE;
    }

    /** The listener's whole job (it runs inside Player.finishClear): counts and, on QUEUE, marks the name in flight. */
    static synchronized String onClear(String key, boolean on, boolean inBrains, int lp, boolean shutdown, boolean deathSeen, long now) {
        Long last = LAST.get(key);
        String d = decide(on, inBrains, lp, shutdown, IN_FLIGHT.contains(key), last != null && now - last < COOLDOWN_MS, queued >= CAP);
        if (IGNORE.equals(d)) return d;
        seen++;
        if (deathSeen) deathState++;
        if (INFLIGHT.equals(d)) { skipInflight++; return d; }
        if (COOLDOWN.equals(d)) { skipCooldown++; return d; }
        if (CAPPED.equals(d)) { skipCap++; return d; }
        IN_FLIGHT.add(key); LAST.put(key, now); queued++;
        return d;
    }

    /** The recovery pulse ended: the name leaves IN_FLIGHT (the cooldown stays). */
    static synchronized void done(String key, boolean ok) {
        IN_FLIGHT.remove(key);
        if (ok) respawned++; else failed++;
    }

    static String line(String name, int x, int y, int z, boolean deathSeen, String job) {
        return "[Safe] zeroHpDeath " + name + " at " + x + "," + y + "," + z + " death=" + deathSeen + " job=" + (job == null ? "-" : job);
    }
    static String skipLine(String name, String why) { return "[Safe] zeroHpDeath skipped " + name + " (" + why + ")"; }
    static String failLine(String name, String why) { return "[Safe] zeroHpDeath failed " + name + ": " + why; }
    /** items = pack + bank (no coins) + quiver amounts + worn pieces; -1 after = the new object was not found in BOTS. */
    static String backLine(String name, boolean restored, long itemsBefore, long itemsAfter, long coinsBefore, long coinsAfter) {
        return "[Safe] zeroHpDeath " + name + (restored ? " back at Lumbridge" : " restore deferred (S-10 retry list)") + " items " + itemsBefore + "->" + itemsAfter
                + " coins " + coinsBefore + "->" + coinsAfter + " (respawned " + respawned + ")";
    }

    /** Hourly suffix for the [W55] hour line (W55Safe appends it only with the flag on). */
    static String tail() {
        return " zeroHp=seen:" + seen + ",queued:" + queued + ",respawned:" + respawned + ",skipped:cooldown:" + skipCooldown + "/cap:" + skipCap
                + "/inflight:" + skipInflight + ",failed:" + failed + ",deathState:" + deathState;
    }

    /** Units only. */
    static synchronized void reset() { IN_FLIGHT.clear(); LAST.clear(); seen = queued = respawned = skipCooldown = skipCap = skipInflight = failed = deathState = 0; }
}
