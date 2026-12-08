package content.custom;

import core.game.node.entity.player.Player;
import core.game.world.map.Location;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.ToIntFunction;

/**
 * w55-bot-safety (the test notes, train-87 Lane C): player-facing bot safety fixes from audit 2 (G6, G7, G9, G10,
 * G12-G14, G17), each behind its own default-off flag read once here. Every hook in another class is one whole line guarded by
 * its flag, so with all flags off nothing here runs, no RNG is drawn and no line is logged. Static init reads system properties
 * only; the hour timer starts only when a flag is on.
 *   bots.safe.blessGrave  G6   "bless my grave": idle smart adventurers only, Prayer 70, same plane, no Wilderness/boss/gated grave; a failed walk keeps a 5-min cooldown
 *   bots.safe.vanishKeep  G7a  a bot in BOTS whose isActive flipped without logOut keeps its last saved profile (coins, gear, levels) in smartbots.json
 *   bots.safe.logOutOnce  G7b  logOut on a bot already logged out (not in BOTS, its profile in OFFLINE) returns null instead of a second OFFLINE profile
 *   bots.safe.bankStall   G7c  Watchdog's 12-tile bank exemption no longer covers a bot mid-task (AfkTasks runner) that is trying to walk
 *   bots.safe.rescueTrip  G10  paid rescue-trip only once per Runner (stallTeles 0), to an enterable non-Wilderness dest; loopFound skips busy bots
 *   bots.safe.navRevert   G9   NavWalker door hops: the next-stretch skip keeps door hops; a door inside the 1.5 s cooldown is waited for, not skipped
 *   bots.safe.offGround   G17a an explorer landing in the Wilderness or a boss area is teleported back at once
 *   bots.safe.routeIdx    G17b RouteMap: a stale shortcut index past the end of a replaced route ends the plan instead of throwing
 *   bots.safe.askRate     G12a ::ask once per 5 s per player
 *   bots.safe.partner     G12b Heroes' Quest candlestick/key ring only for a player really in a gang
 *   bots.safe.questCoins  G13  QuestRunner.complete books 0 when no snapshot was taken; Hector's casket coins count to the quest coin cap and are banked
 *   bots.safe.refineEdit  G14a an edited trade after a refining accept (offered == -1) is declined like a coin trade
 *   bots.safe.traderPack  G14b a travelling trader banks its tools before packing; a stack the pack refuses leaves the haul and the price
 */
final class W55Safe {
    static final boolean BLESS = Boolean.getBoolean("bots.safe.blessGrave");
    static final boolean VANISH_KEEP = Boolean.getBoolean("bots.safe.vanishKeep");
    static final boolean LOGOUT_ONCE = Boolean.getBoolean("bots.safe.logOutOnce");
    static final boolean BANK_STALL = Boolean.getBoolean("bots.safe.bankStall");
    static final boolean RESCUE_TRIP = Boolean.getBoolean("bots.safe.rescueTrip");
    static final boolean NAV_DOOR = Boolean.getBoolean("bots.safe.navRevert");
    static final boolean OFF_GROUND = Boolean.getBoolean("bots.safe.offGround");
    static final boolean ROUTE_IDX = Boolean.getBoolean("bots.safe.routeIdx");
    static final boolean ASK_RATE = Boolean.getBoolean("bots.safe.askRate");
    static final boolean PARTNER = Boolean.getBoolean("bots.safe.partner");
    static final boolean QUEST_COINS = Boolean.getBoolean("bots.safe.questCoins");
    static final boolean REFINE_EDIT = Boolean.getBoolean("bots.safe.refineEdit");
    static final boolean TRADER_PACK = Boolean.getBoolean("bots.safe.traderPack");
    static final boolean ZERO_HP = Boolean.getBoolean("bots.safe.zeroHpDeath"); // w99 (default off): W99ZeroHp recovers a bot the engine cleared at 0 lifepoints
    static final boolean ANY = BLESS || VANISH_KEEP || LOGOUT_ONCE || BANK_STALL || RESCUE_TRIP || NAV_DOOR || OFF_GROUND || ROUTE_IDX
            || ASK_RATE || PARTNER || QUEST_COINS || REFINE_EDIT || TRADER_PACK || ZERO_HP;

    static volatile long refundGp; // G6 follow-up: gp handed back for failed paid blessing walks
    static volatile int blessRefused, blessFailed, fareRefunded, vanishKept, logOutTwice, bankStalls, tripRefused, loopSkipped, doorKept, doorWaited,
            offGroundLeft, routeIdx, askThrottled, partnerRefused, questUnsnapped, casketBooked, refineDeclined, traderTools, traderOverflow;

    static {
        if (ANY) { // the hour line only with a lane flag on (own daemon timer, as W50Look)
            long ms = Long.getLong("w55.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w55-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String hourLine() {
        return "[W55] hour: blessRefused=" + blessRefused + " blessFailed=" + blessFailed + " fareRefunded=" + fareRefunded + " refundGp=" + refundGp + " vanishKept=" + vanishKept + " logOutTwice=" + logOutTwice
                + " bankStall=" + bankStalls + " tripRefused=" + tripRefused + " loopSkipped=" + loopSkipped + " doorKept=" + doorKept + " doorWaited=" + doorWaited
                + " offGroundLeft=" + offGroundLeft + " routeIdx=" + routeIdx + " askThrottled=" + askThrottled + " partnerRefused=" + partnerRefused
                + " questUnsnapped=" + questUnsnapped + " casketBooked=" + casketBooked + " refineDeclined=" + refineDeclined + " traderTools=" + traderTools
                + " traderOverflow=" + traderOverflow + " flags=" + flags() + (ZERO_HP ? W99ZeroHp.tail() : "");
    }

    static String flags() {
        return (BLESS ? "B" : "-") + (VANISH_KEEP ? "V" : "-") + (LOGOUT_ONCE ? "L" : "-") + (BANK_STALL ? "S" : "-") + (RESCUE_TRIP ? "R" : "-")
                + (NAV_DOOR ? "N" : "-") + (OFF_GROUND ? "O" : "-") + (ROUTE_IDX ? "I" : "-") + (ASK_RATE ? "A" : "-") + (PARTNER ? "P" : "-")
                + (QUEST_COINS ? "Q" : "-") + (REFINE_EDIT ? "E" : "-") + (TRADER_PACK ? "T" : "-") + (ZERO_HP ? "Z" : "");
    }

    static String key(Player p) { return p.getUsername().toLowerCase(Locale.ROOT); }

    // ------------------------------------------------------------------ G6 bots.safe.blessGrave
    static final int BLESS_PRAYER = Integer.getInteger("bots.safe.blessPrayer", 70);
    static final long BLESS_FAIL_COOLDOWN_MS = 5 * 60_000L;

    /** Pure: why a bot must refuse to bless a grave, or null. */
    static String blessRefusal(boolean smartIdle, int prayer, boolean wild, boolean boss, boolean gated, int botZ, int graveZ) {
        if (!smartIdle) return "busy";
        if (prayer < BLESS_PRAYER) return "prayer";
        if (wild || boss) return "wild";
        if (gated) return "gated";
        if (botZ != graveZ) return "plane";
        return null;
    }

    /** The chat answer when the bot refuses (no fare paid, no cooldown set), else null. Game thread (chat). */
    static String blessRefuse(Player bot, Player speaker, Location there) {
        String why;
        try {
            SmartAdventurers.Brain br = SmartAdventurers.brainOf(bot);
            int prayer = bot.getSkills().getStaticLevel(core.game.node.entity.skill.Skills.PRAYER);
            why = blessRefusal(br != null && Companions.idle(br) && !br.busy(), prayer, OffGround.wild(there.getX(), there.getY()), OffGround.boss(there.getX(), there.getY()),
                    !Gates.canEnter(bot, there), bot.getLocation().getZ(), there.getZ());
        } catch (Throwable t) { why = "error"; }
        if (why == null) return null;
        blessRefused++;
        System.out.println("[W55] blessGrave refused " + bot.getUsername() + " for " + speaker.getUsername() + " at " + there + ": " + why);
        switch (why) {
            case "busy": return BotChat.pick("I'm in the middle of something. Ask someone at the bank.", "Not now, I'm busy.");
            case "prayer": return BotChat.pick("My Prayer's not high enough to bless a grave.", "You need 70 Prayer for that. I haven't got it.");
            case "wild": return BotChat.pick("Your grave's in the Wilderness. I'm not going there.", "Not a chance, it's too dangerous where you died.");
            case "gated": return BotChat.pick("I can't get in where your grave is.", "I haven't got access there, sorry.");
            case "plane": return BotChat.pick("Your grave's on another floor. I can't reach it from here.", "I can't get to it, it's up or down somewhere.");
            default: return "I can't do that right now.";
        }
    }

    /** A blessing walk that failed: the player keeps a 5-minute cooldown (it used to be cleared, so the next bot paid again at once). */
    static void blessFailed(Map<String, Long> blessed, String who) {
        blessFailed++;
        blessed.put(who, System.currentTimeMillis() - 30 * 60_000L + BLESS_FAIL_COOLDOWN_MS);
        System.out.println("[W55] blessGrave failed walk for " + who + ": 5-min cooldown kept");
    }

    /** G6 follow-up: pays a blessing walk's fare and returns exactly what it cost in coins (wallet before minus after); -1 if it could not pay. */
    static long payFare(java.util.function.LongSupplier coins, java.util.function.BooleanSupplier pay) {
        long c0 = coins.getAsLong();
        if (!pay.getAsBoolean()) return -1;
        return Math.max(0, c0 - coins.getAsLong());
    }

    /** G6 follow-up: a paid blessing walk failed: hand back exactly the fare paid. Returns the gp refunded (0 if nothing was paid or the give failed). */
    static long refundFare(String bot, String who, long fare, java.util.function.LongPredicate give) {
        if (fare <= 0) return 0;
        if (!give.test(fare)) { System.out.println("[W55] blessGrave refund FAILED " + bot + " " + fare + " gp for " + who); return 0; }
        fareRefunded++; refundGp += fare;
        System.out.println("[W55] blessGrave refund " + bot + " " + fare + " gp for " + who);
        return fare;
    }

    // ------------------------------------------------------------------ G7a bots.safe.vanishKeep
    static final Map<String, org.json.simple.JSONObject> LAST_SAVED = new ConcurrentHashMap<>();
    static final java.util.Set<String> VANISH_LOGGED = ConcurrentHashMap.newKeySet();

    /** The entry just written for an active bot: kept for the day it vanishes. */
    static void remember(String key, org.json.simple.JSONObject j) { LAST_SAVED.put(key, j); VANISH_LOGGED.remove(key); } // w64: active again -> a later vanish is a first sighting again

    /** w64 F2: logOut wrote an OFFLINE profile for this name, so no kept entry may outlive it (a later bot of the same name must not get the old one). */
    static void forget(String key) { LAST_SAVED.remove(key); VANISH_LOGGED.remove(key); }

    /** w64 F1, pure: the last saved entry with coins, gear, pack, bank and quiver replaced by what the vanished object holds now (items = the pack/bank/ammo keys SmartAdventurers.putItems wrote). Levels, xp and the rest stay. */
    @SuppressWarnings("unchecked")
    static org.json.simple.JSONObject liveEntry(org.json.simple.JSONObject snap, long coins, org.json.simple.JSONArray gear, org.json.simple.JSONObject items) {
        org.json.simple.JSONObject n = new org.json.simple.JSONObject(snap);
        n.remove("pack"); n.remove("bank"); n.remove("ammo"); n.putAll(items); n.put("gear", gear); n.put("coins", coins);
        return n;
    }

    /** An inactive bot still in BOTS (logOut removes it from BOTS): its last saved entry stays in the book. */
    @SuppressWarnings("unchecked")
    static void keepVanished(Player b, org.json.simple.JSONArray arr, java.util.Set<String> written) {
        if (b == null) return;
        String k;
        try { k = key(b); } catch (Throwable t) { return; }
        org.json.simple.JSONObject j = LAST_SAVED.get(k);
        if (!keepDecision(j != null, written.contains(k))) return;
        if (VANISH_LOGGED.add(k)) { // w64 F1: first sighting, the entry is refreshed once from the vanished object (clear() leaves bank, pack and worn gear alone), so nothing spent since the last save comes back
            try {
                org.json.simple.JSONArray gear = new org.json.simple.JSONArray(); core.game.node.item.Item[] eq = b.getEquipment().toArray();
                for (int s = 0; s < eq.length; s++) if (eq[s] != null && s != 13) gear.add(eq[s].getId());
                SmartAdventurers.Brain sb = SmartAdventurers.BRAINS.get(k);
                if (sb != null) { if (sb.stashHelm != 0) gear.add(sb.stashHelm); if (sb.stashShield != 0) gear.add(sb.stashShield); }
                long live = b.getBank().getAmount(995) + (long) b.getInventory().getAmount(995);
                SmartAdventurers.Profile it = new SmartAdventurers.Profile(); SmartAdventurers.captureItems(b, it);
                org.json.simple.JSONObject items = new org.json.simple.JSONObject(); SmartAdventurers.putItems(items, it);
                j = liveEntry(j, live, gear, items); LAST_SAVED.put(k, j);
            } catch (Throwable t) { j = new org.json.simple.JSONObject(j); j.put("coins", 0L); LAST_SAVED.put(k, j); System.out.println("[W55] vanishKeep " + b.getUsername() + " could not be read (" + t + "): saved entry kept with 0 coins"); } // never resurrect coins
            System.out.println("[W55] vanishKeep " + b.getUsername() + " inactive without logOut: profile kept (coins " + j.get("coins") + ")");
        }
        written.add(k); arr.add(j); vanishKept++;
    }

    /** Pure: keep the remembered entry when there is one and the name is not in the book yet. */
    static boolean keepDecision(boolean remembered, boolean written) { return remembered && !written; }

    // ------------------------------------------------------------------ G7b bots.safe.logOutOnce
    /** Every bot object logOut ran on (identity; weak, so a logged-out bot is not kept alive). */
    static final java.util.Set<Player> LOGGED_OUT = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));

    /** Pure: true when this object was offered before (it is remembered on the first call). */
    static <T> boolean secondCall(java.util.Set<T> seen, T o) { return !seen.add(o); }

    /** True when this bot was logged out already: not in BOTS and its profile is in OFFLINE. */
    static boolean loggedOutAlready(Player bot) {
        try {
            if (secondCall(LOGGED_OUT, bot)) { logOutTwice++; System.out.println("[W55] logOutOnce " + bot.getUsername() + " logged out once already (this object): second logOut skipped"); return true; } // review: nameClash renames the OFFLINE profile, so the name check below missed the Pulse(3) race
            if (SmartAdventurers.BOTS.contains(bot)) return false;
            String k = key(bot);
            boolean off = false;
            for (SmartAdventurers.Profile p : SmartAdventurers.OFFLINE) if (p != null && p.name != null && p.name.equalsIgnoreCase(k)) { off = true; break; }
            if (!off) return false;
            logOutTwice++;
            System.out.println("[W55] logOutOnce " + bot.getUsername() + " already logged out: second logOut skipped");
            return true;
        } catch (Throwable t) { return false; }
    }

    // ------------------------------------------------------------------ G7c bots.safe.bankStall
    /** Pure: Watchdog's normal-place exemption; the bank part no longer covers a bot mid-task that is trying to walk. */
    static boolean exempt(boolean nearGE, boolean nearBank, boolean nearHangout, boolean midTask, boolean trying) {
        return nearGE || nearHangout || (nearBank && !(midTask && trying));
    }

    static boolean normalPlace(Player p, Location at) {
        boolean ge = at.getZ() == 0 && at.getDistance(SmartAdventurers.GRAND_EXCHANGE) <= 25, bank = false, hang = false;
        for (Location b : AfkTasks.BANKS) if (b.getDistance(at) <= 12) { bank = true; break; }
        for (Object[] h : SmartAdventurers.Brain.HANGOUTS) if (Location.create((Integer) h[1], (Integer) h[2], 0).getDistance(at) <= 12) { hang = true; break; }
        if (!bank || ge || hang) return ge || bank || hang; // same answer as Watchdog.normalPlace
        boolean mid = AfkTasks.RUNNING.containsKey(key(p)), trying = Watchdog.trying(p);
        if (exempt(false, true, false, mid, trying)) return true;
        bankStalls++;
        System.out.println("[W55] bankStall " + p.getUsername() + " stalled mid-task near a bank at " + at + ": not exempt");
        return false;
    }

    // ------------------------------------------------------------------ G10 bots.safe.rescueTrip
    /** Pure: a paid rescue-trip only on a Runner's first stall teleport, to an enterable dest outside the Wilderness/boss areas. */
    static boolean tripAllowed(int stallTeles, boolean canEnter, boolean wild, boolean boss) { return stallTeles == 0 && canEnter && !wild && !boss; }

    static boolean tripOk(Player p, AfkTasks.Runner tr) {
        boolean ok;
        try { ok = tripAllowed(tr.stallTeles, Gates.canEnter(p, tr.dest), OffGround.wild(tr.dest.getX(), tr.dest.getY()), OffGround.boss(tr.dest.getX(), tr.dest.getY())); }
        catch (Throwable t) { ok = false; }
        if (!ok) { tripRefused++; System.out.println("[W55] rescueTrip refused " + p.getUsername() + " -> " + tr.dest + " (stallTeles " + tr.stallTeles + "): free bank rescue"); }
        return ok;
    }

    /** loopFound: the same busy exclusions as Watchdog.tick (pitching trader, trade/deal, crew, Agility, star, cutscene). */
    static boolean loopBusy(Player p) {
        boolean busy = false;
        try {
            for (TravellingTraders.Trader t : TravellingTraders.ALL) if (t.bot == p && (t.phase == TravellingTraders.Phase.PITCH || t.phase == TravellingTraders.Phase.TRADING)) busy = true;
            for (PlayerTrades.Session s : PlayerTrades.SESSIONS.values()) if (s.bot == p) busy = true;
            for (Deals.Offer o : Deals.OFFERS) if (o.seller == p) busy = true;
            SmartAdventurers.Brain cb = SmartAdventurers.BRAINS.get(key(p));
            if (cb != null && (cb.companion != null || cb.agiStep >= 0 || cb.starUntil > System.currentTimeMillis())) busy = true;
            if (QuestRunner.inCutscene(p)) busy = true;
        } catch (Throwable t) { busy = false; }
        if (busy) { loopSkipped++; System.out.println("[W55] rescueTrip loop skipped " + p.getUsername() + ": busy (trade, crew, star, Agility or cutscene)"); }
        return busy;
    }

    // ------------------------------------------------------------------ G9 bots.safe.navRevert (door hops)
    /** Pure: the next-stretch skip may pass a hop within 2 tiles only when it is not a door hop. */
    static boolean skipHop(double dist, boolean door) { return dist <= 2 && !door; }

    static boolean doorKept(Player bot) { doorKept++; return false; }

    /** A door hop inside the 1.5 s cooldown: wait at it (it used to be stepped past unopened). */
    static Location doorWait(Player bot, Location next) {
        doorWaited++;
        if (Boolean.getBoolean("afk.debug")) System.out.println("[W55] navDoor " + bot.getUsername() + " waits for door cooldown at " + next);
        return next;
    }

    // ------------------------------------------------------------------ G17 bots.safe.offGround / bots.safe.routeIdx
    static void offGroundLeft(Player bot, Location before, Location here) {
        offGroundLeft++;
        try { Spectacle.teleport(bot, before); } catch (Throwable ignored) { }
        System.out.println("[W55] offGround " + bot.getUsername() + " landed in Wilderness/boss area at " + here + ": teleported back to " + before);
    }

    /** Pure: a shortcut's far-side index outside the (replaced) route. */
    static boolean staleIdx(int i, int size) { return i < 0 || i >= size; }

    static void routeIdx(Player p, int i, int size) {
        routeIdx++;
        System.out.println("[W55] routeIdx " + p.getUsername() + " stale shortcut index " + i + " on a " + size + "-hop route: plan dropped");
    }

    // ------------------------------------------------------------------ G12 bots.safe.askRate / bots.safe.partner
    static final long ASK_GAP_MS = 5_000L;
    static final Map<String, Long> ASKED = new ConcurrentHashMap<>();

    /** True (and counted) when this player asked less than 5 s ago. */
    static boolean askThrottled(String who, long now) {
        String k = who.toLowerCase(Locale.ROOT);
        Long last = ASKED.get(k);
        if (last != null && now - last < ASK_GAP_MS) { askThrottled++; if (askThrottled % 50 == 1) System.out.println("[W55] askRate " + who + " throttled (" + askThrottled + " so far)"); return true; }
        if (ASKED.size() > 5_000) ASKED.clear();
        ASKED.put(k, now);
        return false;
    }

    static String partnerRefused(Player bot, Player human) {
        partnerRefused++;
        System.out.println("[W55] partner refused " + bot.getUsername() + " for " + human.getUsername() + ": not in a gang");
        return BotChat.pick("You're not in a gang. Sort the Shield of Arrav out first.", "Join a gang first, then we'll talk about heroes.");
    }

    // ------------------------------------------------------------------ G13 bots.safe.questCoins
    static void questUnsnapped(Player bot, long coins, long itemValue) {
        questUnsnapped++;
        System.out.println("[W55] questCoins " + bot.getUsername() + " complete without a snapshot: booked 0 (was " + coins + " gp, items " + itemValue + " gp)");
    }

    /** Hector's casket: its coins count toward today's quest coin cap and go to the bank like complete()'s. */
    static void casketBooked(Player p, long gained) {
        casketBooked++;
        synchronized (QuestBook.class) { QuestBook.coinCapHit(); QuestBook.coinsToday += gained; QuestBook.hCoins += gained; }
        QuestRunner.bankCoins(p);
        System.out.println("[W55] questCoins " + p.getUsername() + " casket " + gained + " gp booked to the quest coin cap");
    }

    // ------------------------------------------------------------------ G14 bots.safe.refineEdit / bots.safe.traderPack
    /** Pure: decline an edited trade once the bot has committed (coins up, or a refining accept: -1). */
    static boolean declineEdit(long offered) { return offered != 0; }

    static boolean refineDeclined(Player bot, long offered) {
        if (offered < 0) { refineDeclined++; System.out.println("[W55] refineEdit " + bot.getUsername() + " declined an edited refining trade"); }
        return true;
    }

    /**
     * Pure: packs the haul into the inventory; a stack the pack refuses goes back to the bank and leaves the haul (it used to stay
     * in the haul: priced, offered and supplied to the Exchange while still in the bank). Returns the price of what was packed.
     */
    static int packHaul(Map<Integer, Integer> haul, BiPredicate<Integer, Integer> toPack, BiConsumer<Integer, Integer> toBank, ToIntFunction<Integer> sellPrice) {
        java.util.Iterator<Map.Entry<Integer, Integer>> it = haul.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Integer> h = it.next();
            if (!toPack.test(h.getKey(), h.getValue())) { toBank.accept(h.getKey(), h.getValue()); it.remove(); traderOverflow++; }
        }
        int price = 0;
        for (Map.Entry<Integer, Integer> h : haul.entrySet()) price += sellPrice.applyAsInt(h.getKey()) * h.getValue();
        return price;
    }

    static void traderTools(Player bot) { traderTools++; }
}
