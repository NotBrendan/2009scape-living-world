package content.custom;

import content.global.skill.slayer.Master;
import content.global.skill.slayer.SlayerEquipmentFlags;
import content.global.skill.slayer.Tasks;
import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.node.item.Item;
import core.game.world.map.Location;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * w47-slayer (the test notes): the engine side of -Dbots.slayer.ladder. Every caller is behind W47Slayer.ON, so with
 * the flag off this class is never initialised. The rules are W47Slayer's; this class reads the bot, asks Slayer's own open
 * check, pays through Ledger.Wallet and prints. No RNG draw. Coins only leave the bot (the earmuffs, the fare).
 */
final class W47Hooks {
    private W47Hooks() { }

    /** Mazchna's tile (masterAt, stand: the nav grid has Canifis, so no stand-in tile is needed). */
    static final Location AT = Location.create(W47Slayer.MAZ_X, W47Slayer.MAZ_Y, 0);
    static final Map<String, Long> NEXT_LOG = new ConcurrentHashMap<>();
    private static volatile Set<Tasks> allowM, servedM;

    /** The switches the ladder is built on (the live start line has them all). Off: every hook returns what it was given. */
    static boolean ready() { return W47Slayer.ON && Slayer.ON && Slayer.VANNAKA && Slayer.FIX6 && Slayer.OPEN_CHECK; }

    static Location at() { return AT; }

    static Master master(int rung) { return rung < 0 ? null : Master.valueOf(W47Slayer.RUNG[rung]); }
    static int index(Master m) { return m == null ? W47Slayer.NONE : W47Slayer.index(m.name()); }

    // ---------------- Mazchna's list ----------------

    /** Master.MAZCHNA.tasks with Slayer level 1 and no quest, minus Slayer.VANNAKA_DENY (W9Chaeldar's rule). */
    static Set<Tasks> allow() {
        Set<Tasks> a = allowM;
        if (a != null) return a;
        EnumSet<Tasks> out = EnumSet.noneOf(Tasks.class);
        for (Master.Task mt : Master.MAZCHNA.tasks) if (mt != null && mt.task != null && W9Chaeldar.listed(mt.task.levelReq, mt.task.questReq != null, mt.task.name())) out.add(mt.task);
        allowM = a = Collections.unmodifiableSet(out);
        return a;
    }

    /** allow() minus the tasks no JOBS hunt serves, cached once the hunts are built (Slayer.served's rule), printed once. */
    static Set<Tasks> served() {
        Set<Tasks> s = servedM;
        if (s != null) return s;
        Set<String> jn = new HashSet<>();
        boolean hunts = false;
        for (SmartAdventurers.Job j : SmartAdventurers.JOBS) { if (j.hunt != null) hunts = true; String[] n = Slayer.jobNames(j); if (n != null) for (String x : n) if (x != null) jn.add(x.toLowerCase(Locale.ROOT)); }
        EnumSet<Tasks> out = EnumSet.noneOf(Tasks.class);
        for (Tasks t : allow()) for (String n : Slayer.npcNames(t)) if (jn.contains(n)) { out.add(t); break; }
        if (jn.isEmpty() || !hunts) return out;
        servedM = out;
        System.out.println("[Slayer] Mazchna list " + out.size() + ": " + out);
        return out;
    }

    static boolean onList(Master m, Tasks t) {
        if (m == null || t == null) return false;
        for (Master.Task mt : m.tasks) if (mt != null && mt.task == t) return true;
        return false;
    }

    // ---------------- Slayer-only tasks ----------------

    static boolean held(Player p, int idx) {
        int id = W47Slayer.ONLY_ITEM[idx], slot = W47Slayer.ONLY_SLOT[idx];
        if (id <= 0) return true;
        Item w = slot >= 0 ? p.getEquipment().get(slot) : null;
        return w != null && w.getId() == id || p.getInventory().getAmount(id) > 0 || p.getBank().getAmount(id) > 0;
    }

    /** Brain.deadlyFor hook: the banshee rule wants the earmuffs worn; held (pack, bank) is enough, they go on at the trip's start. */
    static boolean kitHeld(Player p, String huntNameLower) {
        if (!ready() || p == null) return false;
        int i = W47Slayer.kitFor(huntNameLower);
        return i >= 0 && held(p, i);
    }

    /**
     * The master's list for this bot: `allow` plus the Slayer-only tasks it qualifies for. buy (only at the master, with no task
     * held): a bot that lacks only the kit buys it there if W47Slayer.mayBuy allows. Never removes a task.
     */
    static Set<Tasks> add(SmartAdventurers.Brain b, Master to, Set<Tasks> allow, boolean buy) {
        if (!ready() || b == null || b.bot == null || allow == null) return allow;
        Player p = b.bot;
        Master m = to == null ? Master.TURAEL : to;
        Set<Tasks> out = null; StringBuilder names = null;
        int slayer = p.getSkills().getStaticLevel(Skills.SLAYER), combat = b.effectiveCombat(), hp = p.getSkills().getStaticLevel(Skills.HITPOINTS);
        for (int i = 0; i < W47Slayer.ONLY.length; i++) {
            Tasks t;
            try { t = Tasks.valueOf(W47Slayer.ONLY[i]); } catch (Throwable x) { continue; }
            if (!onList(m, t)) continue;
            if (allow.contains(t)) { if (buy && !held(p, i) && W47Slayer.qualifies(i, slayer, t.levelReq, combat, hp, SlayerOnly.huntOpen(p, t), true)) buyKit(p, i, m, slayer); continue; } // given by -Dbots.slayer.only1 already: only the kit is missing
            boolean open = SlayerOnly.huntOpen(p, t), kit = held(p, i);
            if (!kit && buy && W47Slayer.qualifies(i, slayer, t.levelReq, combat, hp, open, true)) kit = buyKit(p, i, m, slayer);
            String no = W47Slayer.refusal(i, slayer, t.levelReq, combat, hp, open, kit);
            if (no != null) { ("level".equals(no) ? W47Slayer.refusedLevel : "gate".equals(no) ? W47Slayer.refusedGate : W47Slayer.refusedKit).incrementAndGet(); continue; }
            if (out == null) { out = allow.isEmpty() ? EnumSet.noneOf(Tasks.class) : EnumSet.copyOf(allow); names = new StringBuilder(); }
            out.add(t); names.append(names.length() == 0 ? "" : ",").append(t.name());
            if (buy) W47Slayer.offered.incrementAndGet();
        }
        if (out != null && buy) System.out.println("[W47] only " + p.getUsername() + " may be given " + names + " at " + Slayer.masterName(m) + " (Slayer " + slayer + ", combat " + combat + ")");
        return out == null ? allow : out;
    }

    /** The kit from the master's shop at the 2009 price: coins destroyed (Wallet.payFee), the item to the bank. False = not bought. */
    static boolean buyKit(Player p, int idx, Master m, int slayer) {
        int id = W47Slayer.ONLY_ITEM[idx]; long price = W47Slayer.ONLY_PRICE[idx];
        long now = System.currentTimeMillis(), hour = W47Slayer.hour(now), coins = Ledger.Wallet.coins(p);
        if (!W47Slayer.mayBuy(coins, price, W47Slayer.hourLeft(hour))) { if (coins - price >= W47Slayer.RESERVE) W47Slayer.capped.incrementAndGet(); return false; }
        Item it = new Item(id, 1);
        if (!p.getBank().hasSpaceFor(it) && !p.getInventory().hasSpaceFor(it)) return false;
        if (!Ledger.Wallet.payFee(p, price, W47Slayer.ONLY_KIT[idx])) return false;
        W47Slayer.spend(hour, price);
        if (!p.getBank().add(it) && !p.getInventory().add(it)) { try { Failures.Econ.itemLost(p, id, 1, W47Slayer.ONLY_KIT[idx], "-"); } catch (Throwable ignored) { } return false; }
        W47Slayer.kitBought.incrementAndGet();
        System.out.println("[W47] kit " + p.getUsername() + " buys " + W47Slayer.ONLY_KIT[idx] + " from " + Slayer.masterName(m) + " for " + price + " gp (Slayer " + slayer + ", " + Ledger.Wallet.coins(p) + " gp left)");
        return true;
    }

    /**
     * Brain.start, every job (hunt or not; it runs above the only1 kit line, so the hat is remembered here). The engine's
     * equipment flag always follows what is worn: BansheeNPC reads SlayerEquipmentFlags, which the engine only refreshes in
     * EquipHandler (a player's click) and on death, so a change made through the container does not count until updateFlags.
     *  - a hunt that needs the kit: it is worn (from the pack or the bank, never bought here), the hat it replaces goes to the
     *    bank and is remembered in the bot's Slayer state;
     *  - any other job with the kit still on: the kit goes to the bank and the remembered hat, if the bot still holds it, back on;
     *  - then the flag is recomputed from the equipment, whatever happened (also when the bot's own gear swap took the kit off).
     */
    static void kit(SmartAdventurers.Brain b, Player p, HuntMap.Hunt h) {
        if (!ready() || p == null) return;
        Slayer.St s = b == null ? null : b.slaySt;
        int need = h == null ? -1 : W47Slayer.kitFor(h.name);
        try {
            for (int i = 0; i < W47Slayer.ONLY.length; i++) {
                int id = W47Slayer.ONLY_ITEM[i], slot = W47Slayer.ONLY_SLOT[i];
                if (id <= 0) continue;
                Item worn = p.getEquipment().get(slot);
                int step = W47Slayer.kitStep(i == need, worn != null && worn.getId() == id);
                if (step == W47Slayer.WEAR) wear(s, p, i, worn, h);
                else if (step == W47Slayer.OFF) takeOff(s, p, i, worn);
            }
        } catch (Throwable t) { System.out.println("[W47] kit " + p.getUsername() + ": " + t); }
        flag(p, need >= 0);
    }

    static void wear(Slayer.St s, Player p, int i, Item worn, HuntMap.Hunt h) {
        int id = W47Slayer.ONLY_ITEM[i];
        boolean got = false;
        if (p.getInventory().getAmount(id) > 0) got = p.getInventory().remove(new Item(id, 1));
        else if (p.getBank().getAmount(id) > 0) got = p.getBank().remove(new Item(id, 1));
        if (!got) { W47Slayer.kitMissing.incrementAndGet(); System.out.println("[W47] kit " + p.getUsername() + " has no " + W47Slayer.ONLY_KIT[i] + " for the " + h.name.toLowerCase(Locale.ROOT) + "s"); return; }
        if (worn != null) p.getEquipment().remove(worn);
        if (!p.getEquipment().add(new Item(id, 1), -1, true, false)) { // as SlayerOnly.kit: back as it was
            if (worn != null) p.getEquipment().add(worn, -1, true, false);
            if (!p.getBank().add(new Item(id, 1))) p.getInventory().add(new Item(id, 1));
            W47Slayer.kitMissing.incrementAndGet(); return;
        }
        if (worn != null && !p.getBank().add(worn) && !p.getInventory().add(worn)) try { Failures.Econ.itemLost(p, worn.getId(), worn.getAmount(), W47Slayer.ONLY_KIT[i], "-"); } catch (Throwable ignored) { }
        if (s != null) s.w47Hat = worn != null ? worn.getId() : 0;
        try { p.getEquipment().refresh(); } catch (Throwable ignored) { }
        W47Slayer.kitWorn.incrementAndGet();
        System.out.println("[W47] kit " + p.getUsername() + " wears " + W47Slayer.ONLY_KIT[i] + " for the " + h.name.toLowerCase(Locale.ROOT) + "s" + (worn != null ? " (" + MarketBrain.name(worn.getId()) + " to the bank)" : ""));
    }

    /** The kit off after its trip: to the bank (else the pack; if neither takes it, it stays on), the remembered hat back on. */
    static void takeOff(Slayer.St s, Player p, int i, Item worn) {
        int id = W47Slayer.ONLY_ITEM[i];
        Item one = new Item(id, 1);
        if (!p.getBank().hasSpaceFor(one) && !p.getInventory().hasSpaceFor(one)) return;
        if (!p.getEquipment().remove(worn)) return;
        if (!p.getBank().add(worn) && !p.getInventory().add(worn)) { p.getEquipment().add(worn, -1, true, false); return; }
        int hat = W47Slayer.hatBack(s == null ? 0 : s.w47Hat, s != null && (p.getBank().getAmount(s.w47Hat) > 0 || p.getInventory().getAmount(s.w47Hat) > 0));
        boolean back = false;
        if (hat > 0) {
            boolean fromBank = p.getBank().getAmount(hat) > 0;
            if (fromBank ? p.getBank().remove(new Item(hat, 1)) : p.getInventory().remove(new Item(hat, 1))) {
                back = p.getEquipment().add(new Item(hat, 1), -1, true, false);
                if (!back && !p.getBank().add(new Item(hat, 1))) p.getInventory().add(new Item(hat, 1));
            }
        }
        if (s != null) s.w47Hat = 0;
        try { p.getEquipment().refresh(); } catch (Throwable ignored) { }
        W47Slayer.kitOff.incrementAndGet();
        System.out.println("[W47] kit " + p.getUsername() + " takes the " + W47Slayer.ONLY_KIT[i] + " off" + (back ? " (" + MarketBrain.name(hat) + " back on)" : ""));
    }

    /** The engine's equipment flag recomputed from what is worn. kit() ends with it; Brain.start calls it again after the only1 kit,
     *  which can put earmuffs on through the container after kit() ran (bought there when the pack and bank had none). */
    static void flag(Player p, boolean ensure) {
        if (!ready() || p == null) return;
        try { if (ensure) Slayer.ensure(p); if (p.getAttribute("slayer-manager", null) != null) SlayerEquipmentFlags.updateFlags(p); } // the flag lives in the Slayer manager: no manager, no flag to go stale
        catch (Throwable t) { System.out.println("[W47] kit flag " + p.getUsername() + ": " + t); }
    }

    // ---------------- the ladder ----------------

    /** A master's list for this bot before the walk: the served list plus the Slayer-only tasks whose kit it already holds. */
    static Set<Tasks> list(SmartAdventurers.Brain b, Master m) { return add(b, m, Slayer.served(m), false); }

    static String why(Set<Tasks> open, int listed, String closed) {
        return "open " + open.size() + "/" + listed + (open.size() >= W47Slayer.OPEN_MIN || closed.isEmpty() ? "" : " closed: " + Slayer.cut(closed, 200));
    }

    /** Slayer.chooseMaster's last step (its RNG draw is made; none is added here). */
    static Master choose(SmartAdventurers.Brain b, Master base, int combat, int eff, int done) {
        if (!ready() || b == null || b.bot == null) return base;
        Player bot = b.bot; Slayer.St s = b.slaySt; long now = System.currentTimeMillis();
        try {
            if (s.w47Pick != null) { // the last pick made here was not followed by a task from that master
                long until = W47Slayer.holdAfter(s.w47PickAt);
                if (s.w47Pick == Master.VANNAKA) s.w47HoldV = until; else s.w47HoldM = until;
                s.w47Pick = null; W47Slayer.fruitless.incrementAndGet();
            }
            int bi = index(base), rung = W47Slayer.rung(combat);
            long coins = Ledger.Wallet.coins(bot);
            W47Slayer.looks.incrementAndGet();
            if (bi >= W47Slayer.VANNAKA) { W47Slayer.picked(bi); return base; }
            boolean vOk = false, mOk = false; Set<Tasks> vOpen = null, mOpen = null; String vWhy = "-", mWhy = "-", vClosed = "", mClosed = "";
            boolean canPay = !Slayer.WALK_ONLY && Slayer.fareOk(bot) && Slayer.capOk(s);
            if (combat <= Slayer.VANNAKA_MAX && eff >= Slayer.VANNAKA_MIN && combat >= W47Slayer.RUNG_COMBAT[W47Slayer.VANNAKA]) {
                if (!W47Slayer.rungDue(W47Slayer.VANNAKA, combat, s.w47HoldV, now)) vWhy = "held";
                else if (!Master.VANNAKA.hasRequirements(bot)) vWhy = "core req";
                else if (!Slayer.ladderFood(b, combat)) vWhy = "food";
                else {
                    StringBuilder w = new StringBuilder();
                    boolean pays = Slayer.masterDist(bot, Master.VANNAKA) > AfkTasks.Runner.TELEPORT_MIN && canPay;
                    Set<Tasks> l = list(b, Master.VANNAKA);
                    vOpen = Slayer.minus8(Slayer.FIX8, Slayer.openSet(b, l, w, Slayer.stand(Master.VANNAKA), Slayer.afterFare(coins, pays, Preflight.fare())), s.shut, s.shutUntil, now);
                    vClosed = w.toString().trim(); vOk = W47Slayer.usable(true, vOpen.size()); vWhy = why(vOpen, l.size(), vClosed);
                }
            }
            if (!vOk && combat >= W47Slayer.RUNG_COMBAT[W47Slayer.MAZCHNA]) {
                boolean in = Preflight.morytania(bot.getLocation());
                if (!W47Slayer.rungDue(W47Slayer.MAZCHNA, combat, s.w47HoldM, now)) mWhy = "held";
                else if (!Gates.canEnter(bot, AT)) mWhy = "Priest in Peril";
                else if (!W47Slayer.mazchnaWay(true, in, canPay)) { mWhy = "fare"; W47Slayer.noFare.incrementAndGet(); }
                else if (!Master.MAZCHNA.hasRequirements(bot)) mWhy = "core req";
                else {
                    StringBuilder w = new StringBuilder();
                    boolean pays = !in || bot.getLocation().getDistance(AT) > AfkTasks.Runner.TELEPORT_MIN && canPay;
                    Set<Tasks> l = list(b, Master.MAZCHNA);
                    mOpen = Slayer.minus8(Slayer.FIX8, Slayer.openSet(b, l, w, AT, Slayer.afterFare(coins, pays, Preflight.fare())), s.shut, s.shutUntil, now);
                    mClosed = w.toString().trim(); mOk = W47Slayer.usable(true, mOpen.size()); mWhy = why(mOpen, l.size(), mClosed);
                }
            }
            boolean poor = base == Master.TURAEL && W47Slayer.poorHeld(s.w47PoorUntil, coins, now);
            int r = W47Slayer.choose(combat, bi, vOk, mOk, poor);
            Master m = master(r);
            if (r == W47Slayer.VANNAKA) { s.pre = vOpen; s.preWhy = vClosed; }
            if (r == W47Slayer.MAZCHNA) { s.pre = mOpen; s.preWhy = mClosed; }
            if (r != bi && r >= 0) { s.w47Pick = m; s.w47PickAt = now; W47Slayer.raised.incrementAndGet(); }
            if (r < 0 && poor) { s.skipUntil = Math.max(s.skipUntil, s.w47PoorUntil); W47Slayer.poorHolds.incrementAndGet(); }
            W47Slayer.picked(r);
            if (r != bi || W9Chaeldar.logDue(NEXT_LOG, bot.getUsername(), now))
                System.out.println(W47Slayer.ladderLine(bot.getUsername(), combat, eff, rung, bi, vWhy, mWhy, r, coins) + (r < 0 && poor ? " nothing was open at Turael under " + W47Slayer.POOR + " gp: waits" : ""));
            return m;
        } catch (Throwable t) { System.out.println("[W47] ladder " + bot.getUsername() + ": " + t); return base; }
    }

    /** masterDist for Mazchna: 0 from inside Morytania when near, else the plain distance (the Salve is crossed by the fare). */
    static double dist(Location here) { return here == null ? Double.MAX_VALUE : here.getDistance(AT); }

    /**
     * Slayer.tick, more than 3 tiles from Mazchna. Inside Morytania: false, Slayer.go walks (the same piece of the nav grid) or
     * pays past TELEPORT_MIN. West of the Salve there is no walk (Preflight): one paid teleport onto his tile under the errand's
     * own purse and cap rules; a bot that cannot pay gives the errand up at once (no 8-minute stand).
     */
    static boolean go(Player bot, Slayer.St s) {
        if (bot.getProperties().getTeleportLocation() != null) return true; // the crossing is paid and pending: no second fare
        Location here = bot.getLocation();
        if (here == null || Preflight.morytania(here)) return false;
        if (!Slayer.WALK_ONLY && Slayer.fareOk(bot) && Slayer.capOk(s) && Ledger.Wallet.payTeleport(bot, "Slayer.go")) {
            if (Ledger.CLERK_FIX2 && s != null) Slayer.capCount(bot, s, 1, "errand");
            try { Spectacle.teleport(Bob.tele(bot), AT); } catch (Throwable ignored) { }
            try { NavWalker.forget(bot); } catch (Throwable ignored) { }
            System.out.println("[W47] mazchna " + bot.getUsername() + " crosses the Salve to Canifis from " + here.getX() + "," + here.getY() + " (" + W47Slayer.crossings.incrementAndGet() + ")");
            return true;
        }
        W47Slayer.noFare.incrementAndGet();
        if (s != null) s.start = 1; // the next tick's walk limit ends the errand ("gave up the walk"); the rung is then held
        return true;
    }

    /** Slayer.blockedErrand, a cancel at Mazchna: from west of the Salve only a bot that can pay the crossing goes (the plan is kept). */
    static boolean cancelOff(Player bot) {
        if (!ready() || bot == null) return false;
        return W47Slayer.cancelOff(Preflight.morytania(bot.getLocation()), !Slayer.WALK_ONLY && Slayer.fareOk(bot) && Ledger.Wallet.coins(bot) >= Slayer.MIN_COINS);
    }

    /** Slayer.tick with an empty open set at the master: a poor bot at Turael is held off (W47Slayer.poorUntil). */
    static void noneOpen(SmartAdventurers.Brain b, Master to, CharSequence closed) {
        if (!ready() || b == null || b.bot == null) return;
        long now = System.currentTimeMillis();
        long until = W47Slayer.poorUntil(to == null || to == Master.TURAEL, Ledger.Wallet.coins(b.bot), closed == null ? null : closed.toString(), now);
        if (until > 0) { b.slaySt.w47PoorUntil = until; W47Slayer.poorSet.incrementAndGet(); }
    }

    /** Slayer.tick after an assignment: the pick is settled; the fire line for a master above Turael or a Slayer-only task. */
    static void assigned(SmartAdventurers.Brain b, Master from, Tasks t, int amount) {
        if (!ready() || b == null || b.bot == null || t == null) return;
        Slayer.St s = b.slaySt;
        if (s.w47Pick != null && s.w47Pick == from) s.w47Pick = null;
        int mi = index(from == null ? Master.TURAEL : from), oi = W47Slayer.onlyIndex(t.name());
        if (mi >= 0) W47Slayer.assigned[mi].incrementAndGet();
        if (oi >= 0) W47Slayer.onlyAssigned[oi].incrementAndGet();
        if (mi > W47Slayer.TURAEL || oi >= 0) {
            int combat = b.bot.getProperties().getCurrentCombatLevel();
            System.out.println(W47Slayer.assignedLine(b.bot.getUsername(), t.name(), amount, mi, combat, b.bot.getSkills().getStaticLevel(Skills.SLAYER), W47Slayer.rung(combat), oi >= 0));
        }
    }

    static String line() { return W47Slayer.line(ready(), W47Slayer.hourLeft(W47Slayer.hour(System.currentTimeMillis()))); }
}
