package content.custom;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * w118 (-Dcoinwatch.leftLine, default off; the test notes, read the test notes). COUNTERS ONLY:
 * changes no behaviour, only prints. Pure helpers here; two guarded hooks in SmartAdventurers:
 *   1. the brain heartbeat's exit (the one place every bot object that stops being active passes, once): one line
 *      "[CoinWatch] left: NAME coins=N lp=L/M at X,Y,Z job=J death=B reason=logout|zeroHp|cleared (n) inRepo=B".
 *      inRepo (fix1, Q5b): the object is still in Repository.getPlayers() ("?" when the read failed).
 *      reason: zeroHp = the w99 recovery queued this name in the last minute (only with bots.safe.zeroHpDeath on);
 *      logout = the brain was taken out of BRAINS (logOut, discardHalf, a replaced brain); cleared = still the live brain,
 *      so the player object was cleared with no logOut: the silent vanish (diag88 lp=0, or the unknown lp>0 path).
 *   2. the w99 listener's IGNORE return (only with bots.safe.zeroHpDeath on): "[Safe] zeroHpDeath NAME ignored: lp=L inBrains=B".
 *   3. fix1 (the test notes "Counters line"): the CoinWatch status line gets a tail
 *      ", gone K bots G gp, r3=NAME:coins:state,..." (see tail). GONE holds name -> coins from each cleared/zeroHp left line
 *      until the name is active or in OFFLINE again.
 * Off: no hook runs, no line changes.
 */
final class W118LeftLine {
    private W118LeftLine() { }

    static final boolean ON = Boolean.getBoolean("coinwatch.leftLine");
    static final long ZERO_WINDOW_MS = 60_000L;
    static final AtomicInteger LEFT = new AtomicInteger(), LOGOUT = new AtomicInteger(), ZERO = new AtomicInteger(),
            CLEARED = new AtomicInteger(), IGNORED = new AtomicInteger();

    /** fix1: lowercase name -> coins at its cleared/zeroHp left line; dropped once the name is active or in OFFLINE again (tail). */
    static final Map<String, Long> GONE = new ConcurrentHashMap<>();
    /** fix1: the three rich vanishes the r3 field follows, fixed order. */
    static final String[] R3 = {"Mapne726", "Critiode709", "Hylkon718"};

    /** Pure: why the bot object stopped being active. zeroAt = the w99 queue time for this brain object (-1 none). */
    static String reason(boolean stillLiveBrain, long zeroAt, long now) {
        if (zeroAt >= 0 && now - zeroAt <= ZERO_WINDOW_MS) return "zeroHp";
        return stillLiveBrain ? "cleared" : "logout";
    }

    /** Pure: the line. */
    static String line(String name, long coins, int lp, int maxLp, int x, int y, int z, String job, boolean death, String reason, int n, String inRepo) {
        return "[CoinWatch] left: " + name + " coins=" + coins + " lp=" + lp + "/" + maxLp + " at " + x + "," + y + "," + z
                + " job=" + (job == null ? "-" : job.replace(' ', '_')) + " death=" + death + " reason=" + reason + " (" + n + ") inRepo=" + inRepo;
    }

    /** fix1: one left line's coins go into GONE when the reason is cleared or zeroHp (a logout is saved to OFFLINE, not gone). */
    static void left(String key, long coins, String reason) {
        if (key != null && ("cleared".equals(reason) || "zeroHp".equals(reason))) GONE.put(key.toLowerCase(Locale.ROOT), Long.valueOf(coins));
    }

    /**
     * fix1, pure on its maps: the status-line tail ", gone K bots G gp, r3=NAME:coins:state,NAME:coins:state,NAME:coins:state",
     * "" when off. live / offline: lowercase name -> coins of the active brain bots / the OFFLINE profiles. First drops each
     * gone entry whose name is live or offline again (a comeBack), then K = entries, G = their sum. r3 coins/state: live = on,
     * else offline, else the frozen gone value = gone, else 0 none (not in the roster).
     */
    static String tail(boolean on, Map<String, Long> gone, Map<String, Long> live, Map<String, Long> offline) {
        if (!on) return "";
        gone.keySet().removeIf(k -> live.containsKey(k) || offline.containsKey(k));
        long k = 0, g = 0;
        for (Long v : gone.values()) { k++; if (v != null) g += v; }
        StringBuilder b = new StringBuilder(", gone ").append(k).append(" bots ").append(g).append(" gp, r3=");
        for (int i = 0; i < R3.length; i++) {
            String lk = R3[i].toLowerCase(Locale.ROOT), st; Long c;
            if ((c = live.get(lk)) != null) st = "on"; else if ((c = offline.get(lk)) != null) st = "offline"; else if ((c = gone.get(lk)) != null) st = "gone"; else { c = 0L; st = "none"; }
            b.append(i == 0 ? "" : ",").append(R3[i]).append(':').append(c).append(':').append(st);
        }
        return b.toString();
    }

    static String ignoredLine(String name, int lp, boolean inBrains) {
        return "[Safe] zeroHpDeath " + name + " ignored: lp=" + lp + " inBrains=" + inBrains;
    }

    /** Counts one left bot by reason; returns the running total. */
    static int count(String reason) {
        if ("zeroHp".equals(reason)) ZERO.incrementAndGet(); else if ("logout".equals(reason)) LOGOUT.incrementAndGet(); else CLEARED.incrementAndGet();
        return LEFT.incrementAndGet();
    }
}
