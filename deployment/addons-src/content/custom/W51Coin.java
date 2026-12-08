package content.custom;

import core.game.node.entity.player.Player;
import core.game.node.item.Item;

/**
 * Train-87 Lane A part 1 (w51): coin conservation. Every fix is default off and read once here; the hooks in other files are
 * one guarded line each (`if (W51Coin.FLAG) ... else <old statement>`), so with a flag off its old statement runs unchanged.
 *   bots.coin.settleOwed   G1  Deals.settleOwed: an offline or full-pack gatherer is paid from the artisan's wallet (the artisan
 *                              then sells the goods), or, if the artisan is short, the goods go on the Exchange under the
 *                              gatherer's name. No coins are created (old: Wallet.credit of value x give, minted).
 *   bots.coin.giveBack     G4  Artisans.giveBack / SmartAdventurers.w6BasicStaff: paid-for inputs with no bank room go back
 *                              on the Exchange under the bot's name; only shop-sunk coins are refunded (W8Polish.unplaced rule).
 *   bots.coin.settleStock  G8a Deals.settle: the unsold rest is booked as Exchange stock only when it really left the bank.
 *   bots.coin.playerLoss   G8b AfkMagic.take takes from a real player's bank only what the pack can hold (and puts back a
 *                              refused add); Bounty.playerSold keeps refused bounty coins as owed (collected at login).
 *   bots.coin.addFail      G8c unchecked bank adds after a pay/remove: bank, then pack, then the Exchange under the owner's
 *                              name (coins: owed). Deals trySplit/split-cancel/settle, PlayerTrades.end, deliverTick, W6MagicCast, Bob.
 *   bots.coin.buyInputs    F17 Artisans.buyInputs: the staple coin check counts the shop part once (plus the max(1,v) top-up).
 */
final class W51Coin {
    static final boolean SETTLE_OWED = Boolean.getBoolean("bots.coin.settleOwed");
    static final boolean OWED_PAY = Boolean.getBoolean("bots.coin.settleOwed.pay"); // 11-27 review review: default goods-only (the share goes on the Exchange for the gatherer); on = the artisan buys the share when it can
    static final boolean GIVE_BACK = Boolean.getBoolean("bots.coin.giveBack");
    static final boolean SETTLE_STOCK = Boolean.getBoolean("bots.coin.settleStock");
    static final boolean PLAYER_LOSS = Boolean.getBoolean("bots.coin.playerLoss");
    static final boolean ADD_FAIL = Boolean.getBoolean("bots.coin.addFail");
    static final boolean BUY_INPUTS = Boolean.getBoolean("bots.coin.buyInputs");
    static final boolean ANY = SETTLE_OWED || GIVE_BACK || SETTLE_STOCK || PLAYER_LOSS || ADD_FAIL || BUY_INPUTS;

    static volatile int owedPaid, owedStock, giveBackStock, giveBackRefund, staffStock, settleShort, takeNoRoom, takePutBack, bountyOwed, addPack, addStock, addOwed, buyInputsOk, packRest, millKept;
    static volatile long owedPaidGp, giveBackRefundGp, bountyOwedGp;

    /** Test seam: where goods go on the Exchange (null = Ledger.supply). A headless test has no GE database. */
    interface Sink { void supply(Player who, int id, int n); }
    static volatile Sink SINK;

    static {
        if (ANY) { // the hour line only with a lane flag on (own daemon timer, like W50Look's)
            long ms = Long.getLong("w51.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w51-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String hourLine() {
        return "[W51] hour: owedPaid=" + owedPaid + " owedPaidGp=" + owedPaidGp + " owedStock=" + owedStock + " giveBackStock=" + giveBackStock
                + " giveBackRefund=" + giveBackRefund + " giveBackRefundGp=" + giveBackRefundGp + " staffStock=" + staffStock + " settleShort=" + settleShort
                + " takeNoRoom=" + takeNoRoom + " takePutBack=" + takePutBack + " bountyOwed=" + bountyOwed + " bountyOwedGp=" + bountyOwedGp
                + " addPack=" + addPack + " addStock=" + addStock + " addOwed=" + addOwed + " buyInputsOk=" + buyInputsOk + " packRest=" + packRest + " millKept=" + millKept + " supplyRefused=" + supplyRefused
                + " flags=" + (SETTLE_OWED ? "O" : "-") + (GIVE_BACK ? "G" : "-") + (SETTLE_STOCK ? "S" : "-") + (PLAYER_LOSS ? "P" : "-") + (ADD_FAIL ? "A" : "-") + (BUY_INPUTS ? "B" : "-");
    }

    /** w64 (c) test seam: a sink that can refuse (checked before SINK). */
    interface Sink2 { boolean supply(Player who, int id, int n); }
    static volatile Sink2 SINK2;
    static volatile int supplyRefused;
    /** False = the Exchange refused the units (w64 (c)): counted in the hour line, one line here; the caller must not report them as stocked. */
    static boolean supply(Player who, int id, int n) {
        if (n <= 0) return true;
        Sink2 s2 = SINK2; Sink s = SINK; boolean ok;
        if (s2 != null) ok = s2.supply(who, id, n); else if (s != null) { s.supply(who, id, n); ok = true; } else ok = Ledger.supply(who, id, n);
        if (!ok) { supplyRefused++; System.out.println("[W51] supply REFUSED " + (who == null ? "world" : who.getUsername()) + " " + n + " x " + nm(id) + ": the Exchange did not take them"); }
        return ok;
    }
    static int unit(int id) { return Math.max(1, MarketBrain.value(id)); }
    static String nm(int id) { try { return MarketBrain.name(id); } catch (Throwable t) { return String.valueOf(id); } }

    /** Coins handed back to a bot or player; a refused give (bank and pack full) is kept as owed, never lost. */
    static void coinsTo(Player p, long amount) {
        if (amount <= 0) return;
        if (!Ledger.Wallet.give(p, amount)) Ledger.Wallet.OFFLINE.merge(p.getUsername().toLowerCase(java.util.Locale.ROOT), amount, Long::sum);
    }

    // ---- G1 settleOwed ----

    /** The gatherer's share (give x product) has no place (offline or full bank and pack): the artisan pays its value, or the goods go on the Exchange for the gatherer. */
    static void owedUnplaced(Player artisan, Player gatherer, int product, int give, String why) {
        if (give <= 0) return;
        long coins = (long) unit(product) * give;
        if (OWED_PAY && Ledger.Wallet.pay(artisan, coins)) {
            if (!Ledger.Wallet.credit(gatherer.getUsername(), coins)) Ledger.Wallet.OFFLINE.merge(gatherer.getUsername().toLowerCase(java.util.Locale.ROOT), coins, Long::sum); // D1: an online gatherer with no room for coins is owed them, never lost
            boolean ok = supply(artisan, product, give); // the artisan bought them: its goods to sell
            owedPaid++; owedPaidGp += coins;
            System.out.println("[W51] settleOwed debit " + artisan.getUsername() + " -> " + gatherer.getUsername() + " " + coins + " gp for " + give + " x " + nm(product) + " (" + why + (ok ? ")" : ", goods NOT stocked: supply refused)"));
        } else {
            if (!supply(gatherer, product, give)) { System.out.println("[W51] settleOwed stock " + gatherer.getUsername() + " " + give + " x " + nm(product) + " LOST: supply refused (" + artisan.getUsername() + " short, " + why + ")"); return; } // paid when someone buys them
            owedStock++;
            System.out.println("[W51] settleOwed stock " + gatherer.getUsername() + " " + give + " x " + nm(product) + " on the Exchange (" + artisan.getUsername() + " short, " + why + ")");
        }
    }

    // ---- G4 giveBack / w6BasicStaff ----

    /** Shop-sunk units of each input taken so far: shop[0..upto], 0 after. */
    static int[] sunk(int[] shop, int upto) {
        int[] s = new int[shop.length];
        for (int k = 0; k <= upto && k < shop.length; k++) s[k] = Math.max(0, shop[k]);
        return s;
    }

    /** got x id would not go in the bank: the shop-bought part is refunded (coins that left the game), the rest goes on the Exchange under the bot's name. */
    static void inputUnplaced(Player who, int id, int got, int sunkN, String what) {
        if (got <= 0) return;
        int shopPart = Math.max(0, Math.min(sunkN, got)), goods = got - shopPart;
        long back = (long) unit(id) * shopPart;
        boolean ok = supply(who, id, goods);
        coinsTo(who, back);
        if (goods > 0 && ok) giveBackStock++;
        if (back > 0) { giveBackRefund++; giveBackRefundGp += back; }
        System.out.println("[W51] giveBack " + who.getUsername() + " " + goods + " x " + nm(id) + (ok ? " to the Exchange, " : " LOST (supply refused), ") + back + " gp shop refund (" + what + ", bank full)");
    }

    /** w6BasicStaff runes not placed: fromStock back on the Exchange (the sellers keep their pay), only the shop coins back. Returns the coins handed back. */
    static long staffUnplaced(Player bot, int id, int fromStock, long paid) {
        boolean ok = supply(bot, id, fromStock);
        coinsTo(bot, paid);
        if (fromStock > 0 && ok) staffStock++;
        System.out.println("[W51] giveBack " + bot.getUsername() + " " + Math.max(0, fromStock) + " x " + nm(id) + (ok ? " to the Exchange, " : " LOST (supply refused), ") + Math.max(0, paid) + " gp shop refund (basic staff runes)");
        return Math.max(0, paid);
    }

    // ---- G8a Deals.settle ----

    /** The unsold rest of an offer goes on the Exchange only as far as it is still in the seller's bank. Returns the units booked. */
    static int restStock(Player seller, int id, int n) {
        if (n <= 0) return 0;
        int have = 0; try { have = seller.getBank().getAmount(id); } catch (Throwable ignored) { }
        int k = Math.min(n, have);
        if (k > 0 && seller.getBank().remove(new Item(id, k))) { if (!supply(seller, id, k)) { boolean kept = seller.getBank().add(new Item(id, k)); System.out.println("[W51] settleStock " + seller.getUsername() + " " + k + " x " + nm(id) + " refused by the Exchange: " + (kept ? "back in the bank" : "LOST")); return 0; } } else k = 0; // w64 (c)
        if (k < n) { settleShort++; System.out.println("[W51] settleStock " + seller.getUsername() + " " + (n - k) + " x " + nm(id) + " not in the bank, not booked (" + k + " booked)"); }
        return k;
    }

    // ---- G8b real players ----

    /** AfkMagic.take: bank -> pack only when the pack can hold it; a refused add goes back in the bank. */
    static boolean takeFit(Player p, int id, int n, boolean stack) {
        if (n <= 0) return true;
        int free = p.getInventory().freeSlots();
        boolean room = stack ? (p.getInventory().getAmount(id) > 0 || free > 0) : free >= n;
        if (!room) { takeNoRoom++; System.out.println("[W51] take " + p.getUsername() + " " + n + " x " + nm(id) + " left in the bank (pack has " + free + " free)"); return false; }
        if (p.getBank().getAmount(id) < n || !p.getBank().remove(new Item(id, n))) return false;
        int lost = 0;
        if (stack) { if (!p.getInventory().add(new Item(id, n))) lost = n; }
        else for (int i = 0; i < n; i++) if (!p.getInventory().add(new Item(id))) lost++;
        if (lost > 0) { if (!p.getBank().add(new Item(id, lost))) place(p, id, lost, "afk take"); takePutBack++; System.out.println("[W51] take " + p.getUsername() + " " + lost + " x " + nm(id) + " back in the bank (pack refused)"); return false; }
        return true;
    }

    /** Bounty.playerSold: coins into the bank, else the pack, else kept as owed (collected at the next login). */
    static void bountyCoins(Player player, long paid) {
        if (paid <= 0) return;
        int c = (int) Math.min(Integer.MAX_VALUE, paid);
        if (player.getBank().add(new Item(995, c)) || player.getInventory().add(new Item(995, c))) return;
        Ledger.Wallet.OFFLINE.merge(player.getUsername().toLowerCase(java.util.Locale.ROOT), paid, Long::sum);
        bountyOwed++; bountyOwedGp += paid;
        System.out.println("[W51] bounty " + player.getUsername() + " " + paid + " gp kept as owed (bank and pack full)");
    }

    // ---- G8c unchecked adds ----

    /** n x id that p paid for (or was handed): bank, then pack, then the Exchange under p's name (coins: owed). Never lost. */
    static void place(Player p, int id, int n, String what) {
        if (n <= 0) return;
        if (p.getBank().add(new Item(id, n))) return;
        if (p.getInventory().add(new Item(id, n))) { addPack++; System.out.println("[W51] addFail " + p.getUsername() + " " + n + " x " + nm(id) + " in the pack (bank full, " + what + ")"); return; }
        if (id == 995) { Ledger.Wallet.OFFLINE.merge(p.getUsername().toLowerCase(java.util.Locale.ROOT), (long) n, Long::sum); addOwed++; System.out.println("[W51] addFail " + p.getUsername() + " " + n + " gp kept as owed (" + what + ")"); return; }
        if (!supply(p, id, n)) { System.out.println("[W51] addFail " + p.getUsername() + " " + n + " x " + nm(id) + " LOST: bank and pack full and supply refused (" + what + ")"); return; } // w64 (c)
        addStock++;
        System.out.println("[W51] addFail " + p.getUsername() + " " + n + " x " + nm(id) + " to the Exchange (bank and pack full, " + what + ")");
    }

    /** Follow-up 11-27 (G8 items 6-7): n x id bought into the pack one at a time (as the quest code does); what does not fit goes to place(). Returns the count in the pack. */
    static int packOr(Player p, int id, int n, String what) {
        if (n <= 0) return 0;
        int in = 0;
        while (in < n && p.getInventory().add(new Item(id, 1))) in++;
        if (in < n) { packRest++; System.out.println("[W51] addFail " + p.getUsername() + " pack full: " + (n - in) + " of " + n + " x " + nm(id) + " placed (" + what + ")"); place(p, id, n - in, what); }
        return in;
    }

    /** Follow-up 11-27 (G8 item 6, millTick): planks used = build, from the bank first, then the pack; {fromBank, fromPack}. */
    static int[] useSplit(int build, int bank, int pack) {
        int fb = Math.max(0, Math.min(build, bank));
        int fp = Math.max(0, Math.min(build - fb, pack));
        return new int[]{fb, fp};
    }
    /** millTick's build: removes exactly the planks used (the old line took every plank in the pack whatever build was). */
    static void millUse(Player bot, int plank, int build) {
        int inv = bot.getInventory().getAmount(plank);
        int[] s = useSplit(build, bot.getBank().getAmount(plank), inv);
        if (s[0] > 0) bot.getBank().remove(new Item(plank, s[0]));
        if (s[1] > 0) bot.getInventory().remove(new Item(plank, s[1]));
        if (inv > s[1]) { millKept += inv - s[1]; System.out.println("[W51] addFail " + bot.getUsername() + " sawmill build " + build + ": " + (inv - s[1]) + " x " + nm(plank) + " kept in the pack"); }
    }

    // ---- F17 buyInputs ----

    /** The extra coins a shop buy needs beyond the guide cost already counted: max(1,v) per unit is paid, v per unit is in cost. */
    static long shopExtra(int value, int shopUnits) { return (long) (Math.max(1, value) - Math.max(0, value)) * Math.max(0, shopUnits); }
    /** Old (double-counting) check: refuse when coins < cost + max(1,v) x shop. */
    static boolean oldRefuses(long coins, long cost, int value, int shopUnits) { return coins < cost + (long) Math.max(1, value) * shopUnits; }
    /** Fixed check: refuse when coins < cost + every shop input's top-up so far. */
    static boolean newRefuses(long coins, long cost, long extraSoFar) { return coins < cost + extraSoFar; }
    /** The flagged check in buyInputs; counts (and logs) a batch the old check would have refused. */
    static boolean staplesRefuse(Player who, long cost, long extraSoFar, int value, int shopUnits) {
        long coins = Ledger.Wallet.coins(who);
        boolean refuse = newRefuses(coins, cost, extraSoFar);
        if (!refuse && oldRefuses(coins, cost, value, shopUnits)) { buyInputsOk++; System.out.println("[W51] buyInputs " + who.getUsername() + " affords staples: " + coins + " gp, cost " + (cost + extraSoFar) + " (old check wanted " + (cost + (long) Math.max(1, value) * shopUnits) + ")"); }
        return refuse;
    }
}
