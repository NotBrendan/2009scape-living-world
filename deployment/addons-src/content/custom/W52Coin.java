package content.custom;

import core.game.container.Container;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;

import java.util.Locale;

/**
 * w52 (train-87 Lane A part 2): coin conservation fixes, each behind its own default-off flag.
 *   bots.coin.alchCap        G2  High Alchemy books the whole minted amount (alch x n) against Ledger.ALCH_DAILY_CAP, not alch-cost;
 *                                a short Ledger.consume of bows/nats/fires is rolled back (units supplied back, cap unbooked, nothing minted)
 *   bots.coin.replayVirtual  G3a a Scenarios replayer's teleport fare is a pure coin sink (Wallet.pay): no Exchange rune consume, no
 *                                supplier credit, so the lent coins come back whole (loan - spent sunk + spent sunk = loan)
 *   bots.coin.explorerFloat  G3b the tunnel surveyor's 500 gp toll float is handed over through Ledger.Wallet.give (counted in GIVEN,
 *                                one "[W52] explorerFloat" line) instead of a raw bank add nobody counts; follow-up 11-27: what is left
 *                                of it when the surveyor retires or logs out is sunk through Ledger.Wallet.pay ("[W52] explorerFloat back")
 *   bots.craft.reserveFix    F10 W37Craft reserved run buys keep the MIN_PURSE floor; paid stock that fits neither pack nor bank is
 *                                supplied back to the Exchange (the buyer is the supplier) instead of being dropped; follow-up 11-27:
 *                                a reserved run also spends at most min(purse/4, purse-MIN_PURSE) of its plan-time purse in all (audit-1 F10)
 *   bots.afk.sellFix         G19 owner ::afk sell coins: bank, else pack, else owed (Ledger.Wallet.OFFLINE, collected every 100 ticks)
 * Static init reads system properties only; the hour timer starts only with a w52 flag on.
 */
final class W52Coin {
    static final boolean ALCH_CAP = Boolean.getBoolean("bots.coin.alchCap");
    static final boolean REPLAY_VIRTUAL = Boolean.getBoolean("bots.coin.replayVirtual");
    static final boolean EXPLORER_FLOAT = Boolean.getBoolean("bots.coin.explorerFloat");
    static final boolean RESERVE_FIX = Boolean.getBoolean("bots.craft.reserveFix");
    static final boolean AFK_SELL_FIX = Boolean.getBoolean("bots.afk.sellFix");
    static final boolean ANY = ALCH_CAP || REPLAY_VIRTUAL || EXPLORER_FLOAT || RESERVE_FIX || AFK_SELL_FIX;

    static volatile long alchBooked, alchRefused, alchRolledBack, alchBackUnits, virtualFares, virtualGp, floats, floatGp,
            reserveTrim, reserveBack, reserveBackUnits, sellBank, sellPack, sellOwed, sellOwedGp, floatBacks, floatBackGp, budgetTrim;

    static {
        if (ANY) { // the hour line only with a lane flag on (own daemon timer, as W50Look)
            long ms = Long.getLong("w52.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w52-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String hourLine() {
        return "[W52] hour: alchBooked=" + alchBooked + " alchRefused=" + alchRefused + " alchRolledBack=" + alchRolledBack + " alchBackUnits=" + alchBackUnits
                + " virtualFare=" + virtualFares + " virtualGp=" + virtualGp + " explorerFloat=" + floats + " floatGp=" + floatGp + " floatBack=" + floatBacks + " floatBackGp=" + floatBackGp
                + " reserveTrim=" + reserveTrim + " budgetTrim=" + budgetTrim + " reserveBack=" + reserveBack + " reserveBackUnits=" + reserveBackUnits
                + " sellBank=" + sellBank + " sellPack=" + sellPack + " sellOwed=" + sellOwed + " sellOwedGp=" + sellOwedGp + " supplyRefused=" + supplyRefused
                + " flags=" + (ALCH_CAP ? "A" : "-") + (REPLAY_VIRTUAL ? "V" : "-") + (EXPLORER_FLOAT ? "E" : "-") + (RESERVE_FIX ? "R" : "-") + (AFK_SELL_FIX ? "S" : "-");
    }

    /** Takes up to n units of id from bot stock, paying for them; returns the units taken (Ledger.consume in the world). */
    interface Take { int take(int id, int n); }
    /** Puts n units of id back into bot stock with the buyer as supplier (Ledger.supply in the world). */
    interface Back { void back(int id, int n); }
    /** The day's alchemy allowance (Ledger.alchRoom / unbook in the world). */
    interface Cap { boolean book(long coins); void unbook(long coins); }

    // ------------------------------------------------------------------ G2 bots.coin.alchCap

    /**
     * The whole buy for one alch batch, all or nothing: book the minted gross against the day cap, then take every input; if any
     * take comes back short, every unit already taken is supplied back and the booking is undone. True = all inputs held, mint may follow.
     * ids/need are parallel (bow, nature, fire-or-skipped); need 0 = not needed.
     */
    static boolean buyAll(int[] ids, int[] need, long gross, Cap cap, Take take, Back back, String who) {
        if (!cap.book(gross)) { alchRefused++; System.out.println("[W52] alchCap " + who + " refused: " + gross + " gp would pass the day cap"); return false; }
        int[] got = new int[ids.length];
        for (int i = 0; i < ids.length; i++) {
            if (need[i] <= 0) continue;
            got[i] = Math.max(0, take.take(ids[i], need[i]));
            if (got[i] < need[i]) {
                int units = 0;
                for (int j = 0; j <= i; j++) if (got[j] > 0) { back.back(ids[j], got[j]); units += got[j]; }
                cap.unbook(gross);
                alchRolledBack++; alchBackUnits += units;
                System.out.println("[W52] alchCap " + who + " rollback: " + ids[i] + " short " + got[i] + "/" + need[i] + ", " + units + " units supplied back, " + gross + " gp unbooked");
                return false;
            }
        }
        alchBooked += gross;
        return true;
    }

    /** The world hook: bow x n, nature x n, fire x 5n unless a fire staff; booked as alch x n. */
    static boolean alchBuy(Player bot, int bow, int n, boolean fireStaff, long gross) {
        final Player b = bot;
        return buyAll(new int[]{bow, 561, 554}, new int[]{n, n, fireStaff ? 0 : 5 * n}, gross,
                new Cap() { @Override public boolean book(long c) { return Ledger.alchRoom(c); } @Override public void unbook(long c) { alchUnbook(c); } },
                (id, k) -> Ledger.consume(b, id, k, "alch"), (id, k) -> backOrCount(b, id, k), bot.getUsername());
    }

    /** w64 (c): the world Back. A refused supply is counted (hour line supplyRefused) and logged; false = refused. */
    static volatile int supplyRefused;
    static boolean backOrCount(Player p, int id, int n) { return counted(Ledger.supply(p, id, n), p == null ? "world" : p.getUsername(), id, n); }
    static boolean counted(boolean ok, String who, int id, int n) {
        if (!ok) { supplyRefused++; System.out.println("[W52] supply REFUSED " + who + " " + n + " x " + id + ": the Exchange did not take them"); }
        return ok;
    }

    static void alchUnbook(long coins) {
        synchronized (Ledger.class) { Ledger.alchedToday = Math.max(0, Ledger.alchedToday - coins); Ledger.ALCHED = Math.max(0, Ledger.ALCHED - coins); } // alchRoom is static synchronized on Ledger.class
    }

    // ------------------------------------------------------------------ G3a bots.coin.replayVirtual

    static final java.util.Set<String> VIRTUAL = java.util.concurrent.ConcurrentHashMap.newKeySet();
    static void virtualOn(Player p) { if (p != null) VIRTUAL.add(p.getUsername().toLowerCase(Locale.ROOT)); }
    static void virtualOff(Player p) { if (p != null) VIRTUAL.remove(p.getUsername().toLowerCase(Locale.ROOT)); }
    static boolean isVirtual(Player p) { return p != null && !VIRTUAL.isEmpty() && VIRTUAL.contains(p.getUsername().toLowerCase(Locale.ROOT)); }

    /** The fare as a pure sink: the payer loses cost, nobody is credited, no stock moves. */
    static boolean virtualFare(long cost, java.util.function.LongPredicate sink) { return sink.test(cost); }

    /** The world hook (first line of Ledger.Wallet.payTeleport0): a replayer's teleport fare paid as Wallet.pay. */
    static boolean virtualTeleport(Player p, String why, long cost) {
        boolean ok = virtualFare(cost, c -> Ledger.Wallet.pay(p, c));
        if (ok) { virtualFares++; virtualGp += cost; try { CoinWatch.paid(p, why); } catch (Throwable ignored) { } } // w64 N4: the sunk fare of a replayer still counts in the paid-action alarm (bug 296)
        System.out.println("[W52] replayVirtual " + p.getUsername() + " " + why + " " + cost + " gp " + (ok ? "sunk (no runes taken)" : "FAILED: short"));
        return ok;
    }

    // ------------------------------------------------------------------ G3b bots.coin.explorerFloat

    static final long FLOAT = 500;
    /** The tunneller's toll float through the counted mint path. */
    static void explorerFloat(Player bot) {
        boolean ok = false;
        try { ok = Ledger.Wallet.give(bot, FLOAT); } catch (Throwable ignored) { }
        if (ok) { floats++; floatGp += FLOAT; FLOATED.put(bot.getUsername().toLowerCase(Locale.ROOT), FLOAT); }
        System.out.println("[W52] explorerFloat " + bot.getUsername() + " " + FLOAT + " gp " + (ok ? "given (counted mint, spent only on tolls = sinks)" : "NOT given"));
    }

    /** Surveyors holding a float (lowercase name -> gp handed over). */
    static final java.util.Map<String, Long> FLOATED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Follow-up 11-27: the float's leftover (at most the float, at most the coins held) goes to the sink. -1 = no float held. */
    static long floatBack(java.util.Map<String, Long> floated, String key, long coins, java.util.function.LongPredicate sink) {
        Long f = floated.remove(key);
        if (f == null) return -1;
        long k = Math.min(f, Math.max(0, coins));
        if (k <= 0) return 0;
        return sink.test(k) ? k : 0;
    }
    /** At retirement or logout: sink what is left of the toll float, so the float is a loan that comes back (tolls + leftover = 500). */
    static void floatHome(Player bot) {
        long k = floatBack(FLOATED, bot.getUsername().toLowerCase(Locale.ROOT), Ledger.Wallet.coins(bot), a -> Ledger.Wallet.pay(bot, a));
        if (k < 0) return;
        if (k > 0) { floatBacks++; floatBackGp += k; }
        System.out.println("[W52] explorerFloat back " + bot.getUsername() + " " + k + " gp sunk (left of the " + FLOAT + " gp float)");
    }

    // ------------------------------------------------------------------ F10 bots.craft.reserveFix

    /** How many units a reserved run buy may take: everything above MIN_PURSE (the per-buy quarter rule stays skipped, as planned). */
    static int floorWant(long purse, long unit, long minPurse) {
        long room = purse - minPurse;
        if (room <= 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, room / Math.max(1, unit));
    }
    static int trim(int want, long purse, long unit, long minPurse) {
        int w = Math.min(want, floorWant(purse, unit, minPurse));
        if (w < want) reserveTrim++;
        return w;
    }

    /** Follow-up 11-27 (audit-1 F10 budgetLeft): what a reserved run may spend in all, fixed at plan time. 0 below MIN_PURSE. */
    static long runBudget(long purse, long minPurse) { return Math.max(0, Math.min(purse / 4, purse - minPurse)); }
    /** Units within both the MIN_PURSE floor and the run's budget left. */
    static int budgetWant(int want, long purse, long unit, long minPurse, long budgetLeft) {
        int w = trim(want, purse, unit, minPurse);
        int b = (int) Math.min(Integer.MAX_VALUE, Math.max(0, budgetLeft) / Math.max(1, unit));
        if (b < w) { budgetTrim++; return b; }
        return w;
    }
    /** The reserved-run trim in W37Craft.take: notes the purse before the buy so spent() can charge the budget. */
    static int trimRun(int want, Player p, long unit, long minPurse, W37Craft.Run r) {
        long purse = Ledger.Wallet.coins(p);
        r.w52Purse = purse;
        return budgetWant(want, purse, unit, minPurse, r.w52Budget);
    }
    /** After a reserved buy: the coins it took come off the run's budget. */
    static void spent(Player p, W37Craft.Run r) {
        if (r == null || !r.reserved) return;
        r.w52Budget -= Math.max(0, r.w52Purse - Ledger.Wallet.coins(p));
        r.w52Purse = Ledger.Wallet.coins(p);
    }

    /** Paid stock that did not fit the pack: the bank, else back to bot stock. 1 = banked, 2 = supplied back. */
    static int bankOrBack(java.util.function.IntPredicate bankAdd, Back back, int id, int n) {
        if (bankAdd.test(n)) return 1;
        back.back(id, n);
        reserveBack++; reserveBackUnits += n;
        return 2;
    }
    static void placeStock(Player p, int id, int n) {
        final boolean[] refused = {false};
        int r = bankOrBack(k -> p.getBank().add(new Item(id, k)), (i, k) -> { if (!backOrCount(p, i, k)) refused[0] = true; }, id, n);
        if (r == 1) System.out.println("[W37] " + p.getUsername() + " could not carry " + n + " bought " + W37Craft.nm(id) + ": banked");
        else if (refused[0]) System.out.println("[W52] reserveFix " + p.getUsername() + " pack and bank full: " + n + " x " + id + " LOST (supply refused)");
        else System.out.println("[W52] reserveFix " + p.getUsername() + " pack and bank full: " + n + " x " + id + " supplied back to the Exchange");
    }

    // ------------------------------------------------------------------ G19 bots.afk.sellFix

    /** Where sale coins go: 1 = bank, 2 = pack, 3 = owed. Never lost. */
    static int coinsHome(java.util.function.IntPredicate bankAdd, java.util.function.IntPredicate packAdd, java.util.function.IntConsumer owe, int amt) {
        if (amt <= 0) return 0;
        if (bankAdd.test(amt)) { sellBank++; return 1; }
        if (packAdd.test(amt)) { sellPack++; return 2; }
        owe.accept(amt); sellOwed++; sellOwedGp += amt;
        return 3;
    }
    static void sellCoins(Player p, Container bankC, int amt) {
        final String key = p.getUsername().toLowerCase(Locale.ROOT);
        int r = coinsHome(k -> bankC.add(new Item(995, k)), k -> p.getInventory().add(new Item(995, k)), k -> Ledger.Wallet.OFFLINE.merge(key, (long) k, Long::sum), amt);
        if (r == 3) System.out.println("[W52] sellFix " + p.getUsername() + " bank and pack full: " + amt + " gp owed (collected when there is room)");
    }
}
