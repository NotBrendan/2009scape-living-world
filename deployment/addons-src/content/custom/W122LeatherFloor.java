package content.custom;

/**
 * w122 (the test notes line 24; the test notes). Two W93 leather knobs, both default 0 = as now:
 *   -Dbots.craft.leather.stockFloor=N  planLeather skips (leatherSkipNone) while the soft-leather (1741) bot stock is under N.
 *   -Dbots.craft.leather.shelfCap=N    W93Leather.pick skips product rows whose bot stock is at or above N (0 = off).
 */
public final class W122LeatherFloor {
    static final int STOCK_FLOOR = Math.max(0, Integer.getInteger("bots.craft.leather.stockFloor", 0));
    static final int SHELF_CAP = Math.max(0, Integer.getInteger("bots.craft.leather.shelfCap", 0));

    /** -Dbots.craft.leather.stockLog=true: the stock read below in the hourly line with both knobs at 0 (the A/B's OFF arm reads it too). */
    static final boolean LOG = Boolean.getBoolean("bots.craft.leather.stockLog");
    static volatile int floorSkips, shelfSkips;

    private W122LeatherFloor() { }

    /** Appended to the W93 leather tail (only when bots.craft.leather is on): empty unless a knob or stockLog is set. */
    static String tail() {
        if (!LOG && STOCK_FLOOR == 0 && SHELF_CAP == 0) return "";
        StringBuilder sb = new StringBuilder(" w122=floor:").append(floorSkips).append(",shelf:").append(shelfSkips);
        try {
            sb.append(" leatherStock=").append(MarketBrain.stockOf(W93Leather.LEATHER)).append(" leatherShelf=");
            for (int i = 0; i < W93Leather.ROWS.length; i++) sb.append(i > 0 ? "," : "").append(W93Leather.ROWS[i][0]).append(':').append(MarketBrain.stockOf(W93Leather.ROWS[i][0]));
        } catch (Throwable t) { sb.append(" leatherStock=?"); }
        return sb.toString();
    }

    /** Pure: skip the leather plan when the stock is under the floor (floor 0 never skips). */
    static boolean belowFloor(int stock, int floor) { return floor > 0 && stock < floor; }

    /** Pure: a product row is full when the cap is on and its shelf stock is at or above it. */
    static boolean shelfFull(int stock, int cap) { return cap > 0 && stock >= cap; }
}
