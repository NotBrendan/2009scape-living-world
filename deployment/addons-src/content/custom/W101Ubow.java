package content.custom;

import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/**
 * w101 A4 u-bow root (the design notes): the missing middle step of the crossbow chain,
 * stock + limbs -> crossbow (u), six FLETCHING artisan rows in code (never in artisan-recipes.json), behind
 * -Dartisans.ubow (default off) AND -Dartisans.sinewString. Only W86Sinew touches this class, and Artisans reaches W86Sinew
 * only behind its static A4S, so with artisans.sinewString off this class never loads; with artisans.ubow off W86Sinew adds
 * no row (W86Sinew.BOTH false) and the guard says "rows off". Pure: no engine import, no coins, no timer.
 *
 * Ids and Fletching levels are upstream UnfinishedCrossbowCraftInfo (server.jar): wooden/willow/teak/maple/mahogany/yew stock
 * + bronze/iron/steel/mithril/adamantite/runite limbs -> 9454/9457/9459/9461/9463/9465 at 9/39/46/54/61/69. Blurite (oak stock,
 * 9422 limbs, 9456) is left out on purpose: no price row and upstream maps the oak stock to the finished bow 9176.
 *
 * Honest margin guard (replaces w86's per-row compare; never reads value(9436) or value(9438), the price-floor mid-chain goods):
 * tier T is live iff T is picked by artisans.ubow.tiers, X/U/stock/limbs each have a price row (tradeable) and 9436/9438 are
 * tradeable, the stock maker, limbs maker, T's u row and T's stringing row are all in the recipe table, and
 *   value(X) >= value(stock) + value(limbs) + value(2132)   and   value(U) >= value(stock) + value(limbs)   (>=, not >).
 * Checked once (first plan, prices loaded). The sinew/string rows are live iff at least one tier is live.
 *
 *   .tiers   (default "bronze,iron"; "all" = the six) which tiers may go live.
 *   .shelf   (default 10) target of every U and every crossbow X never above it (demandBoost and a glut included).
 *   .capHour (default 30) u-bows booked per clock hour, fleet-wide; over it the row is skipped (capSkips).
 */
final class W101Ubow {
    private W101Ubow() { }

    static final boolean ON = Boolean.getBoolean("artisans.ubow");
    static final String TIERS = System.getProperty("artisans.ubow.tiers", "bronze,iron");
    static final int SHELF = Math.max(0, Integer.getInteger("artisans.ubow.shelf", 10));
    static final int CAP_HOUR = Math.max(0, Integer.getInteger("artisans.ubow.capHour", 30));
    static final int BEEF = 2132, SINEW = 9436, STRING = 9438;

    static final String[] NAME = {"bronze", "iron", "steel", "mithril", "adamant", "runite"};
    static final String[] ROW_NAME = {"Bronze crossbow (u)", "Iron crossbow (u)", "Steel crossbow (u)", "Mithril crossbow (u)", "Adamant crossbow (u)", "Runite crossbow (u)"};
    static final int[] U = {9454, 9457, 9459, 9461, 9463, 9465};
    static final int[] STOCK = {9440, 9444, 9446, 9448, 9450, 9452};
    static final int[] LIMBS = {9420, 9423, 9425, 9427, 9429, 9431};
    static final int[] XBOW = {9174, 9177, 9179, 9181, 9183, 9185};
    static final int[] LEVEL = {9, 39, 46, 54, 61, 69};
    static final boolean[] PICKED = picked(TIERS);

    static final Artisans.Recipe[] ROWS = new Artisans.Recipe[6];
    /** null = guard not checked yet; else per tier live or not. */
    static volatile boolean[] tierLive;
    static volatile String offWhy;
    /** "[A4S] guard: ..." once per check (both flags): every tier's verdict and the values it was judged on (the A/B judge reads it). */
    static volatile String guardLine;
    static volatile int ubowMade, capSkips;
    static long capHourKey = Long.MIN_VALUE;
    static int capHourBooked;

    /** artisans.ubow.tiers: comma list of tier names (adamantite/rune accepted), "all" = every tier; unknown names ignored. */
    static boolean[] picked(String knob) {
        boolean[] p = new boolean[6];
        if (knob == null) return p;
        for (String s : knob.toLowerCase(java.util.Locale.ROOT).split(",")) {
            String t = s.trim();
            if (t.equals("adamantite")) t = "adamant";
            if (t.equals("rune")) t = "runite";
            if (t.equals("mith")) t = "mithril";
            for (int i = 0; i < 6; i++) if (t.equals("all") || t.equals(NAME[i])) p[i] = true;
        }
        return p;
    }

    static int tier(Artisans.Recipe r) { if (r != null) for (int i = 0; i < 6; i++) if (r == ROWS[i]) return i; return -1; }
    static int tierOfU(int id) { for (int i = 0; i < 6; i++) if (U[i] == id) return i; return -1; }
    static int tierOfX(int id) { for (int i = 0; i < 6; i++) if (XBOW[i] == id) return i; return -1; }

    /** A crossbow stringing row: FLETCHING with crossbow string (9438) in. */
    static boolean usesString(Artisans.Recipe r) {
        if (r == null || r.inIds == null || !"FLETCHING".equals(r.trade)) return false;
        for (int in : r.inIds) if (in == STRING) return true;
        return false;
    }

    static Artisans.Recipe row(int i) {
        Artisans.Recipe r = new Artisans.Recipe();
        r.trade = "FLETCHING"; r.name = ROW_NAME[i]; r.product = U[i]; r.amount = 1; r.level = LEVEL[i];
        r.inIds = new int[]{STOCK[i], LIMBS[i]}; r.inAmts = new int[]{1, 1};
        return r;
    }

    /** W86Sinew.addRows (both flags on): the six u rows, all tiers (the guard picks which may run). Returns 6. */
    static int addRows(List<Artisans.Recipe> recipes) {
        for (int i = 0; i < 6; i++) { Artisans.Recipe r = row(i); recipes.add(r); ROWS[i] = r; }
        return 6;
    }

    static boolean makes(List<Artisans.Recipe> recipes, int product, boolean stringing) {
        if (recipes == null) return false;
        for (Artisans.Recipe r : recipes) if (r != null && r.product == product && (!stringing || usesString(r))) return true;
        return false;
    }

    /** One tier, pure: null = live, else why not. Never takes value(9436) / value(9438). */
    static String tierWhy(boolean picked, int vX, int vU, int vStock, int vLimbs, int vBeef, boolean priceRows, boolean midTradeable, boolean makers) {
        if (!picked) return "not in artisans.ubow.tiers";
        if (!priceRows) return "no price row";
        if (!midTradeable) return "9436/9438 untradeable";
        if (!makers) return "no maker";
        if (vBeef <= 0 || vStock <= 0 || vLimbs <= 0) return "value <= 0";
        long rhs = (long) vStock + vLimbs + vBeef;
        if (vX < rhs) return "value(X)=" + vX + " < inputs=" + rhs;
        if (vU < (long) vStock + vLimbs) return "value(U)=" + vU + " < stock+limbs=" + ((long) vStock + vLimbs);
        return null;
    }

    /**
     * The guard, once: both = artisans.ubow && artisans.sinewString. Sets tierLive and, when no tier is live, offWhy
     * ("no live crossbow tier (best X=.. lhs=.. rhs=..)" or the one-flag reason). Returns true iff a tier is live.
     */
    static synchronized boolean check(boolean both, IntUnaryOperator value, IntPredicate tradeable, List<Artisans.Recipe> recipes) {
        if (tierLive != null) return any(tierLive);
        boolean[] live = new boolean[6];
        if (!both) { tierLive = live; offWhy = "needs both artisans.ubow and artisans.sinewString"; return false; }
        boolean mid = tradeable.test(SINEW) && tradeable.test(STRING);
        int vBeef = value.applyAsInt(BEEF);
        int bestX = -1; long bestGap = Long.MIN_VALUE, bestL = 0, bestR = 0;
        StringBuilder gl = new StringBuilder("[A4S] guard:");
        for (int i = 0; i < 6; i++) {
            if (!PICKED[i]) { gl.append(' ').append(NAME[i]).append("=unpicked"); continue; }
            int vX = value.applyAsInt(XBOW[i]), vU = value.applyAsInt(U[i]), vS = value.applyAsInt(STOCK[i]), vL = value.applyAsInt(LIMBS[i]);
            boolean rows = tradeable.test(XBOW[i]) && tradeable.test(U[i]) && tradeable.test(STOCK[i]) && tradeable.test(LIMBS[i]);
            boolean makers = makes(recipes, STOCK[i], false) && makes(recipes, LIMBS[i], false) && makes(recipes, XBOW[i], true) && ROWS[i] != null && recipes.contains(ROWS[i]);
            String why = tierWhy(true, vX, vU, vS, vL, vBeef, rows, mid, makers);
            live[i] = why == null;
            long rhs = (long) vS + vL + vBeef;
            gl.append(' ').append(NAME[i]).append('=').append(live[i] ? "live" : "off").append("(X").append(XBOW[i]).append('=').append(vX).append(" in=").append(rhs)
                    .append(" U=").append(vU).append(" sl=").append((long) vS + vL).append(live[i] ? "" : " " + why.replace(' ', '_')).append(')');
            if (vX - rhs > bestGap) { bestGap = vX - rhs; bestX = XBOW[i]; bestL = vX; bestR = rhs; }
        }
        tierLive = live;
        guardLine = gl.toString();
        if (!any(live)) offWhy = "no live crossbow tier (best X=" + (bestX < 0 ? "none" : String.valueOf(bestX)) + " lhs=" + bestL + " rhs=" + bestR + ")";
        return any(live);
    }

    static boolean any(boolean[] a) { if (a != null) for (boolean b : a) if (b) return true; return false; }
    static boolean live(int i) { boolean[] t = tierLive; return t != null && i >= 0 && i < 6 && t[i]; }

    static String tiersLive() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 6; i++) if (live(i)) b.append(b.length() == 0 ? "" : ",").append(NAME[i]);
        return b.length() == 0 ? (tierLive == null ? "?" : "none") : b.toString();
    }

    /** Target / want of a U or a crossbow X never above SHELF; every other id unchanged. */
    static int shelfCap(int id, int t) { return tierOfU(id) >= 0 || tierOfX(id) >= 0 ? Math.min(t, SHELF) : t; }

    static synchronized int room(long now) {
        long h = Math.floorDiv(now, 3_600_000L);
        if (h != capHourKey) { capHourKey = h; capHourBooked = 0; }
        return Math.max(0, CAP_HOUR - capHourBooked);
    }

    /** choose(): a u row's batches cut to the hour's room; none left = skipped and counted. */
    static synchronized int capTimes(Artisans.Recipe r, long now, int times) {
        if (tier(r) < 0 || times <= 0) return times;
        int room = room(now) / Math.max(1, r.amount);
        if (room <= 0) { capSkips++; return 0; }
        return Math.min(times, room);
    }

    /** buyInputs, before any purchase: false (counted) when this batch would pass the hour cap. */
    static synchronized boolean fits(Artisans.Recipe r, long now, int times) {
        if (tier(r) < 0) return true;
        if (r.amount * times <= room(now)) return true;
        capSkips++;
        return false;
    }

    static synchronized void bought(Artisans.Recipe r, long now, int times) { if (tier(r) >= 0) { room(now); capHourBooked += r.amount * times; } }

    static synchronized void made(Artisans.Recipe r, int n) { if (n > 0 && tier(r) >= 0) ubowMade += n; }

    /** The u-bow tail of the [A4S] hour line (both flags on): counters, live tiers, U and X shelves of the picked tiers. */
    static String tail(IntUnaryOperator stock) {
        StringBuilder u = new StringBuilder(), x = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (!PICKED[i]) continue;
            u.append(u.length() == 0 ? "" : ",").append(U[i]).append(':').append(stock.applyAsInt(U[i]));
            x.append(x.length() == 0 ? "" : ",").append(XBOW[i]).append(':').append(stock.applyAsInt(XBOW[i]));
        }
        return " ubowMade=" + ubowMade + " ucapSkips=" + capSkips + " tiersLive=" + tiersLive() + " shelfU=" + (u.length() == 0 ? "-" : u) + " shelfX=" + (x.length() == 0 ? "-" : x);
    }
}
