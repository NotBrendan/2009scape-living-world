package content.custom;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/**
 * w45-ranged (the test notes): the 2009 Ranged kit ladder for ordinary rangers. One -D flag, default OFF; with it
 * off every caller runs train-84's code unchanged (each hook tests ON first; nothing here is read).
 *
 *   -Dbots.ranged.ladder   at the start of a fight trip a ranger (SmartAdventurers.styleOf == RANGED, not one on darts or
 *                          knives) steps up the ladder its levels allow, paid in full:
 *                            bow     shortbow 1, oak 5, willow 20, maple 30, yew 40, magic 50 (shortbows)
 *                            arrows  bronze 1, iron 1, steel 5, mithril 20, adamant 30, rune 40 (never past what the bow fires)
 *                            armour  leather 1, studded 20 (body: Defence 20), green dragonhide 40, blue 50 (bodies: Defence 40);
 *                                    cowl 1, coif 20
 *                          The bow comes first and only has to leave the reserve (above the shortbow also 40 bronze
 *                          arrows' worth when the quiver is low). Arrows are restocked when no usable
 *                          kind is held LOW or more: up to FULL of the best kind whose batch fits ARROW_PCT of the purse
 *                          over the reserve, a kind lower when it does not. Then one armour piece a trip (an empty or
 *                          metal slot before an upgrade) when it costs at most KIT_PCT of the purse over the reserve.
 *                          Price: bot stock at the Exchange when the bot stands there (Ledger.consume pays the maker),
 *                          else a shop at the higher of the 2009 shop price and the guide price (coins leave the game),
 *                          and only when a shop in the bots' shop list sells the item. A rung nothing sells is
 *                          skipped. Rune arrows follow bots.ranged.kit2: bot stock only, 100 a trip, the floor kept.
 *                          With the flag on the old ranger kit and arrow lists are empty (styleKit, supplyNeeds), so a
 *                          ranger's kit has one owner; the last-chance restock and the melee fallback stay.
 *   knobs                  .reserve=300 .low=50 .full=150 .arrowPct=50 .kitPct=60 .perHour=18000 (coins the fleet may
 *                          spend on the ladder in an hour; over it a buy is refused and counted)
 *
 * Lines:
 *   [W45] ladder <bot> buys a <bow or piece> for N gp at <a shop|the Exchange> (Ranged N, <bow|armour> rung a/b)
 *   [W45] restock <bot> buys N x <arrow> for G gp at <a shop|the Exchange> (Ranged N, had H, arrow rung a/b)
 *   hourly [W45] on=[rangedLadder] trips= bows= armour= restocks= arrows= worn= spent= stock= shop= noRoom= poor= capped= hourGp=a/b byBow= byArrow=
 *
 * This class holds the flag, the tables, the pure rules and the counters (plain java, TestW45Ranged). No engine class,
 * no random draw. The hooks are in SmartAdventurers.Brain (w45*), one row and one method in SeedFire, one timer line in MarketBrain.
 */
final class W45Ranged {
    private W45Ranged() { }

    static final String FLAG = "bots.ranged.ladder";
    static final boolean ON = Boolean.getBoolean(FLAG);
    static final int RESERVE = Math.max(0, Integer.getInteger(FLAG + ".reserve", 300));
    /** Arrows are restocked when no usable kind is held this many or more; a restock fills the best kind up to FULL. */
    static final int LOW = Math.max(40, Integer.getInteger(FLAG + ".low", 50)), FULL = Math.max(LOW, Integer.getInteger(FLAG + ".full", 150));
    /** The smallest quiver a restock may leave (train-5's trip minimum: pickTripArrow takes a kind held 40 or more). */
    static final int TRIP_MIN = 40;
    static final int ARROW_PCT = Math.max(1, Math.min(100, Integer.getInteger(FLAG + ".arrowPct", 50))), KIT_PCT = Math.max(1, Math.min(100, Integer.getInteger(FLAG + ".kitPct", 60)));
    static final long HOUR_CAP = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.cap(FLAG + ".perHour", 18_000L) : Math.max(0, Long.getLong(FLAG + ".perHour", 18_000L)); // w54 F16: 18,000 (was 150,000 = ~58% of live fleet coins); F17b: above it only on a farm world with -Dbots.caps.seedOnly

    /** Shortbows, weakest first: item, Ranged level, 2009 shop price. */
    static final int[] BOW = {841, 843, 849, 853, 857, 861}, BOW_LEVEL = {1, 5, 20, 30, 40, 50}, BOW_PRICE = {50, 100, 200, 400, 800, 1600};
    /** Arrows, weakest first: item, Ranged level, weakest bow rung that fires it, 2009 shop price. */
    static final int[] ARROW = {882, 884, 886, 888, 890, 892}, ARROW_LEVEL = {1, 1, 5, 20, 30, 40}, ARROW_BOW = {0, 0, 1, 2, 3, 4}, ARROW_PRICE = {7, 20, 46, 76, 172, 510};
    static final int HEAD = 0, BODY = 4, LEGS = 7, HANDS = 9;
    /** The order slots are looked at: cheapest first. */
    static final int[] SLOTS = {HANDS, LEGS, BODY, HEAD};
    /** Armour {item, slot, Ranged, Defence, 2009 shop price, rank}: rank 0 leather, 1 studded (the coif), 2 green, 3 blue. */
    static final int[][] ARMOUR = {
        {1167, HEAD, 1, 1, 24, 0}, {1169, HEAD, 20, 1, 200, 1},
        {1129, BODY, 1, 1, 21, 0}, {1133, BODY, 20, 20, 850, 1}, {1135, BODY, 40, 40, 7_800, 2}, {2499, BODY, 50, 40, 9_360, 3},
        {1095, LEGS, 1, 1, 20, 0}, {1097, LEGS, 20, 1, 750, 1}, {1099, LEGS, 40, 1, 3_900, 2}, {2493, LEGS, 50, 1, 4_320, 3},
        {1063, HANDS, 1, 1, 18, 0}, {1065, HANDS, 40, 1, 2_500, 2}, {2487, HANDS, 50, 1, 3_000, 3},
    };
    /** Ranger armour the ladder never buys and never takes off: hardleather body (as leather), red and black dragonhide. */
    static final int[][] KEPT = {{1131, 0}, {2501, 4}, {2495, 4}, {2489, 4}, {2503, 5}, {2497, 5}, {2491, 5}};
    static final int TOP_RANK = 3;
    /** A plan row's kind (row = {item, amount, unit price, kind}); WEAR is a piece it owns and only puts on (nothing paid). */
    static final int K_BOW = 0, K_ARROWS = 1, K_ARMOUR = 2, K_WEAR = 3;

    static volatile int trips, bows, armour, restocks, arrows, worn, fromStock, fromShop, noRoom, poor, capped;
    static volatile long spent, hourAt, hourGp;
    static final int[] BY_BOW = new int[BOW.length], BY_ARROW = new int[ARROW.length];

    /** A ranger the ladder leaves alone: bots.ranged.thrown is on, it wields darts or knives and its Ranged is under that lane's cap (the same rule the fight code's thrown guard reads). */
    static boolean onThrown(boolean thrownWeapon, int ranged, int cap) { return thrownWeapon && ranged < cap; }
    static int bowRung(int id) { for (int i = 0; i < BOW.length; i++) if (BOW[i] == id) return i; return -1; }
    static int arrowRung(int id) { for (int i = 0; i < ARROW.length; i++) if (ARROW[i] == id) return i; return -1; }
    /** A piece's rank: 0 leather .. 3 blue, 4-5 red and black; -1 not ranger armour. */
    static int rank(int id) {
        for (int[] a : ARMOUR) if (a[0] == id) return a[5];
        for (int[] k : KEPT) if (k[0] == id) return k[1];
        return -1;
    }
    /** The 2009 shop price of a ladder item; 0 for anything else. */
    static int shopPrice(int id) {
        int b = bowRung(id); if (b >= 0) return BOW_PRICE[b];
        int a = arrowRung(id); if (a >= 0) return ARROW_PRICE[a];
        for (int[] r : ARMOUR) if (r[0] == id) return r[4];
        return 0;
    }
    /** What a shop is paid for one: the higher of the 2009 price and the guide price, never under 1. */
    static long unit(int id, int guide) { return Math.max(1, Math.max(shopPrice(id), guide)); }
    /** The best bow rung for a Ranged level among the bows the caller's tables know; -1 none. */
    static int topBow(int ranged, IntPredicate known) { int t = -1; for (int i = 0; i < BOW.length; i++) if (ranged >= BOW_LEVEL[i] && known.test(BOW[i])) t = i; return t; }
    /** The best arrow rung for a Ranged level and a bow rung; -1 none. */
    static int topArrow(int ranged, int bowRung, IntPredicate known) { int t = -1; for (int i = 0; i < ARROW.length; i++) if (ranged >= ARROW_LEVEL[i] && ARROW_BOW[i] <= bowRung && known.test(ARROW[i])) t = i; return t; }
    /** Coins a buy may take: pct of the purse over the reserve. */
    static long budget(long coins, int reserve, int pct) { return Math.max(0, coins - reserve) * pct / 100; }
    /** Arrows are low when no kind the bow fires at this level is held LOW or more. */
    static boolean low(int topArrow, IntUnaryOperator held, int low) { for (int i = topArrow; i >= 0; i--) if (held.applyAsInt(ARROW[i]) >= low) return false; return true; }

    /**
     * The trip's steps, in the order they are bought: {item, amount, unit price, kind}. Pure: reads only its arguments.
     *   held   units owned anywhere (bank, pack, worn)      wornAt  the item in a slot; 0 none; -1 leave the slot alone
     *   price  what one costs where the bot stands          known   a bow or arrow the fight code's tables know
     *   metal  a worn piece that is metal armour (a ranger takes it off, as the old kit rule did)
     *   avail  units that can be bought where the bot stands: any number when a shop sells the item, bot stock when it
     *          stands at the Exchange, else 0. A rung nothing sells is skipped: the bot stays on the best rung on sale
     * Coins never go under the reserve: every row is checked against what the rows before it left.
     */
    static List<int[]> plan(boolean on, int ranged, int defence, long coins, int wornWeapon, IntUnaryOperator held, IntUnaryOperator wornAt, IntUnaryOperator price, IntPredicate known, IntPredicate metal, IntUnaryOperator avail) {
        List<int[]> out = new ArrayList<>();
        if (!on) return out;
        long purse = coins;
        // the bow: the best it owns, then the best it may use and pay for (weapon first: it only has to leave the reserve)
        int own = -1; for (int i = 0; i < BOW.length; i++) if (known.test(BOW[i]) && ranged >= BOW_LEVEL[i] && (wornWeapon == BOW[i] || held.applyAsInt(BOW[i]) > 0)) own = i;
        int bow = own;
        for (int i = topBow(ranged, known); i > own; i--) {
            if (avail.applyAsInt(BOW[i]) < 1) continue; // review 1: nothing sells it here
            long p = Math.max(1, price.applyAsInt(BOW[i]));
            if (purse - p - arrowFloor(i, ranged, held, price, known) < RESERVE) continue;
            out.add(new int[]{BOW[i], 1, (int) p, K_BOW}); purse -= p; bow = i; break;
        }
        if (bow >= 0 && bow == own && wornWeapon != BOW[bow] && bowRung(wornWeapon) < bow) out.add(new int[]{BOW[bow], 1, 0, K_WEAR});
        if (bow < 0) return out; // no bow: no arrows, no armour (the old last-chance restock and the melee fallback take it from here)
        // arrows: restocked when low, the best kind whose batch fits, a kind lower when it does not
        int top = topArrow(ranged, bow, known);
        if (top >= 0 && low(top, held, LOW)) {
            long b = budget(purse, RESERVE, ARROW_PCT);
            for (int i = top; i >= 0; i--) {
                long p = Math.max(1, price.applyAsInt(ARROW[i])); int h = Math.max(0, held.applyAsInt(ARROW[i]));
                long n = Math.min(Math.min(FULL - h, b / p), Math.max(0, avail.applyAsInt(ARROW[i]))); // review 1, 2: never more than is on sale
                if (n <= 0 || h + n < TRIP_MIN) continue;
                out.add(new int[]{ARROW[i], (int) n, (int) p, K_ARROWS}); purse -= n * p; break;
            }
        }
        // armour: one piece a trip; pass 0 an empty or metal slot, pass 1 an upgrade
        for (int pass = 0; pass < 2; pass++) for (int slot : SLOTS) {
            int w = wornAt.applyAsInt(slot);
            if (w < 0) continue;
            boolean bare = w == 0 || metal.test(w); int cur = bare ? -1 : rank(w);
            if (!bare && cur < 0 || bare != (pass == 0)) continue; // something that is not ranger armour stays on
            for (int r = ARMOUR.length - 1; r >= 0; r--) {
                int[] a = ARMOUR[r];
                if (a[1] != slot || a[5] <= cur || ranged < a[2] || defence < a[3]) continue;
                if (held.applyAsInt(a[0]) > 0) { out.add(new int[]{a[0], 1, 0, K_WEAR}); return out; }
                if (avail.applyAsInt(a[0]) < 1) continue; // review 1: nothing sells it here
                long p = Math.max(1, price.applyAsInt(a[0]));
                if (p > budget(purse, RESERVE, KIT_PCT)) continue;
                out.add(new int[]{a[0], 1, (int) p, K_ARMOUR}); return out;
            }
        }
        return out;
    }

    /** What a bow above the shortbow must leave for arrows when the quiver is low: a trip's worth of the cheapest kind inside the arrow budget (a dear bow never leaves a ranger without arrows). */
    static long arrowFloor(int bowRung, int ranged, IntUnaryOperator held, IntUnaryOperator price, IntPredicate known) {
        if (bowRung <= 0 || !low(topArrow(ranged, bowRung, known), held, LOW)) return 0;
        return (long) TRIP_MIN * Math.max(1, price.applyAsInt(ARROW[0])) * 100 / ARROW_PCT;
    }

    /** The hour as a pure rule (for the unit). */
    static boolean hourRoom(long used, long cost, long cap) { return cost >= 0 && used + cost <= cap; }
    /** The fleet's hour: books a planned buy, or refuses it (the hour starts again an hour after its first buy). */
    static synchronized boolean spend(long now, long cost) {
        if (now - hourAt > 3_600_000L) { hourAt = now; hourGp = 0; }
        if (!hourRoom(hourGp, cost, HOUR_CAP)) { capped++; return false; }
        hourGp += cost;
        return true;
    }
    /** A buy that did not happen, or cost less than booked, gives its hour back. */
    static synchronized void unspend(long cost) { hourGp = Math.max(0, hourGp - Math.max(0, cost)); }
    /** A finished buy's counters. */
    static synchronized void bought(int id, int n, int kind, long paid, boolean stock) {
        spent += paid; if (stock) fromStock++; else fromShop++;
        if (kind == K_BOW) { bows++; int i = bowRung(id); if (i >= 0) BY_BOW[i]++; }
        else if (kind == K_ARROWS) { restocks++; arrows += n; int i = arrowRung(id); if (i >= 0) BY_ARROW[i] += n; }
        else armour++;
    }

    static String a(String name) { return name == null || name.isEmpty() ? "a ?" : ("aeiou".indexOf(Character.toLowerCase(name.charAt(0))) >= 0 ? "an " : "a ") + name; }
    static String stepLine(String bot, int id, String name, long paid, boolean stock, int ranged) {
        int b = bowRung(id);
        return "[W45] ladder " + bot + " buys " + a(name) + " for " + paid + " gp at " + (stock ? "the Exchange" : "a shop") + " (Ranged " + ranged + ", "
                + (b >= 0 ? "bow rung " + (b + 1) + "/" + BOW.length : "armour rung " + (rank(id) + 1) + "/" + (TOP_RANK + 1)) + ")";
    }
    static String restockLine(String bot, int id, String name, int n, long paid, boolean stock, int ranged, int had) {
        return "[W45] restock " + bot + " buys " + n + " x " + name + " for " + paid + " gp at " + (stock ? "the Exchange" : "a shop") + " (Ranged " + ranged + ", had " + had + ", arrow rung " + (arrowRung(id) + 1) + "/" + ARROW.length + ")";
    }
    static String line() {
        StringBuilder b = new StringBuilder("[W45] on=[").append(ON ? "rangedLadder" : "").append("] trips=").append(trips).append(" bows=").append(bows).append(" armour=").append(armour)
                .append(" restocks=").append(restocks).append(" arrows=").append(arrows).append(" worn=").append(worn).append(" spent=").append(spent).append(" stock=").append(fromStock).append(" shop=").append(fromShop)
                .append(" noRoom=").append(noRoom).append(" poor=").append(poor).append(" capped=").append(capped).append(" hourGp=").append(hourGp).append('/').append(HOUR_CAP).append(" byBow=");
        for (int i = 0; i < BY_BOW.length; i++) b.append(i == 0 ? "" : ",").append(BY_BOW[i]);
        b.append(" byArrow=");
        for (int i = 0; i < BY_ARROW.length; i++) b.append(i == 0 ? "" : ",").append(BY_ARROW[i]);
        return b.toString();
    }
}
