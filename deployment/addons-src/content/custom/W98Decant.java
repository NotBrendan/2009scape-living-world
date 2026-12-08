package content.custom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;

/**
 * w98 Herblore H3 decant (-Dartisans.decant, default off; the test notes, design the test notes).
 * The herbalist artisan pours 4 x (3)-dose potions into 3 x (4)-dose + 1 empty vial (229): 12 doses in, 12 out, 0 XP.
 * Rows are built here from the (3)-dose herblore rows already in Artisans.RECIPES (artisan-recipes.json is untouched).
 * Artisans reads the flag itself (Artisans.DECANT), so with the flag off this class is never loaded.
 * Pure: no engine import (Artisans.Recipe is this package's plain holder).
 */
final class W98Decant {
    static final boolean ON = Boolean.getBoolean("artisans.decant");
    static final int VIAL = 229, IN = 4, OUT = 3, DOSE_IN = 3, DOSE_OUT = 4, MAX_TIMES = 10, WANT_CAP = 40;
    /**
     * {(3)-dose id, (4)-dose id}: every (3)-dose herblore product in artisan-recipes.json (25 rows) and its (4)-dose item,
     * confirmed by name ("X(3)" -> "X(4)", lowest unnoted id) in the server's item definitions (rs-harness qt/game/data/configs/
     * item_configs.json, 2026-12-03); TestW98Decant E1 also checks each pair against server.jar's Consumables dose arrays.
     */
    static final int[][] PAIRS = {
            {121, 2428}, {175, 2446}, {115, 113}, {127, 2430}, {3010, 3008}, {133, 2432}, {3034, 3032}, {9741, 9739},
            {139, 2434}, {12142, 12140}, {145, 2436}, {181, 2448}, {151, 2438}, {3018, 3016}, {10000, 9998}, {157, 2440},
            {3026, 3024}, {163, 2442}, {2454, 2452}, {169, 2444}, {3042, 3040}, {189, 2450}, {6687, 6685}, {5945, 5943},
            {5954, 5952}};

    static final Set<Artisans.Recipe> ROWS = Collections.newSetFromMap(new IdentityHashMap<>());
    static volatile long batches, dosesIn, dosesOut, vials, skippedKeep, badDoses;
    static volatile int rowsBuilt, rowsSkipped;

    static boolean isRow(Artisans.Recipe r) { return r != null && ROWS.contains(r); }

    /** The (4)-dose id of a (3)-dose potion, or -1. */
    static int four(int three) { for (int[] p : PAIRS) if (p[0] == three) return p[1]; return -1; }

    /** Doses in and out of one batch (both 12): the row-build and settle check. */
    static boolean conserved(int times) { return IN * DOSE_IN * times == OUT * DOSE_OUT * times; }

    /** Boot (end of Artisans.loadRecipes): tradeability is checked in choose() (the price index is not loaded yet at startup). */
    static List<Artisans.Recipe> rows(List<Artisans.Recipe> recipes) { return rows(recipes, id -> true); }

    /** One decant row per (3)-dose HERBLORE row with a confirmed, tradeable (4) id; the rest skipped (logged once). */
    static synchronized List<Artisans.Recipe> rows(List<Artisans.Recipe> recipes, IntPredicate tradeable) {
        List<Artisans.Recipe> out = new ArrayList<>();
        int skipped = 0;
        for (Artisans.Recipe r : recipes) {
            if (!"HERBLORE".equals(r.trade) || isRow(r) || r.name == null || !r.name.endsWith("(3)") || r.amount != 1) continue;
            int four = four(r.product);
            if (four < 0 || !tradeable.test(four) || !conserved(1)) { skipped++; continue; }
            Artisans.Recipe d = new Artisans.Recipe();
            d.trade = r.trade; d.name = r.name.substring(0, r.name.length() - 3) + "(4)"; d.product = four; d.amount = OUT; d.level = r.level;
            d.inIds = new int[]{r.product}; d.inAmts = new int[]{IN};
            out.add(d); ROWS.add(d);
        }
        rowsBuilt += out.size(); rowsSkipped += skipped;
        System.out.println("[W98] decant rows=" + out.size() + " skipped=" + skipped);
        return out;
    }

    /** The (3) pile a decant never digs under: the shelf hunters buy (design 5). */
    static int keep(int keepInput, int targetThree) { return Math.max(keepInput, targetThree); }

    /** (4) units wanted on the shelf. */
    static int want(int targetFour) { return Math.min(targetFour, WANT_CAP); }

    /** Batches to plan (0 = none): only from (3) surplus above the keep line, only while (4) is under its want, at most 10. */
    static int times(int haveThree, int keepThree, int haveFour, int wantFour) {
        if (haveFour >= wantFour) return 0;
        int free = (haveThree - keepThree) / IN;
        if (free <= 0) { skippedKeep++; return 0; }
        return Math.max(0, Math.min(MAX_TIMES, Math.min(free, (int) Math.ceil((wantFour - haveFour) / (double) OUT))));
    }

    /** Plan score: no RNG draw (a normal row's draw order is unchanged), no glut doubling, no owed lift; under a real mix's scale. */
    static double score(int haveFour, int wantFour, int valueFour) {
        double gap = (wantFour - haveFour) / (double) Math.max(1, wantFour);
        return 0.5 * gap * gap * Math.log10(10 + Math.max(0, valueFour));
    }

    /** Settle (Artisans WORK, after the product is credited): counts, logs, returns the empty vials to credit (= batches). */
    static synchronized int settle(String bot, Artisans.Recipe r, int times) {
        if (times <= 0) return 0;
        boolean ok = conserved(times);
        if (!ok) badDoses++;
        batches += times; dosesIn += (long) IN * DOSE_IN * times; dosesOut += (long) OUT * DOSE_OUT * times; vials += times;
        String three = r.name.substring(0, r.name.length() - 3) + "(3)";
        System.out.println("[Artisans] decant " + bot + " " + IN * times + " x " + three + " -> " + OUT * times + " x " + r.name
                + " +" + times + " vial doses " + IN * DOSE_IN * times + "->" + OUT * DOSE_OUT * times + (ok ? "" : " BAD"));
        return times;
    }

    /** Hourly/at-will counters line. */
    static String tail() {
        return " decant batches=" + batches + " dosesIn=" + dosesIn + " dosesOut=" + dosesOut + " vials=" + vials + " skippedKeep=" + skippedKeep;
    }

    static void resetForTest() { batches = dosesIn = dosesOut = vials = skippedKeep = badDoses = 0; }

    private W98Decant() { }
}
