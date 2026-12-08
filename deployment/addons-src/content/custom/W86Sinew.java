package content.custom;

import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/**
 * w86 A4 root 1 (the design notes): raw beef (2132) -> sinew (9436) -> crossbow string (9438),
 * the root of the 7 crossbow fletching rows that sit INPUT_MISSING. Two artisan rows added in code (never in
 * artisan-recipes.json: Artisans.loadRecipes would then map 2132 -> sinew in the ::afk cook table and change a player's
 * ::afk cook), behind -Dartisans.sinewString (default off). Artisans reads its own static A4S and touches this class only with the
 * flag on, so with it off this class never loads: no row, no line, no timer, no counter.
 *
 *   .shelf   (default 30) target(9436) and target(9438) never above it, demandBoost and a beef glut included.
 *   .capHour (default 60) crossbow strings booked per clock hour, fleet-wide; over it the row is skipped in choose() (capSkips).
 *   margin guard (w101, replaces the w86 per-row compare): the rows work only if a crossbow tier passes W101Ubow.check
 *   (needs -Dartisans.ubow too); else one "[A4S] rows off: <why>" line and the rows are never planned. Checked once, at the
 *   first plan with the market's stock map loaded (the price index is not loaded yet when loadRecipes runs).
 * No coins are made or burnt here: every unit moves bot-to-bot through the ledger's consume / supply as any other row.
 */
final class W86Sinew {
    private W86Sinew() { }

    static final boolean ON = Boolean.getBoolean("artisans.sinewString");
    static final int SHELF = Math.max(0, Integer.getInteger("artisans.sinewString.shelf", 30));
    static final int CAP_HOUR = Math.max(0, Integer.getInteger("artisans.sinewString.capHour", 60));
    static final int BEEF = 2132, SINEW = 9436, STRING = 9438, COOKED_MEAT = 2142;
    /** w101: the rows (sinew, string and the six u-bow rows) are added only with -Dartisans.ubow as well (W101Ubow). */
    static final boolean BOTH = ON && W101Ubow.ON;

    static volatile Artisans.Recipe sinewRow, stringRow;
    static volatile int sinewMade, stringMade, beefUsed, capSkips, xbowMade;
    /** null = guard not checked yet; then true (rows work) or false (rows off, offWhy says why). */
    static volatile Boolean guardOk;
    static volatile String offWhy;
    static long capHourKey = Long.MIN_VALUE;
    static int capHourBooked;
    static boolean flagsSaid;

    static {
        if (ON) { // the hour line only with the flag on (own daemon timer, as W56Follow)
            long ms = Long.getLong("a4s.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("a4s-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine(stockNow(SINEW), stockNow(STRING)) + (BOTH ? W101Ubow.tail(W86Sinew::stockNow) : "")); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static int stockNow(int id) { try { return MarketBrain.stock.getOrDefault(id, 0); } catch (Throwable t) { return -1; } }

    static String flags() { return ON ? "S" + SHELF + "/" + CAP_HOUR + (Boolean.FALSE.equals(guardOk) ? "!" : "") : "-"; }
    static String flagsLine() {
        return "[A4S] flags: sinewString=" + ON + " shelf=" + SHELF + " capHour=" + CAP_HOUR + " ubow=" + W101Ubow.ON + " ubowTiers=" + W101Ubow.TIERS
                + " ubowShelf=" + W101Ubow.SHELF + " ubowCapHour=" + W101Ubow.CAP_HOUR + (BOTH ? "" : " rows off: needs both artisans.ubow and artisans.sinewString");
    }
    static String hourLine(int stock9436, int stock9438) {
        return "[A4S] hour: sinewMade=" + sinewMade + " stringMade=" + stringMade + " beefUsed=" + beefUsed + " capSkips=" + capSkips
                + " xbowMade=" + xbowMade + " stock9436=" + stock9436 + " stock9438=" + stock9438 + " flags=" + flags();
    }

    static Artisans.Recipe row(String trade, String name, int product, int level, int in) {
        Artisans.Recipe r = new Artisans.Recipe();
        r.trade = trade; r.name = name; r.product = product; r.amount = 1; r.level = level;
        r.inIds = new int[]{in}; r.inAmts = new int[]{1};
        return r;
    }

    /**
     * loadRecipes, after the JSON loop: on (= BOTH, w101) the sinew + string rows and the six u-bow rows, never into the cook
     * table. Returns how many were added (0 or 8). Off with sinewString on: the flags line says why, nothing added.
     */
    static int addRows(boolean on, List<Artisans.Recipe> recipes) {
        if (!on) { if (ON && !flagsSaid) { flagsSaid = true; System.out.println(flagsLine()); } return 0; }
        Artisans.Recipe s = row("COOKING", "Sinew", SINEW, 1, BEEF), c = row("CRAFTING", "Crossbow string", STRING, 10, SINEW);
        recipes.add(s); recipes.add(c);
        sinewRow = s; stringRow = c;
        int u = W101Ubow.addRows(recipes); // w101: stock + limbs -> crossbow (u)
        if (!flagsSaid) { flagsSaid = true; System.out.println(flagsLine()); }
        return 2 + u;
    }

    static boolean isRow(Artisans.Recipe r) { return r != null && (r == sinewRow || r == stringRow || W101Ubow.tier(r) >= 0); }

    /**
     * The one accessor for every RECIPES reader outside choose() (Artisans.refineRecipe for PlayerTrades' refine orders,
     * PlayerTrades.want, Companions.errand): the two rows count only with the flag on AND the margin guard passed. Before the
     * first plan has checked the guard (guardOk null) they stay hidden. Callers reach it only behind Artisans.A4S.
     */
    static boolean rowsLive(boolean on) { return on && Boolean.TRUE.equals(guardOk); }
    /** w101: a u row, or a crossbow stringing row, counts only when its own tier passed the guard too (both or none). */
    static boolean rowLive(boolean on, Artisans.Recipe r) {
        if (!rowsLive(on)) return false;
        int t = W101Ubow.tier(r);
        if (t >= 0) return W101Ubow.live(t);
        if (W101Ubow.usesString(r)) return W101Ubow.live(W101Ubow.tierOfX(r.product)); // blurite (no tier): never
        return true;
    }
    static boolean hidden(boolean on, Artisans.Recipe r) { return isRow(r) && !rowLive(on, r); }

    /** choose(): skip a w86/w101 row or a crossbow stringing row unless the guard passed and its tier is live. */
    static boolean skip(Artisans.Recipe r, IntUnaryOperator value, IntPredicate tradeable) {
        if (!isRow(r) && !W101Ubow.usesString(r)) return false;
        return !live(value, tradeable) || !rowLive(true, r);
    }

    /**
     * PlayerTrades.want() for a w86 row: -1 = this row says nothing about id (the caller reads on); else how many the crafter
     * wants. Hidden rows say nothing; a live row wants the shelf less the bank (never 500 as the JSON rows), so a player trade
     * stocks at most SHELF sinew.
     */
    static int want(boolean on, Artisans.Recipe r, int id, int bank) {
        if (!isRow(r) || hidden(on, r) || r.inIds == null) return -1;
        int shelf = W101Ubow.tier(r) >= 0 ? W101Ubow.SHELF : SHELF; // w101: a u row wants stock / limbs up to the u shelf
        for (int in : r.inIds) if (in == id) return Math.max(0, shelf - Math.max(0, bank));
        return -1;
    }

    /**
     * Companions.errand: the rows never back a "get me N sinew" errand, guard or not. The errand's cook leg is the fish-haul
     * cook (SmartAdventurers.java:6403, FISH jobs only) and a cow trip banks raw beef: no path makes sinew, so the order could
     * only end in raw beef or cooked meat. Skipping keeps train-96's "I can't get sinew" reply.
     */
    static boolean errandSkips(Artisans.Recipe r) { return isRow(r); }

    /**
     * The guard, checked once (first plan with stock loaded); prints the rows-off line once. w101 honest margin guard (design
     * 2026-12-03-a4-ubow-root-design.md): the sinew / string rows are live iff at least one crossbow tier is live
     * (W101Ubow.check); value(9436) and value(9438) are never compared. Only one of the two flags on: off.
     */
    static boolean live(IntUnaryOperator value, IntPredicate tradeable) { return live(BOTH, value, tradeable, Artisans.RECIPES); }

    static synchronized boolean live(boolean both, IntUnaryOperator value, IntPredicate tradeable, List<Artisans.Recipe> recipes) {
        if (guardOk != null) return guardOk;
        boolean ok = W101Ubow.check(both, value, tradeable, recipes);
        guardOk = ok;
        if (W101Ubow.guardLine != null) System.out.println(W101Ubow.guardLine); // w101: each tier's verdict and values, once
        if (!ok) { offWhy = W101Ubow.offWhy; System.out.println("[A4S] rows off: " + offWhy); }
        return ok;
    }

    /** The shelf: target or want for 9436 / 9438 never above SHELF; every other id unchanged. */
    static int shelfCap(boolean on, int id, int t) {
        if (on && (id == SINEW || id == STRING)) return Math.min(t, SHELF);
        return on && BOTH ? W101Ubow.shelfCap(id, t) : t; // w101: every U and crossbow X at the u shelf (both flags on)
    }

    static synchronized int room(long now) {
        long h = Math.floorDiv(now, 3_600_000L);
        if (h != capHourKey) { capHourKey = h; capHourBooked = 0; }
        return Math.max(0, CAP_HOUR - capHourBooked);
    }

    /** choose(): the string row's batches cut to the hour's room; none left = skipped and counted (not retried this plan). */
    static synchronized int capTimes(Artisans.Recipe r, long now, int times) {
        if (W101Ubow.tier(r) >= 0) return W101Ubow.capTimes(r, now, times); // w101: u-bows per hour cap
        if (r != stringRow || times <= 0) return times;
        int room = room(now) / Math.max(1, r.amount);
        if (room <= 0) { capSkips++; return 0; }
        return Math.min(times, room);
    }

    /** buyInputs, before any purchase: false (counted) when this batch would pass the hour cap (two crafters planned at once). */
    static synchronized boolean fits(Artisans.Recipe r, long now, int times) {
        if (W101Ubow.tier(r) >= 0) return W101Ubow.fits(r, now, times);
        if (r != stringRow) return true;
        if (r.amount * times <= room(now)) return true;
        capSkips++;
        return false;
    }

    /** buyInputs, on success: book the strings against the hour, count the beef. */
    static synchronized void bought(Artisans.Recipe r, long now, int times) {
        if (W101Ubow.tier(r) >= 0) W101Ubow.bought(r, now, times);
        else if (r == stringRow) { room(now); capHourBooked += r.amount * times; }
        else if (r == sinewRow) beefUsed += r.inAmts[0] * times;
    }

    /** WORK: what came off the bench. */
    static synchronized void made(Artisans.Recipe r, int n) {
        if (n <= 0 || r == null) return;
        if (W101Ubow.tier(r) >= 0) W101Ubow.made(r, n);
        else if (r == sinewRow) sinewMade += n;
        else if (r == stringRow) stringMade += n;
        else if ("FLETCHING".equals(r.trade) && r.inIds != null) for (int in : r.inIds) if (in == STRING) { xbowMade += n; break; }
    }
}
