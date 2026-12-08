package content.custom;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * w194 (-Dbots.craft.w62low.far, default OFF; needs -Dbots.craft.w62low and -Dbots.craft.amulets; design
 * the test notes section 3, there named W121CraftFar): a w95 low-row bot at a bank with no furnace within
 * W62Amulets.FURNACE_MAX (skip:far) may walk a fixed road to a furnace, make there, and end at the furnace (the existing "could not
 * get back: sold from where it stands" end path). Three routed banks in v1, waypoints from the offline nav grid (data/survey/nav-p0.bin,
 * BFS on p38-navport's canStep; every leg <= 40 tiles, nothing east of x 3268 south of y 3330 = no Al Kharid toll gate):
 *   Draynor -> Lumbridge furnace (FURNACES[0]); Varrock west -> Edgeville (FURNACES[2]); Grand Exchange (fi < 0 part) -> Edgeville. Radii = Brain.atBank (10 tiles a bank, 30 at the GE).
 * Varrock east and the members banks keep skip:far (no row).
 *
 * Money: none new (no buy, no shop, no mint); bars come only through the unchanged w95/w112 paths. One new cap,
 * bots.craft.w62low.farPerHour (default 3 far runs an hour, fleet). Per-run state lives in FAR (keyed by the run), so
 * W62Amulets.Extra is untouched. Pure rules + counters; no engine import, no RNG. Static init reads system properties only.
 */
final class W194CraftFar {
    private W194CraftFar() { }

    static final boolean ASKED = Boolean.getBoolean("bots.craft.w62low.far");
    static final boolean ON = W95CraftLow.ON && ASKED;
    static final int PER_HOUR = Math.max(0, Integer.getInteger("bots.craft.w62low.farPerHour", 3));
    /** A leg is done within this many tiles of its waypoint. */
    static final double LEG_NEAR = 6;

    /** One routed bank: name (by= key), bank tile, radius it covers, furnace index (AfkTasks.FURNACES), furnace tile, road waypoints. */
    static final class Row {
        final String name; final int bx, by, radius, furnace, fx, fy; final int[][] via;
        Row(String name, int bx, int by, int radius, int furnace, int fx, int fy, int[][] via) {
            this.name = name; this.bx = bx; this.by = by; this.radius = radius; this.furnace = furnace; this.fx = fx; this.fy = fy; this.via = via;
        }
    }

    static final Row[] ROWS = {
            new Row("Draynor", 3092, 3245, 10, 0, 3227, 3255, new int[][]{{3124, 3251}, {3156, 3255}, {3188, 3257}, {3220, 3257}}),
            new Row("VarrockW", 3185, 3438, 10, 2, 3108, 3500, new int[][]{{3155, 3426}, {3123, 3426}, {3095, 3442}, {3098, 3474}}),
            new Row("GE", 3165, 3487, 30, 2, 3108, 3500, new int[][]{{3174, 3484}, {3162, 3455}, {3143, 3429}, {3112, 3421}, {3091, 3446}, {3098, 3478}}),
    };

    /** Per-run walk state (only far runs have one). */
    static final class Far { final Row row; int leg; Far(Row row) { this.row = row; } }
    static final Map<W37Craft.Run, Far> FAR = Collections.synchronizedMap(new IdentityHashMap<>());

    static volatile int runs, made, gaveUp, skipCap, noRoute;
    static final int[] BY = new int[ROWS.length + 1]; // last = other
    static long hourStart; static int hourRuns;

    static {
        if (ASKED && !ON) System.out.println("[W194] w62low.far asked but -Dbots.craft.w62low (or -Dbots.craft.amulets) is off: no far runs");
    }

    // ------------------------------------------------------------------ pure rules (TestW194CraftFar)

    /** The routed bank row for a plane-0 tile, by its bank radius; -1 = unlisted (other). */
    static int bankOf(int x, int y, int z) {
        if (z != 0) return -1;
        for (int i = 0; i < ROWS.length; i++) if (Math.hypot(x - ROWS[i].bx, y - ROWS[i].by) <= ROWS[i].radius) return i;
        return -1;
    }

    /** The fixed table: the row for this tile, or null (no route). */
    static Row route(int x, int y, int z) { int i = bankOf(x, y, z); return i < 0 ? null : ROWS[i]; }

    /** The fleet far cap (W62Amulets.capOk's shape on its own count). */
    static synchronized boolean capOk(long now, int perHour) {
        if (now - hourStart >= 3_600_000L) { hourStart = now; hourRuns = 0; }
        return hourRuns < perHour;
    }
    static synchronized void capUse() { hourRuns++; }

    /**
     * W95CraftLow.plan's read for a tile with no furnace in reach (ON only): counts by=, then the row if routed and under the cap.
     * Null = still a far skip (noRoute or skip:cap counted here; the caller counts skip:far).
     */
    static Row admit(int x, int y, int z, long now) {
        int i = bankOf(x, y, z);
        synchronized (BY) { BY[i < 0 ? ROWS.length : i]++; }
        if (i < 0) { noRoute++; return null; }
        if (!capOk(now, PER_HOUR)) { skipCap++; return null; }
        return ROWS[i];
    }

    /** Leg stepping for a far run at (px, py): 1 = waypoint reached (leg++, the caller resets clicks), 0 = walk to via[leg], -1 = no waypoint left (furnace walk). */
    static int step(Far f, int px, int py) {
        if (f == null || f.leg >= f.row.via.length) return -1;
        int[] w = f.row.via[f.leg];
        if (Math.hypot(px - w[0], py - w[1]) <= LEG_NEAR) { f.leg++; return 1; }
        return 0;
    }

    /** A run begins (after every other cap passed): state, cap use, count. */
    static Far start(W37Craft.Run r, Row row) {
        Far f = new Far(row); FAR.put(r, f); capUse(); runs++; return f;
    }

    static Far of(W37Craft.Run r) { return r == null ? null : FAR.get(r); }

    /** A far run ends: made counted, gaveUp counted, state dropped. */
    static void end(W37Craft.Run r, int made1, boolean gave) {
        Far f = FAR.remove(r);
        if (f == null) return;
        made += made1; if (gave) gaveUp++;
    }

    /** Appended to the w95 start line for a far run (ON only). */
    static String startSuffix(Row row, int fromX, int fromY) {
        return " far from " + row.name + " " + (int) Math.round(Math.hypot(row.fx - fromX, row.fy - fromY));
    }

    /** Appended to the w95 low suffix after w112's (ON only). */
    static String tail() {
        int[] b; synchronized (BY) { b = BY.clone(); }
        StringBuilder s = new StringBuilder(" far=runs:").append(runs).append(",made:").append(made).append(",gaveUp:").append(gaveUp)
                .append(",skip:cap:").append(skipCap).append(",noRoute:").append(noRoute).append(" by=");
        for (int i = 0; i < ROWS.length; i++) s.append(ROWS[i].name).append(':').append(b[i]).append(',');
        return s.append("other:").append(b[ROWS.length]).toString();
    }
}
