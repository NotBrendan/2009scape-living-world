package content.custom;

import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.prayer.Prayer;
import core.game.node.entity.player.link.prayer.PrayerType;
import core.game.node.entity.skill.Skills;
import core.game.node.item.Item;
import core.game.world.GameWorld;
import java.util.Locale;

/**
 * w48-prayer (-Dbots.prayer.ladder, default off; the test notes): the engine side of W48Prayer. Called only behind
 * W48Prayer.ON (SmartAdventurers: the trip end before planBoneRun, finishShop, endBone; W6Fight: prayTick and off).
 * No RNG. Coins only move to sellers: every bought bone comes out of bot stock through Ledger.consume, which pays the
 * seller at the guide price and buys fewer when the purse is short. Nothing is made from nothing: the only item adds
 * are the bones consume just returned and bones taken out of the bot's own bank. The burying itself is the bone run's
 * state machine (Brain.boneTick / endBone), with its 5-minute limit, stall count, combat stop and rescue.
 */
final class W48Hooks {
    private W48Hooks() { }

    static long gap() { return SmartAdventurers.FAST ? 120_000L : W48Prayer.GAP_MIN * 60_000L; }
    static int prayer(Player p) { return p.getSkills().getStaticLevel(Skills.PRAYER); }

    // ------------------------------------------------------------------ the turn (trip end, before planBoneRun)

    /** True = this trip end became a ladder bone run or a walk to the Exchange for one (the caller returns). */
    static boolean plan(SmartAdventurers.Brain b, Player bot, long now) {
        if (!PrayerRun.ON) { W48Prayer.needsRun++; return false; } // the bury state machine and its rescue hook are that flag's
        if (!bot.isArtificial() || b.busy() || bot.inCombat() || b.w48Trip > now) return false;
        int lvl = prayer(bot);
        if (lvl >= W48Prayer.GOAL) return false;
        int every = SeedFire.has(bot, W48Prayer.FLAG) ? 1 : W48Prayer.every(lvl);
        if (!b.w48Pending && W48Prayer.turnDue(++b.w48Count, every, W48Prayer.offset(bot.getUsername(), every))) { b.w48Pending = true; W48Prayer.turns++; }
        if (!b.w48Pending || now < b.w48Next) return false;
        if (b.crew != null) return false;
        if (!b.atBank()) { W48Prayer.notBank++; return false; } // the turn stays for the next trip end by a bank
        return run(b, bot, now, true, -1);
    }

    /** {stock, price, ceiling} per W48Prayer.BUY row, read from the market. */
    static int[][] market() {
        int n = W48Prayer.BUY.length;
        int[] stock = new int[n], price = new int[n], ceil = new int[n];
        int[] fallback = {W5bSkills.CEIL_DRAGON, W48Prayer.CEIL_BABY, W5bSkills.CEIL_BIG};
        for (int j = 0; j < n; j++) {
            int id = W48Prayer.ID[W48Prayer.BUY[j]];
            stock[j] = MarketBrain.stockOf(id); price[j] = Ledger.price(id);
            ceil[j] = W5bSkills.boneCeil(SmartAdventurers.Brain.boneRef(id), W5bSkills.CEIL_X, fallback[j]);
        }
        return new int[][]{stock, price, ceil};
    }

    /** Sets up one bone run (banked bones, else bones bought here), or the walk to the Exchange for a purchase. */
    static boolean run(SmartAdventurers.Brain b, Player bot, long now, boolean mayTrip, long tripHour) {
        final int free = bot.getInventory().freeSlots();
        if (free < 1) { W48Prayer.slots++; b.w48Next = now + gap() / 3; return false; }
        final int lvl = prayer(bot);
        final long hour = now / 3_600_000L, coins = Ledger.Wallet.coins(bot);
        int[] bank = new int[W48Prayer.ID.length];
        for (int i = 0; i < bank.length; i++) bank[i] = bot.getBank().getAmount(W48Prayer.ID[i]);
        int[] pick = W48Prayer.banked(bank, free);
        int kind, n, got = 0; long paid = 0;
        if (pick != null) {
            kind = pick[0]; n = pick[1];
            Item it = new Item(W48Prayer.ID[kind], n);
            if (!bot.getBank().remove(it)) { W48Prayer.failed++; b.w48Next = now + gap(); return false; }
            if (!bot.getInventory().add(it)) { bot.getBank().add(it); W48Prayer.failed++; b.w48Next = now + gap(); return false; }
        } else {
            final boolean here = W48Prayer.ANY_BANK || SmartAdventurers.nearGE(bot);
            final boolean slot = W48Prayer.slotHeld(!mayTrip, tripHour, hour); // the arrival of a ladder walk in the hour it set off in: the walk took one of that hour's runs (review fix 1: a later hour counts the run itself)
            final int hourBones = Math.min(W48Prayer.hourBonesLeft(hour, slot), PrayerRun.hourLeft(now));
            final long budget = W48Prayer.budget(coins, lvl, W48Prayer.hourGpLeft(hour, slot));
            int[][] m = market();
            int[] buy = W48Prayer.bought(coins, budget, m[0], m[1], m[2], hourBones, free, here);
            if (buy == null || !here) {
                if (buy != null && mayTrip && !W48Prayer.tripWorth(buy)) W48Prayer.tripSmall++; // too little to walk for: it waits for a trip end at the Exchange
                else if (buy != null && mayTrip && geTrip(b, bot, now, lvl, coins, buy[0])) return true;
                if (buy == null && hourBones <= 0) W48Prayer.capped++; else W48Prayer.noSupply++;
                b.w48Next = now + gap() / 3; // the turn stays; look again in a while
                return false;
            }
            kind = buy[0];
            final int id = W48Prayer.ID[kind];
            got = Ledger.consume(bot, id, buy[1], "prayer"); // pays the sellers at the guide price; fewer when the purse is short, never into debt
            paid = Math.max(0, coins - Ledger.Wallet.coins(bot));
            if (got <= 0) { W48Prayer.failed++; b.w48Next = now + gap(); return false; } // the stock went meanwhile: nothing taken, nothing paid
            PrayerRun.bought(now, got); W48Prayer.buy(hour, got, paid, slot);
            if (W179DragonPurse.ON) { String w179 = W179DragonPurse.tag(kind, W48Prayer.rich(coins), coins, lvl, W48Prayer.RESERVE); if (w179 != null) System.out.println(W179DragonPurse.bought(w179, bot.getUsername(), hour, kind, got, paid, Ledger.Wallet.coins(bot))); } // w179
            if (!bot.getInventory().add(new Item(id, got))) { // paid for, so never lost
                bot.getBank().add(new Item(id, got)); W48Prayer.failed++; b.w48Next = now + gap();
                System.out.println("[W48] " + bot.getUsername() + " could not carry " + got + " bought " + W48Prayer.KIND[kind] + ": banked");
                return false;
            }
            n = got;
        }
        final int id = W48Prayer.ID[kind];
        b.boneId = id; b.boneCount = PrayerRun.inPack(bot, id); b.boneLeft = b.boneCount; b.boneStall = 0; b.boneBought = got; b.boneSpent = paid;
        b.boneXp0 = bot.getSkills().getExperience(Skills.PRAYER); b.bonePrayer0 = lvl;
        b.boneNext = Math.max(b.boneNext, now + gap()); // the old roll rests as long as the ladder does
        Bob.leave(bot, "busy"); b.bone = 1; b.boneStart = now; b.nextThink = now + 2_000;
        b.w48At = now; b.w48Pending = false; b.w48Next = now + gap();
        PrayerRun.RUNS++; PrayerRun.BOUGHT += got; PrayerRun.SPENT += paid; PrayerRun.skip(PrayerRun.R_STARTED, now);
        W48Prayer.started(kind, got > 0);
        BotChat.activity(bot, () -> "burying bones");
        if (W54Fix.PRAYER_LOG) W54Fix.prayerLog(bot.getUsername(), n, b.boneCount); // w54 F8 (-Dbots.prayer.logFix): pack bones held before the run are buried too
        System.out.println("[W48] run " + bot.getUsername() + " -> burying " + (W54Fix.PRAYER_LOG ? b.boneCount : n) + " x " + W48Prayer.KIND[kind] + (got > 0 ? " (bought " + got + " for " + paid + " gp at the Exchange)" : " (from the bank)")
                + " (Prayer " + lvl + ", " + Ledger.Wallet.coins(bot) + " gp left, run " + W48Prayer.runs + ")");
        return true;
    }

    /** The walk to the Exchange (the shop walk W46Hooks.geTrip uses); atExchange makes the run on arrival. Nothing is bought before that. */
    static boolean geTrip(SmartAdventurers.Brain b, Player bot, long now, int lvl, long coins, int kind) {
        if (bot.getLocation().getZ() != 0 || bot.getLocation().getDistance(SmartAdventurers.GRAND_EXCHANGE) > W48Prayer.TRIP_REACH) return false;
        if (P90.climbOut(bot.getLocation(), SmartAdventurers.GRAND_EXCHANGE) != null) return false; // not from inside a dungeon
        if (!W48Prayer.tripSlot(now / 3_600_000L)) { W48Prayer.capped++; return false; } // the hour's runs are taken: no walk
        int hsh = Math.floorMod(bot.getUsername().hashCode(), 25);
        b.shopAt = SmartAdventurers.GRAND_EXCHANGE.transform(hsh % 5 - 2, hsh / 5 - 2, 0); b.shopName = "the Grand Exchange";
        b.shopBuy.clear(); b.pendingJob = null; b.exchangeTrip = false; b.goalTrip = false; b.armourTrip = false;
        b.shopDeadline = now + (SmartAdventurers.FAST ? 180_000 : 480_000); b.shopBest = Double.MAX_VALUE; b.shopStalls = 0;
        b.w48Trip = b.shopDeadline; b.w48Next = now + gap() / 3; W48Prayer.trips++;
        BotChat.activity(bot, () -> "off to the Grand Exchange for bones");
        System.out.println("[W48] trip " + bot.getUsername() + " -> the Grand Exchange for " + W48Prayer.KIND[kind] + " (Prayer " + lvl + ", " + coins + " gp)");
        return true;
    }

    /** finishShop's step while a ladder walk is open. True = this was that walk's arrival; false = some other shop, or too late: the usual finishShop. */
    static boolean atExchange(SmartAdventurers.Brain b, Player bot, long now) {
        final long until = b.w48Trip, walk = SmartAdventurers.FAST ? 180_000 : 480_000; b.w48Trip = 0;
        if (now > until + 60_000 || !SmartAdventurers.nearGE(bot) || !"the Grand Exchange".equals(b.shopName) || !b.shopBuy.isEmpty() || b.pendingJob != null) return false;
        b.shopAt = null; b.nextThink = now + 3_000;
        if (bot.inCombat() || !run(b, bot, now, false, (until - walk) / 3_600_000L)) BotChat.clearActivity(bot); // the deadline less the walk's allowance = when it set off
        return true;
    }

    /** endBone, for a run the ladder started: the fire line and the counters. */
    static void done(SmartAdventurers.Brain b, Player bot, int buried, double xp, boolean gaveUp) {
        b.w48At = 0;
        int kind = W48Prayer.kindOf(b.boneId);
        W48Prayer.done(buried, xp, gaveUp);
        if (buried <= 0) return;
        System.out.println("[W48] ladder " + bot.getUsername() + " buried " + buried + " x " + (kind < 0 ? "bones" : W48Prayer.KIND[kind])
                + String.format(Locale.ROOT, " (+%.1f xp, Prayer %d -> %d, bought %d for %d gp)", xp, b.bonePrayer0, prayer(bot), b.boneBought, b.boneSpent) + (gaveUp ? ", cut short" : ""));
    }

    // ------------------------------------------------------------------ the low boost prayers (W6Fight.prayTick under Prayer 13)

    /** Prayer 4-12 in a fight (only with .lowPrayers=true): the first boost prayers of the style on, off LINGER ticks after the last blow or at the kept points. */
    static void lowPray(AfkTasks.Runner r, int lvl) {
        Player p = r.p;
        try {
            String[] want = W48Prayer.lowPrayers(W6Fight.style(p), lvl);
            if (want.length == 0) { if (r.w6 != null && r.w6.on) W6Fight.off(r); return; }
            W6Fight.St s = W6Fight.st(r);
            double pts = p.getSkills().getPrayerPoints();
            int now = GameWorld.getTicks();
            boolean fight = p.inCombat() || p.getProperties().getCombatPulse().isAttacking();
            if (fight) s.lastFight = now;
            if (!W48Prayer.lowNow(s.on, fight || now - s.lastFight <= W6Combat.LINGER, pts, W48Prayer.LOW_KEEP)) { if (s.on) W6Fight.off(r); return; }
            Prayer pr = p.getPrayer();
            for (String n : W48Prayer.LOW_ALL) { // a style change mid-trip: the other style's prayer goes off
                boolean keep = false; for (String w : want) if (w.equals(n)) keep = true;
                PrayerType t = keep ? null : W6Fight.type(n);
                if (t != null && pr.get(t)) pr.toggle(t);
            }
            boolean any = false;
            for (String n : want) { PrayerType t = W6Fight.type(n); if (t == null) continue; if (!pr.get(t)) pr.toggle(t); if (pr.get(t)) any = true; }
            if (any && !s.on) { s.on = true; W48Prayer.lowFights++; }
        } catch (Throwable ignored) { }
    }

    /** W6Fight.off: the low prayers go off with the stat prayers. */
    static void lowOff(Player p) {
        Prayer pr = p.getPrayer();
        for (String n : W48Prayer.LOW_ALL) { if ("SHARP_EYE".equals(n) || "MYSTIC_WILL".equals(n)) continue; PrayerType t = W6Fight.type(n); if (t != null && pr.get(t)) pr.toggle(t); } // those two are in W6Combat.ALL_STAT already
    }
}
