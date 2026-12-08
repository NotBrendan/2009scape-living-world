package content.custom;

/**
 * w46-con (the test notes, 2026-11-24): -Dbots.con.ladder, default OFF (needs the live -Dbots.plankTypes). Ordinary bots
 * train Construction the way a 2009 player did: a starter house from the estate agent, then furniture built and removed
 * in it, the piece and the plank following the level. Pure rules and counters only (no engine class at class init) for
 * TestW46Con; the engine side is W46Hooks. With the flag off nothing here is called past a constant-false test: no line,
 * no counter, no RNG draw.
 *
 * Why (q45, 180 min, ~60 bots): 14 plank runs. Only veterans and high-tier bots with 9,000+ gp roll for one (1 in 3 at a
 * trip end); 8 rolls ended "no logs" away from the Exchange; a run is one pack; the build is a flat XP per plank at the
 * portal; bots.con.hotspot builds one chair per house, once.
 *
 *   1 turn     every EVERY-th trip end of a bot that is not broke and not in a crew is a building turn (its own counter
 *              and a name offset, no RNG). The turn waits until a run starts; GAP_MIN minutes between a bot's runs.
 *   2 plank    the best plank for the level that has furniture in a parlour: plain 1, oak 19, teak 35,
 *              mahogany 40. Stepped down when it cannot be had or paid for.
 *   3 supply   planks already banked; else planks bought from bot stock at the Exchange (Ledger.consume pays the
 *              seller) or logs (banked, or bought the same way) sawn at the sawmill for the operator's 2009 fee
 *              (100 / 250 / 500 / 1,500 a plank, coins destroyed), whichever is cheaper a plank; plain planks need
 *              NAILS a plank, held or bought from the smiths' stock. Away from the Exchange with nothing banked: a
 *              walk there (TRIP_REACH tiles at most).
 *   4 caps     a run costs at most RUN_CAP (4,000) gp and PURSE_PCT (25) % of the purse, and leaves RESERVE (5,000) gp plus
 *              the price of a missing house; the world's ladder spends at most HOUR_CAP (10,000) gp and starts at most
 *              HOUR_RUNS (3) runs an hour. House and parlour count and are refused when the hour has less left.
 *   5 house    at the portal: no house -> the estate agent's 1,000 gp starter house and a 1,000 gp parlour. A kitchen
 *              or dining room (5,000 gp each) gives no more XP a plank, so they are bought only with
 *              -Dbots.con.ladder.rooms (then: ROOM_MULT times the price held, the hour cap as above). All coins leave
 *              the game. A room is put into the house's saved room grid only: no house region is built, no teleport.
 *   6 build    the piece with the most XP its level, plank and rooms allow (crude chair 1, wooden bookcase 4, wooden
 *              larder 9, oak chair 19, oak dining table 22, oak armchair 26, carved oak table 31, oak larder 33,
 *              teak armchair 35, teak table 38, mahogany bookcase 40, mahogany table 52), read from the engine's own
 *              Decoration table: planks out of the bank, the house's saved hotspot set, the decoration's own XP.
 *              The piece standing in that hotspot is removed first (nothing comes back), as players do.
 */
final class W46Con {
    private W46Con() { }

    static final String FLAG = "bots.con.ladder";
    static final boolean ON = Boolean.getBoolean(FLAG);

    static final int EVERY = Math.max(1, Integer.getInteger(FLAG + ".every", 3));
    static final int GAP_MIN = Math.max(1, Integer.getInteger(FLAG + ".gapMin", 30));
    static final long RESERVE = Math.max(0, Long.getLong(FLAG + ".reserve", W141Plank.ON ? W141Plank.RESERVE : 5_000L)); // w141 (-Dbots.con.plankSupply): its own default; an explicit .reserve still wins
    static final int PURSE_PCT = Math.max(1, Math.min(100, Integer.getInteger(FLAG + ".pursePct", 25)));
    static final long RUN_CAP = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.cap(FLAG + ".runCap", 4_000L) : Math.max(0, Long.getLong(FLAG + ".runCap", 4_000L)); // w54 F17b
    static final long HOUR_CAP = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.cap(FLAG + ".hourCap", 10_000L) : Math.max(0, Long.getLong(FLAG + ".hourCap", 10_000L)); // w54 F17b
    static final int HOUR_RUNS = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.capInt(FLAG + ".hourRuns", 3) : Math.max(0, Integer.getInteger(FLAG + ".hourRuns", 3)); // w54 F17b
    static final int ROOM_MULT = Math.max(1, Integer.getInteger(FLAG + ".roomMult", 4));
    /** Review fix 1: a kitchen or dining room is 5,000 gp for no XP (every single-plank piece pays the same XP a plank), so they are bought only with this knob on. */
    static final boolean ROOMS_ON = Boolean.getBoolean(FLAG + ".rooms");
    static final int TRIP_REACH = Math.max(1, Integer.getInteger(FLAG + ".tripReach", 300));
    /** One run: a pack of planks at most, never fewer than the plank run's own floor. */
    static final int PACK = 27, MIN = 10;
    /** The estate agent's starter house in Rimmington (the engine's own dialogue: "for 1000 coins") and the parlour (RoomProperties). */
    static final int HOUSE_GP = 1_000, PARLOUR_GP = 1_000;

    // ------------------------------------------------------------------ the ladder
    /** Plank, its log, the sawmill fee a plank (SmartAdventurers.MILL and W7cSkills.PLAIN_ROW), the level of its first ladder piece. */
    static final String[] RUNG_NAME = {"plank", "oak plank", "teak plank", "mahogany plank"};
    static final int[] PLANK = {960, 8778, 8780, 8782};
    static final int[] LOG = {1511, 1521, 6333, 6332};
    static final int[] FEE = {100, 250, 500, 1500};
    static final int[] RUNG_LEVEL = {1, 19, 35, 40};
    /** The rooms the ladder builds in (RoomProperties names) and where each stands in the house grid; the garden is at 4,3 and W13c's chapel at 5,4. */
    static final String[] ROOMS = {"PARLOUR", "KITCHEN", "DINING_ROOM"};
    static final int[] ROOM_X = {4, 3, 4}, ROOM_Y = {4, 4, 5};
    /** Left to -Dbots.con.hotspot (its one chair per house). */
    static final String HOTSPOT_SKIP = "CHAIRS_1";

    static final int BANK = 1, BUY = 2, MILL = 3;
    static final String[] HOW = {"", "banked", "bought", "sawn"};

    /** The highest rung this level builds with (0 = plain planks). */
    static int topRung(int level) { int t = 0; for (int i = 0; i < RUNG_LEVEL.length; i++) if (level >= RUNG_LEVEL[i]) t = i; return t; }
    static int rungOf(int plank) { for (int i = 0; i < PLANK.length; i++) if (PLANK[i] == plank) return i; return -1; }

    /** A per-bot spread so the turns do not all fall on the same trip end. */
    static int offset(String name, int every) { return every <= 1 || name == null ? 0 : Math.floorMod(name.toLowerCase(java.util.Locale.ROOT).hashCode() * 31 + 46, every); }
    /** Is trip end number n (1-based) a building turn. */
    static boolean turnDue(int n, int every, int offset) { return n > 0 && (every <= 1 || (n + offset) % every == 0); }

    static boolean affords(long coins, long cost, long reserve) { return cost >= 0 && coins - cost >= reserve; }
    /** What a missing house and parlour will cost at the portal. */
    static long houseCost(boolean hasHouse, boolean hasParlour) { return (hasHouse ? 0 : HOUSE_GP) + (hasParlour ? 0 : PARLOUR_GP); }
    /** What one run may spend on planks, logs, the sawmill and nails: every cap at once, never below 0. */
    static long budget(long coins, long houseCost, long hourLeft) {
        long b = Math.min(RUN_CAP, coins * PURSE_PCT / 100);
        b = Math.min(b, coins - RESERVE - houseCost);
        return Math.max(0, Math.min(b, hourLeft));
    }
    /** A further room: its Construction level, ROOM_MULT times its price in the purse, and the reserve kept. */
    static boolean roomOk(int level, int roomLevel, long coins, long cost) { return level >= roomLevel && cost > 0 && coins >= cost * ROOM_MULT && affords(coins, cost, RESERVE); }
    /** Review fix 1: may the house, the parlour or a room be paid now: the purse keeps the reserve AND the world's hour has that much left (asked before paying). */
    static boolean mayPay(long coins, long cost, long hourLeft) { return cost > 0 && affords(coins, cost, RESERVE) && hourLeft >= cost; }
    /** Review fix 2: the roof BuildingUtils.buildRoom puts over a ground-floor room, by its exits (RoomProperties name). */
    static String roofOf(boolean[] e) {
        int n = 0; if (e != null) for (boolean x : e) if (x) n++;
        if (n == 4) return "ROOF_4_EXIT";
        if (n == 3 || e == null || e.length < 4 || e[0] != e[2] || e[1] != e[3]) return "ROOF_3_EXIT";
        return "ROOF_2_EXIT";
    }
    /** Review fix 1: which ladder rooms may be bought at all: the parlour always (the ladder needs it), the others only with -Dbots.con.ladder.rooms. */
    static boolean roomAllowed(int slot, boolean roomsOn) { return slot == 0 || roomsOn && slot > 0 && slot < ROOMS.length; }

    /**
     * One source worked out: {how, planks, planks to buy, logs to buy, nail type index or -1, nails to buy, gp}, or null when
     * fewer than MIN planks can be had within the budget. free = units already banked; unit = price of one more; feePer =
     * the sawmill fee a plank. Nails (per > 0): those held first, the rest from the cheapest nail type that covers the
     * shortfall (the fullest shelf when none does), only at the Exchange.
     */
    static int[] fit(int how, int n, int free, int unit, int feePer, boolean atGE, int per, int nailsHeld, int[] nailStock, int[] nailPrice, long budget) {
        int idx = -1;
        if (per > 0 && n * per > nailsHeld) {
            if (atGE && nailStock != null && nailPrice != null) {
                int need = n * per - nailsHeld, full = -1;
                for (int i = 0; i < nailStock.length && i < nailPrice.length; i++) {
                    if (nailStock[i] <= 0 || nailPrice[i] <= 0) continue;
                    if (nailStock[i] >= need && (idx < 0 || nailPrice[i] < nailPrice[idx])) idx = i;
                    if (full < 0 || nailStock[i] > nailStock[full]) full = i;
                }
                if (idx < 0) idx = full;
            }
            n = Math.min(n, (nailsHeld + (idx < 0 ? 0 : nailStock[idx])) / per);
        }
        for (; n >= MIN; n--) {
            int buyNails = per > 0 ? Math.max(0, n * per - nailsHeld) : 0;
            long cost = (long) Math.max(0, n - free) * unit + (long) n * feePer + (buyNails > 0 ? (long) buyNails * nailPrice[idx] : 0);
            if (cost > budget) continue;
            int buy = Math.max(0, n - free);
            return new int[]{how, n, how == BUY ? buy : 0, how == MILL ? buy : 0, buyNails > 0 ? idx : -1, buyNails, (int) Math.min(Integer.MAX_VALUE, cost)};
        }
        return null;
    }

    /**
     * Where one rung's planks come from, decided before anything is bought (see fit for the row). Banked planks first;
     * else the cheaper a plank of buying planks and sawing logs (a tie: buying, it saves the walk to the sawmill).
     * Nothing is bought away from the Exchange.
     */
    static int[] supply(boolean atGE, int bankPlanks, int plankStock, int plankPrice, int bankLogs, int logStock, int logPrice, int fee,
                        int per, int nailsHeld, int[] nailStock, int[] nailPrice, long budget) {
        if (bankPlanks >= MIN) { int[] b = fit(BANK, Math.min(PACK, bankPlanks), PACK, 0, 0, atGE, per, nailsHeld, nailStock, nailPrice, budget); if (b != null) return b; }
        int[] buy = null, mill = null;
        if (atGE && plankPrice > 0 && plankStock > 0 && bankPlanks + plankStock >= MIN) buy = fit(BUY, Math.min(PACK, bankPlanks + plankStock), bankPlanks, plankPrice, 0, true, per, nailsHeld, nailStock, nailPrice, budget);
        int logs = bankLogs + (atGE && logPrice > 0 ? Math.max(0, logStock) : 0);
        if (logs >= MIN) mill = fit(MILL, Math.min(PACK, logs), bankLogs, logPrice, fee, atGE, per, nailsHeld, nailStock, nailPrice, budget);
        if (buy == null || mill == null) return buy != null ? buy : mill;
        return (long) buy[6] * mill[1] <= (long) mill[6] * buy[1] ? buy : mill;
    }

    /** The piece to build next from {planks, level, xp} rows: the most XP its level and planks allow, the higher level on a tie, the first row after that; -1 = none. */
    static int pickPiece(int[][] rows, int left, int level) {
        int best = -1;
        if (rows != null) for (int i = 0; i < rows.length; i++) {
            int[] r = rows[i];
            if (r == null || r.length < 3 || r[0] <= 0 || r[0] > left || r[1] > level || r[2] <= 0) continue;
            if (best < 0 || r[2] > rows[best][2] || r[2] == rows[best][2] && r[1] > rows[best][1]) best = i;
        }
        return best;
    }

    // ------------------------------------------------------------------ the world's hour (flag on only)
    static long hourKey = -1, hourSpent; static int hourRuns;
    static synchronized void roll(long hour) { if (hour != hourKey) { hourKey = hour; hourSpent = 0; hourRuns = 0; } }
    static synchronized long hourLeft(long hour) { roll(hour); return Math.max(0, HOUR_CAP - hourSpent); }
    static synchronized boolean hourOpen(long hour) { roll(hour); return hourRuns < HOUR_RUNS && hourSpent < HOUR_CAP; }
    static synchronized void spend(long hour, long gp) { roll(hour); if (gp > 0) { hourSpent += gp; spent += gp; } }

    // ------------------------------------------------------------------ counters (flag on only)
    static final int[] BY_RUNG = new int[RUNG_NAME.length], BY_HOW = new int[HOW.length];
    static volatile int turns, runs, capped, noSupply, trips, failed, built, pieces, removed, houses, rooms, noHouse, needsTypes;
    static volatile long spent, planks, xp;
    static synchronized void started(long hour, int rung, int how, long gp) {
        roll(hour); hourRuns++; runs++;
        if (rung >= 0 && rung < BY_RUNG.length) BY_RUNG[rung]++;
        if (how > 0 && how < BY_HOW.length) BY_HOW[how]++;
        spend(hour, gp);
    }
    static String line() {
        StringBuilder b = new StringBuilder("[W46] on=[conLadder] turns=" + turns + " runs=" + runs + " capped=" + capped + " noSupply=" + noSupply + " trips=" + trips + " byPlank=");
        for (int i = 0; i < RUNG_NAME.length; i++) b.append(i == 0 ? "" : ",").append(RUNG_NAME[i].replace(" plank", "").replace("plank", "plain")).append(':').append(BY_RUNG[i]);
        b.append(" banked=").append(BY_HOW[BANK]).append(" bought=").append(BY_HOW[BUY]).append(" sawn=").append(BY_HOW[MILL]);
        return b.append(" spent=").append(spent).append(" built=").append(built).append(" pieces=").append(pieces).append(" removed=").append(removed).append(" planks=").append(planks).append(" xp=").append(xp)
                .append(" houses=").append(houses).append(" rooms=").append(rooms).append(" noHouse=").append(noHouse).append(" failed=").append(failed).append(" needsPlankTypes=").append(needsTypes).append(W141Plank.ON ? W141Plank.line() : "").toString(); // w141: its reasons, flag on only
    }
}
