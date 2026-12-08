package content.custom;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * w147 artisan working capital (the test notes option B, named w143 there): a guild loan.
 * Flag -Dartisans.capital, default OFF. With it off Artisans never calls this class (W147_CAP short-circuits all three
 * hooks), so it never loads.
 *
 * A broke artisan of a listed trade (-Dartisans.capital.trades, default COOKING) whose plan it cannot pay for and whose purse
 * is under SEED borrows from the richest active artisan whose purse is at least LENDER_FLOOR. Coins move bank/pack ->
 * bank as Artisans.fundCrafter2 moves them (Item 995, no Ledger.Wallet give/pay/credit call), so nothing is minted and the
 * artisan pool (sum of Wallet.coins over ARTISAN_BOTS) is the same before and after every move. Repaid the same way once
 * the borrower's purse is over REPAY_LINE, leaving SEED behind. Caps: SEED, PER_BOT_CAP outstanding, HOUR_CAP fleet per
 * clock hour, FLEET_CAP outstanding, DAY_CAP lent per UTC day, LENDER_FLOOR, one loan per borrower per hour.
 * Book: data/eco/w147-capital.json {day, lentToday, debts:{borrower:{lender, gp}}}; unreadable -> lend nothing this boot.
 *
 * Pure rules (loanSize, repaySize, chooseLender, split, move, toJson/fromJson) take plain numbers or the Coins interface,
 * so TestW147Capital runs without a world. Only service()/fitToPurse() touch the game (game thread, artisan pulse).
 */
final class W147Capital {
    static final boolean ON = Boolean.getBoolean("artisans.capital");
    static final long SEED = Long.getLong("artisans.capital.seed", 5_000L);
    static final long PER_BOT_CAP = Long.getLong("artisans.capital.perBot", 5_000L);
    static final long HOUR_CAP = Long.getLong("artisans.capital.hour", 10_000L);
    static final long FLEET_CAP = Long.getLong("artisans.capital.fleet", 25_000L);
    static final long DAY_CAP = Long.getLong("artisans.capital.day", 50_000L);
    static final long LENDER_FLOOR = Long.getLong("artisans.capital.lenderFloor", 500_000L);
    static final long REPAY_LINE = Long.getLong("artisans.capital.repayLine", 10_000L);
    static final String TRADES = System.getProperty("artisans.capital.trades", "COOKING");
    static final long HOUR_MS = 3_600_000L, DAY_MS = 86_400_000L;
    static final int COINS = 995;

    /** Is this trade name listed in -Dartisans.capital.trades (comma list, case-insensitive)? */
    static boolean listed(String trades, String trade) {
        if (trades == null || trade == null) return false;
        for (String s : trades.split(",")) if (s.trim().equalsIgnoreCase(trade)) return true;
        return false;
    }

    /**
     * The loan for this plan, 0 for none: min(SEED - purse, PER_BOT_CAP - debt, HOUR_CAP - lentHour, FLEET_CAP - outstanding,
     * DAY_CAP - lentToday, lenderPurse - LENDER_FLOOR). lastLoanAt < 0 = never.
     */
    static long loanSize(boolean on, boolean tradeListed, long purse, long cost, long debt, long lentHour, long outstanding,
                         long lentToday, boolean hasLender, long lenderPurse, long lastLoanAt, long now) {
        if (!on || !tradeListed || purse >= cost || purse >= SEED || !hasLender) return 0;
        if (lastLoanAt >= 0 && now - lastLoanAt < HOUR_MS) return 0;
        long n = SEED - Math.max(0, purse);
        n = Math.min(n, PER_BOT_CAP - debt);
        n = Math.min(n, HOUR_CAP - lentHour);
        n = Math.min(n, FLEET_CAP - outstanding);
        n = Math.min(n, DAY_CAP - lentToday);
        n = Math.min(n, lenderPurse - LENDER_FLOOR);
        return Math.max(0, n);
    }

    /** What the borrower pays back now: 0 under REPAY_LINE or with no debt, else min(debt, purse - SEED). */
    static long repaySize(long debt, long purse) {
        if (debt <= 0 || purse < REPAY_LINE) return 0;
        return Math.max(0, Math.min(debt, purse - SEED));
    }

    /** Index of the richest purse >= floor that is not the borrower's index, -1 for none. */
    static int chooseLender(long[] purses, int borrower, long floor) {
        int best = -1;
        for (int i = 0; i < purses.length; i++) {
            if (i == borrower || purses[i] < floor) continue;
            if (best < 0 || purses[i] > purses[best]) best = i;
        }
        return best;
    }

    /** n coins taken bank first, then pack: {from bank, from pack}; never more than either holds. */
    static long[] split(long bank, long pack, long n) {
        bank = Math.max(0, bank); pack = Math.max(0, pack); n = Math.max(0, n);
        long b = Math.min(bank, n), i = Math.min(pack, n - b);
        return new long[]{b, i};
    }

    /** A purse's coin piles (Item 995 in bank and pack). */
    interface Coins {
        long bank();
        long pack();
        boolean removeBank(int n);
        boolean removePack(int n);
        boolean addBank(int n);
        boolean addPack(int n);
    }

    /** Moves n coins from's bank then pack -> to's bank; a failed add puts the coins back where they were (fundCrafter2). */
    static long move(Coins from, Coins to, long n) {
        long[] s = split(from.bank(), from.pack(), n);
        long moved = 0;
        if (s[0] > 0 && from.removeBank((int) s[0])) { if (to.addBank((int) s[0])) moved += s[0]; else from.addBank((int) s[0]); }
        if (s[1] > 0 && from.removePack((int) s[1])) { if (to.addBank((int) s[1])) moved += s[1]; else from.addPack((int) s[1]); }
        return moved;
    }

    // ---------------------------------------------------------------- the book (game thread only)
    static final class Debt { String lender; long gp; Debt(String l, long g) { lender = l; gp = g; } }
    static final class Book {
        long day = -1, lentToday;
        final Map<String, Debt> debts = new HashMap<>();
        long outstanding() { long s = 0; for (Debt d : debts.values()) s += Math.max(0, d.gp); return s; }
        long debt(String who) { Debt d = debts.get(key(who)); return d == null ? 0 : d.gp; }
        /** New UTC day: lentToday back to 0; debts never change here. */
        void roll(long now) { long d = Math.floorDiv(now, DAY_MS); if (d != day) { day = d; lentToday = 0; } }
    }

    static String key(String name) { return name == null ? "" : name.toLowerCase(Locale.ROOT); }

    @SuppressWarnings("unchecked")
    static String toJson(Book b) {
        org.json.simple.JSONObject o = new org.json.simple.JSONObject(), d = new org.json.simple.JSONObject();
        o.put("day", b.day); o.put("lentToday", b.lentToday);
        for (Map.Entry<String, Debt> e : b.debts.entrySet()) {
            org.json.simple.JSONObject x = new org.json.simple.JSONObject();
            x.put("lender", e.getValue().lender); x.put("gp", e.getValue().gp);
            d.put(e.getKey(), x);
        }
        o.put("debts", d);
        return o.toJSONString();
    }

    /** null = unreadable (the caller fails closed). */
    static Book fromJson(String s) {
        try {
            org.json.simple.JSONObject o = (org.json.simple.JSONObject) new org.json.simple.parser.JSONParser().parse(s);
            Book b = new Book();
            b.day = ((Number) o.get("day")).longValue();
            b.lentToday = ((Number) o.get("lentToday")).longValue();
            org.json.simple.JSONObject d = (org.json.simple.JSONObject) o.get("debts");
            for (Object k : d.keySet()) {
                org.json.simple.JSONObject x = (org.json.simple.JSONObject) d.get(k);
                long gp = ((Number) x.get("gp")).longValue();
                if (gp < 0 || x.get("lender") == null) return null;
                b.debts.put(key(String.valueOf(k)), new Debt(String.valueOf(x.get("lender")), gp));
            }
            return b;
        } catch (Throwable t) { return null; }
    }

    static Book book;
    static boolean failClosed;
    /** review 12-06 before-live fix: a failed save or a pool MISMATCH stops all further lending this boot (repays still run). */
    static volatile boolean halted;

    /** A move's pool check: before != after halts lending. Returns true when the pool held. */
    static boolean noteMove(long before, long after) {
        if (before == after) return true;
        if (!halted) System.out.println("[W147] lending halted: pool " + before + " -> " + after + " MISMATCH");
        halted = true;
        return false;
    }

    /** A save's result: false halts lending (the book on disk no longer matches the coins). */
    static boolean noteSave(boolean ok) {
        if (!ok) { if (!halted) System.out.println("[W147] lending halted: the book could not be saved"); halted = true; }
        return ok;
    }
    static final Map<String, Long> LAST_LOAN = new HashMap<>();
    static final Set<String> LENT_THIS_PLAN = new HashSet<>();
    static long hourBucket = -1, lentHour, repaidHour, refusedHour, noLenderHour;

    static File file() { return new File(core.ServerConstants.GRAND_EXCHANGE_DATA_PATH, "w147-capital.json"); }

    static synchronized Book ensure() {
        if (book != null || failClosed) return book;
        File f = file();
        if (!f.exists()) { book = new Book(); return book; }
        try {
            Book b = fromJson(new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8));
            if (b == null) throw new IllegalStateException("unreadable book");
            book = b;
            System.out.println("[W147] book loaded: outstanding=" + b.outstanding() + " debts=" + b.debts.size() + " lentToday=" + b.lentToday);
        } catch (Throwable t) {
            failClosed = true;
            System.out.println("[W147] " + f.getName() + " could not be read (" + t + "): no loans or repays this boot, the file is kept as it is");
        }
        return book;
    }

    static void save() {
        if (book == null || failClosed) return;
        try { Ledger.writeAtomic(file(), toJson(book)); noteSave(true); } catch (Throwable t) { System.out.println("[W147] save failed: " + t); noteSave(false); }
    }

    /** buyInputs (Artisans:479): cut this batch to the purse when the artisan owes or was lent coins for this plan. */
    static boolean fitToPurse(core.game.node.entity.player.Player who) {
        if (!ON || who == null) return false;
        String k = key(who.getUsername());
        if (LENT_THIS_PLAN.contains(k)) return fit(true, 0, true);
        Book b = ensure();
        return b != null && fit(ON, b.debt(k), false);
    }

    /** Pure fitToPurse: flag on and (a debt or a loan on this plan). */
    static boolean fit(boolean on, long debt, boolean lentThisPlan) { return on && (debt > 0 || lentThisPlan); }

    static Coins coins(final core.game.node.entity.player.Player p) {
        return new Coins() {
            public long bank() { try { return p.getBank().getAmount(COINS); } catch (Throwable t) { return 0; } }
            public long pack() { try { return p.getInventory().getAmount(COINS); } catch (Throwable t) { return 0; } }
            public boolean removeBank(int n) { return p.getBank().remove(new core.game.node.item.Item(COINS, n)); }
            public boolean removePack(int n) { return p.getInventory().remove(new core.game.node.item.Item(COINS, n)); }
            public boolean addBank(int n) { return p.getBank().add(new core.game.node.item.Item(COINS, n)); }
            public boolean addPack(int n) { return p.getInventory().add(new core.game.node.item.Item(COINS, n)); }
        };
    }

    static long pool() { long s = 0; for (core.game.node.entity.player.Player p : Artisans.ARTISAN_BOTS) if (p != null) s += Ledger.Wallet.coins(p); return s; }

    /** The plan's coin cost as buyInputs counts it (inputs already in the bank are free). */
    static long cost(Artisans.Plan plan, core.game.node.entity.player.Player who) {
        long cost = 0;
        for (int k = 0; k < plan.r.inIds.length; k++) {
            int total = plan.r.inAmts[k] * plan.times, inBank = 0;
            try { inBank = who.getBank().getAmount(plan.r.inIds[k]); } catch (Throwable ignored) { }
            cost += (long) MarketBrain.value(plan.r.inIds[k]) * Math.max(0, total - inBank);
        }
        return cost;
    }

    static void hourLine(long now) {
        long h = Math.floorDiv(now, HOUR_MS);
        if (h == hourBucket) return;
        if (hourBucket >= 0) System.out.println("[W147] hour: lent=" + lentHour + " repaid=" + repaidHour + " out=" + (book == null ? 0 : book.outstanding()) + " refused(cap)=" + refusedHour + " noLender=" + noLenderHour);
        hourBucket = h; lentHour = repaidHour = refusedHour = noLenderHour = 0;
    }

    /** Artisans tick, before buyInputs (Artisans:607): repay first, then maybe one capped loan from the richest artisan. */
    static void service(core.game.node.entity.player.Player bot, Artisans.Plan plan, long now) {
        if (!ON || bot == null || plan == null) return;
        synchronized (Artisans.class) {
            String k = key(bot.getUsername());
            LENT_THIS_PLAN.remove(k);
            Book b = ensure();
            if (b == null) return; // fail closed
            b.roll(now); hourLine(now);
            long purse = Ledger.Wallet.coins(bot), debt = b.debt(k);
            // 1. repay to the lender of record (offline or gone: wait, the debt stays)
            long r = repaySize(debt, purse);
            if (r > 0) {
                Debt d = b.debts.get(k);
                core.game.bots.AIPlayer lender = find(d.lender);
                if (lender != null) {
                    long before = pool();
                    long moved = move(coins(bot), coins(lender), r);
                    long after = pool(); noteMove(before, after);
                    if (moved > 0) { d.gp -= moved; if (d.gp <= 0) b.debts.remove(k); repaidHour += moved; save(); }
                    System.out.println("[W147] repaid " + moved + " " + bot.getUsername() + " -> " + lender.getUsername() + " debt=" + b.debt(k) + " out=" + b.outstanding() + " pool=" + before + "->" + after + " lender=" + Ledger.Wallet.coins(lender) + (before == after ? "" : " MISMATCH"));
                }
                return; // a repaying artisan does not borrow on the same plan
            }
            // 2. a loan
            if (halted) return; // review 12-06: no lending after a failed save or a MISMATCH
            String trade = String.valueOf(Artisans.tradeOf(bot));
            if (!listed(TRADES, trade)) return;
            long cost = cost(plan, bot);
            if (purse >= cost || purse >= SEED) return;
            core.game.bots.AIPlayer lender = null;
            if (debt > 0) { // one lender per debt: only the lender of record lends again
                core.game.bots.AIPlayer l = find(b.debts.get(k).lender);
                if (l != null && Ledger.Wallet.coins(l) >= LENDER_FLOOR) lender = l;
            } else {
                List<core.game.bots.AIPlayer> bots = Artisans.ARTISAN_BOTS;
                core.game.bots.AIPlayer[] arr = bots.toArray(new core.game.bots.AIPlayer[0]);
                long[] p = new long[arr.length]; int me = -1;
                for (int i = 0; i < arr.length; i++) {
                    p[i] = arr[i] != null && arr[i].isActive() ? Ledger.Wallet.coins(arr[i]) : -1;
                    if (arr[i] == bot) me = i;
                }
                int li = chooseLender(p, me, LENDER_FLOOR);
                if (li >= 0) lender = arr[li];
            }
            if (lender == null) { noLenderHour++; return; }
            Long last = LAST_LOAN.get(k);
            long n = loanSize(true, true, purse, cost, debt, lentHour, b.outstanding(), b.lentToday, true, Ledger.Wallet.coins(lender), last == null ? -1 : last, now);
            if (n <= 0) { refusedHour++; return; }
            long before = pool();
            long moved = move(coins(lender), coins(bot), n);
            long after = pool(); noteMove(before, after);
            if (moved > 0) {
                Debt d = b.debts.get(k);
                if (d == null) b.debts.put(k, new Debt(lender.getUsername(), moved)); else d.gp += moved;
                b.lentToday += moved; lentHour += moved; LAST_LOAN.put(k, now); LENT_THIS_PLAN.add(k);
                save();
            }
            System.out.println("[W147] lent " + moved + " " + lender.getUsername() + " -> " + bot.getUsername() + " debt=" + b.debt(k) + " out=" + b.outstanding() + " pool=" + before + "->" + after + " lender=" + Ledger.Wallet.coins(lender) + (before == after ? "" : " MISMATCH"));
        }
    }

    static core.game.bots.AIPlayer find(String name) {
        for (core.game.bots.AIPlayer p : Artisans.ARTISAN_BOTS) if (p != null && p.isActive() && p.getUsername().equalsIgnoreCase(name)) return p;
        return null;
    }
}
