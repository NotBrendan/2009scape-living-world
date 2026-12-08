package content.custom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.List;

/**
 * item track w130-w133: triage A1 artisan rows (the design notes). artisan-recipes.json is untouched;
 * each batch is a code row list behind its OWN default-off flag:
 *   -Dartisans.a1.cook  (W130Cook, w130)   -Dartisans.a1.craft (W131Craft, w131)
 *   -Dartisans.a1.orbs  (W132Orbs, w132)   -Dartisans.a1.herb  (W133Herb, w133)
 *   -Dartisans.a1.p3    (W134P3, w134: A1 P3 open set)
 *   -Dartisans.a1.p3b   (W139P3b, w139: A1 batch 2, P3)   -Dartisans.a1.p1b (W140P1b, w140: A1 batch 2, P1)
 *   Batch 2 rows also pass marginOk() at choose time (review MF2b 12-05: the price index is not loaded at startup):
 *   a batch-2 row whose product is worth < 1x or > 3x its inputs (MarketBrain.value now) is skipped for that plan.
 * Artisans.loadRecipes calls add() only when one of them is on (Artisans.A1ROWS), so with all off this class never loads.
 * Pure: no engine import. A row is skipped (counted) if its product already has a row, or it has no inputs.
 */
final class W130Rows {
    static final boolean COOK = Boolean.getBoolean("artisans.a1.cook");
    static final boolean CRAFT = Boolean.getBoolean("artisans.a1.craft");
    static final boolean ORBS = Boolean.getBoolean("artisans.a1.orbs");
    static final boolean HERB = Boolean.getBoolean("artisans.a1.herb");
    static final boolean P3 = Boolean.getBoolean("artisans.a1.p3");
    static final boolean P3B = Boolean.getBoolean("artisans.a1.p3b");
    static final boolean P1B = Boolean.getBoolean("artisans.a1.p1b");
    static volatile int marginSkips;
    static final Set<Artisans.Recipe> ROWS2 = Collections.newSetFromMap(new IdentityHashMap<>());  // batch-2 rows (margin-guarded)
    static final Set<String> SKIP_LOGGED = Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    static final Set<String> UNCHECKED_LOGGED = Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());  // review MF-C1 12-06
    static volatile int added, skipped;
    static final Set<Artisans.Recipe> ROWS = Collections.newSetFromMap(new IdentityHashMap<>());

    /** True for a row this class added (tests skip these like W86Sinew rows). */
    static boolean isRow(Artisans.Recipe r) { return r != null && ROWS.contains(r); }

    static boolean any() { return COOK || CRAFT || ORBS || HERB || P3 || P3B || P1B; }

    /** One row: trade (Artisans.Trade name), product id, name, amount out, level, then input pairs id,amount,id,amount... */
    static Artisans.Recipe row(String trade, int product, String name, int amount, int level, int... in) {
        Artisans.Recipe r = new Artisans.Recipe();
        r.trade = trade; r.product = product; r.name = name; r.amount = Math.max(1, amount); r.level = level;
        int n = in.length / 2;
        r.inIds = new int[n]; r.inAmts = new int[n];
        for (int k = 0; k < n; k++) { r.inIds[k] = in[2 * k]; r.inAmts[k] = Math.max(1, in[2 * k + 1]); }
        return r;
    }

    /** Pure margin filter (tests): keep a row only if out value / in value is in [1, 3]; a price of 1 or less keeps it. */
    static List<Artisans.Recipe> margin(List<Artisans.Recipe> rows, java.util.function.IntUnaryOperator price) {
        List<Artisans.Recipe> keep = new ArrayList<>();
        for (Artisans.Recipe r : rows) {
            Double q = ratio(r, price);
            if (q != null && (q < 1.0 || q > 3.0)) continue;
            keep.add(r);
        }
        return keep;
    }

    /** Choose-time guard (Artisans.choose): true for every row that is not batch 2; for a batch-2 row, true when the
     *  out/in value ratio is in [1, 3] or a price is unknown (<= 1). Logs the first skip per row name. */
    static boolean marginOk(Artisans.Recipe r) {
        if (r == null || !ROWS2.contains(r)) return true;
        Double q = ratio(r, MarketBrain::value);
        if (q == null) { if (UNCHECKED_LOGGED.add(r.name)) System.out.println("[A1Rows] margin unchecked " + r.name); return true; }  // review MF-C1: a price <= 1 keeps the row, visibly
        if (q >= 1.0 && q <= 3.0) return true;
        marginSkips++;
        if (SKIP_LOGGED.add(r.name)) System.out.println("[A1Rows] margin skip " + r.name + " ratio " + String.format("%.2f", q));
        return false;
    }

    /** out value / in value, or null when any price is unknown (<= 1). */
    static Double ratio(Artisans.Recipe r, java.util.function.IntUnaryOperator price) {
        long out, in = 0;
        try {
            int po = price.applyAsInt(r.product); if (po <= 1) return null;
            out = (long) po * r.amount;
            for (int k = 0; k < r.inIds.length; k++) { int pi = price.applyAsInt(r.inIds[k]); if (pi <= 1) return null; in += (long) pi * r.inAmts[k]; }
        } catch (Throwable t) { return null; }
        return in <= 0 ? null : (double) out / in;
    }

    static void add(List<Artisans.Recipe> recipes) {
        List<Artisans.Recipe> batch = new ArrayList<>();
        if (COOK) batch.addAll(W130Cook.rows());
        if (CRAFT) batch.addAll(W131Craft.rows());
        if (ORBS) batch.addAll(W132Orbs.rows());
        if (HERB) batch.addAll(W133Herb.rows());
        if (P3) batch.addAll(W134P3.rows());
        List<Artisans.Recipe> b2 = new ArrayList<>();
        if (P3B) b2.addAll(W139P3b.rows());
        if (P1B) b2.addAll(W140P1b.rows());
        ROWS2.addAll(b2);
        batch.addAll(b2);
        for (Artisans.Recipe r : batch) {
            boolean dup = r.inIds == null || r.inIds.length == 0;
            for (Artisans.Recipe e : recipes) if (e.product == r.product) { dup = true; break; }
            if (dup) { skipped++; continue; }
            recipes.add(r); ROWS.add(r); added++;
        }
        System.out.println("[A1Rows] flags cook=" + COOK + " craft=" + CRAFT + " orbs=" + ORBS + " herb=" + HERB + " p3=" + P3
                + ": rows added " + added + ", skipped " + skipped
                + (P3B || P1B ? "; batch2 p3b=" + P3B + " p1b=" + P1B + " rows " + ROWS2.size() + " (margin checked at choose time)" : ""));
    }
}
