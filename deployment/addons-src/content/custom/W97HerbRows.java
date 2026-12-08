package content.custom;

/**
 * w97 (the design notes, Herblore H2): -Dbots.herb.moreRows, default OFF.
 *
 * W37Craft.POT_ROWS has 5 rows and nothing between strength (12) and prayer (38). With the flag on, three rows are appended
 * (after the original five, so rows 0-4 keep their indices): restore 22, energy 26, defence 30. pickPotion, the caps, the
 * quarter-purse rule (potFit) and every pay site are unchanged; a row whose secondary is not in the bank, in bot stock or
 * (shop flag 1) at a shop is skipped by pickPotion's own "secs < min" test.
 *
 * Ids are the engine's (server.jar content.global.skill.herblore Herbs, UnfinishedPotion, FinishedPotion, read by reflection
 * 12-03; TestW97HerbRows E1 re-checks them). Rows NOT added, secondary has no source (no bot stock on the farm or live
 * worth naming, no shops.json stock): antipoison 5 (unicorn horn dust 235), agility 34 (toad's legs 2152), combat 36
 * (goat horn dust 9736); blamish oil 25 is a quest oil, not a market potion.
 *
 * Pure class (no engine import): flag, table, the resume tie rule and the per-row counters. Off: W37Craft keeps its own
 * 5-row table, the resume loop keeps "last row wins" and the hourly [W37] line is unchanged.
 */
final class W97HerbRows {
    private W97HerbRows() { }

    static final boolean ON = Boolean.getBoolean("bots.herb.moreRows");

    static final int SPIDER_EGGS = 223, CHOC_DUST = 1975, WHITE_BERRIES = 239;
    /** Same layout as W37Craft.POT_ROWS: {grimy, clean, clean level, unfinished, secondary, potion level, product, shop secondary}. */
    static final int[][] ROWS = {
            {205, 255, 20, 97, SPIDER_EGGS, 22, 127, 0},    // restore: red spiders' eggs from bank or bot stock only
            {205, 255, 20, 97, CHOC_DUST, 26, 3010, 1},     // energy: chocolate dust, shops.json Grand Tree Groceries / Funch's
            {207, 257, 25, 99, WHITE_BERRIES, 30, 133, 0}}; // defence: white berries from bank or bot stock only
    static final String[] UNF = {"HARRALANDER", "HARRALANDER", "RANARR"};
    static final String[] FIN = {"RESTORE_POTION", "ENERGY_POTION", "DEFENCE_POTION"};

    /** base followed by ROWS when on, else base itself (the same array object). */
    static int[][] rows(boolean on, int[][] base) {
        if (!on) return base;
        int[][] t = new int[base.length + ROWS.length][];
        System.arraycopy(base, 0, t, 0, base.length); System.arraycopy(ROWS, 0, t, base.length, ROWS.length);
        return t;
    }
    static String[] names(boolean on, String[] base, String[] extra) {
        if (!on) return base;
        String[] t = new String[base.length + extra.length];
        System.arraycopy(base, 0, t, 0, base.length); System.arraycopy(extra, 0, t, base.length, extra.length);
        return t;
    }

    /** planPotions resume: off = the last row with leftovers wins (t99); on = the highest potion level wins, so clean ranarr
     *  still resumes prayer (38) over defence (30) once the level allows, and harralander resumes energy over restore. */
    static boolean resumeWins(boolean on, int[][] rows, int resume, int i) { return !on || resume < 0 || rows[i][5] > rows[resume][5]; }

    static final int[] RUNS = new int[16];
    static void used(int row) { if (row >= 0 && row < RUNS.length) RUNS[row]++; }

    /** Hourly suffix, ON only: potion runs started per row, named by FIN (W37Craft.FIN_NAMES). */
    static String tail(String[] fin) {
        StringBuilder sb = new StringBuilder(" potRows=");
        for (int i = 0; i < fin.length; i++) sb.append(i == 0 ? "" : ",").append(fin[i].toLowerCase(java.util.Locale.ROOT)).append(':').append(i < RUNS.length ? RUNS[i] : 0);
        return sb.toString();
    }
}
