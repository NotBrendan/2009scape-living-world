package content.custom;

import core.api.StartupListener;
import core.game.node.entity.player.Player;
import core.game.node.item.GroundItemManager;
import core.game.node.item.Item;
import core.game.system.communication.Contact;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.map.RegionManager;
import core.game.world.repository.Repository;
import core.net.packet.OutgoingPacket;
import core.net.packet.PacketRepository;
import core.net.packet.context.ContactContext;
import core.net.packet.context.MessageContext;
import core.net.packet.out.CommunicationMessage;
import core.net.packet.out.ContactPackets;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * w59-moments-b (the test notes): two "memorable player-bot moments", each behind its own default-off flag read
 * once here. With both off this class does nothing: startup returns before any line, pulse, timer or packet tap, and no
 * other class has a hook line (the class is a StartupListener like W49Chat; no edit to SmartAdventurers, BotChat or the engine).
 *   -Dbots.friendsPm    R-02a: a real player's Friends list shows bots online/offline (follows login/logOut) and a PM to an
 *                       online bot is answered by BotChat.Brain.answer as a PM after 2-8 s. Addon side only: the engine's own
 *                       PM path already echoes the sent line to the sender (ManagementEvents PrivateMessage, opcode 71) even
 *                       when the receiver is not in the engine name index; the CommunicationMessage packet is wrapped (as
 *                       W49Chat.tapClan) to hear that echo. Bots stay out of that index (NameGuard and news unchanged).
 *   -Dbots.party.drop   once per UTC day, with 2+ real players in the Falador party room, an idle bot with 50k+ gp walks
 *                       there (Spectacle's party walk), buys cheap stock off the Exchange through Ledger.consume (its own
 *                       coins, paid to the suppliers; nothing minted) and drops it over 10-20 s for anyone to take.
 *                       Budget -Dbots.party.drop.budget (default 20,000 gp a day; more only on a farm, Seed.ALLOWED), at
 *                       most 10% of the bot's purse.
 * Lines: "[W59] pm <player> -> <bot>", "[W59] pm reply <bot>", "[W59] dropParty <bot> N items worth G gp at <loc> humans=H",
 * and "[W59] hour: ..." (own daemon timer, only with a flag on).
 */
public final class W59Moments implements StartupListener {
    static final boolean FRIENDS_PM = Boolean.getBoolean("bots.friendsPm");
    static final boolean PARTY = Boolean.getBoolean("bots.party.drop");
    static final boolean ANY = FRIENDS_PM || PARTY;
    static final Random RNG = new Random(); // the lane's own draws: never BotChat's, Spectacle's or the bots' RNG

    static volatile int pmIn, pmOut, pmReply, pmDropped, pmTopicDropped, statusOn, statusOff, parties, partyCancelled, partyItems;
    /** Gp of Exchange stock (at the guide price paid) dropped on the floor for players: it leaves the bot economy. */
    static volatile long partyGp;

    static {
        if (ANY) { // the hour line only with a lane flag on
            long ms = Long.getLong("w59.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w59-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String hourLine() {
        return "[W59] hour: pmIn=" + pmIn + " pmOut=" + pmOut + " pmReply=" + pmReply + " pmDropped=" + pmDropped + " pmTopicDropped=" + pmTopicDropped + " statusOn=" + statusOn + " statusOff=" + statusOff
                + " parties=" + parties + " partyCancelled=" + partyCancelled + " partyItems=" + partyItems + " partyGp=" + partyGp
                + " flags=" + (FRIENDS_PM ? "P" : "-") + (PARTY ? "D" : "-");
    }

    // ------------------------------------------------------------------ 1. bots.friendsPm (R-02a)

    /** {human name, bot name as the human typed it, message}: heard on the packet thread, handled on the game thread. */
    static final ConcurrentLinkedQueue<String[]> PM_IN = new ConcurrentLinkedQueue<>();
    static volatile boolean pmTapped;
    /** Per human (this login's Player object): contact key -> the state last sent (true online). Game thread only. */
    static final Map<Player, Map<String, Boolean>> SENT = new WeakHashMap<>();
    static final Map<String, Long> BOT_BUSY = new HashMap<>(); // bot -> no new PM reply before this time (one in flight)

    /** Follow-up (review 3 OPEN, privacy): runs a PM answer with BotChat.Memory.noTopic set, so nothing from the PM text is
     *  saved into bot memory (the reply itself may still use the text). Logs when a topic was dropped. */
    static <T> T pmAnswer(String human, String bot, java.util.function.Supplier<T> answer) {
        int d0 = BotChat.Memory.noTopicDropped;
        BotChat.Memory.noTopic = true;
        try { return answer.get(); }
        finally {
            BotChat.Memory.noTopic = false;
            int d = BotChat.Memory.noTopicDropped - d0;
            if (d > 0) { pmTopicDropped += d; System.out.println("[W59] pm " + human + " -> " + bot + ": topic not kept"); }
        }
    }

    /** Pure: a name as the Friends list or a PM carries it, made comparable with a username. */
    static String norm(String n) { return n == null ? "" : n.trim().toLowerCase(Locale.ROOT).replace('_', ' ').replaceAll("\\s+", " "); }
    /** Pure: ticks before a PM reply goes out: 2-8 s, at least 4 ticks. */
    static int replyTicks(Random r) { int ms = 2000 + r.nextInt(6001); return Math.max(4, (ms + 599) / 600); }
    /** Pure: the status a Friends-list row should get: null = no packet (unchanged), else the new state. */
    static Boolean statusChange(Boolean sent, boolean online) {
        if (sent == null) return online ? Boolean.TRUE : null; // first sight: the engine sent it offline already; only an online bot needs a packet
        return sent == online ? null : online;
    }
    static final String[] SHORT = {"busy atm sorry", "hey", "?", "sorry was afk", "hi, whats up"};
    /** Pure: the reply lines kept from an answer (two at most); a null/empty answer gets a short line half the time. */
    static List<String> replyLines(List<String> answer, Random r) {
        if (answer != null && !answer.isEmpty()) return new ArrayList<>(answer.subList(0, Math.min(2, answer.size())));
        if (r.nextInt(2) == 0) return Collections.emptyList();
        return Collections.singletonList(SHORT[r.nextInt(SHORT.length)]);
    }

    /** Wraps the CommunicationMessage packet: the engine echoes a sent PM to its sender (opcode 71) even for a bot receiver. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void tapPm() {
        final OutgoingPacket inner = PacketRepository.OUTGOING_PACKETS.get(CommunicationMessage.class);
        if (inner == null) { System.out.println("[W59] pm tap: no CommunicationMessage packet"); return; }
        PacketRepository.OUTGOING_PACKETS.put(CommunicationMessage.class, new OutgoingPacket<MessageContext>() {
            @Override public void send(MessageContext ctx) {
                try { heard(ctx); } catch (Throwable ignored) { }
                inner.send(ctx);
            }
        });
        pmTapped = true;
        System.out.println("[W59] pm tap on");
    }
    static void heard(MessageContext ctx) {
        if (ctx == null || ctx.getOpcode() != MessageContext.SEND_MESSAGE || ctx.getPlayer() == null || ctx.getOther() == null || ctx.getMessage() == null) return;
        if (ctx.getPlayer().isArtificial()) return;
        if (Repository.getPlayerByName(ctx.getOther()) != null) return; // review: a PM to a real player (in the engine name index, which bots are not) never enters this queue
        if (PM_IN.size() < 20) PM_IN.add(new String[]{ctx.getPlayer().getUsername(), ctx.getOther(), ctx.getMessage()}); else pmDropped++;
    }

    static Map<String, Player> onlineBots() {
        Map<String, Player> m = new HashMap<>();
        for (Player p : Repository.getPlayers()) if (p != null && p.isActive() && p.isArtificial()) m.put(norm(p.getUsername()), p);
        return m;
    }

    /** Game thread, every 5 ticks: Friends-list rows naming bots follow the bot's login state; queued PMs get a reply. */
    static void pmTick(long now) {
        Map<String, Player> bots = onlineBots();
        int world = GameWorld.getSettings().getWorldId();
        Set<String> botNames = SmartAdventurers.BRAINS.keySet(); // every saved adventurer, online or not
        for (Player h : Repository.getPlayers()) {
            if (h == null || !h.isActive() || h.isArtificial()) continue;
            Map<String, Contact> contacts; try { contacts = h.getCommunication().getContacts(); } catch (Throwable t) { continue; }
            if (contacts == null || contacts.isEmpty()) continue;
            Map<String, Boolean> sent = SENT.computeIfAbsent(h, k -> new HashMap<>());
            for (String key : new ArrayList<>(contacts.keySet())) {
                String n = norm(key);
                Player b = bots.get(n);
                if (b == null && !sent.containsKey(key) && !botNames.contains(n)) continue; // a human friend: the engine's business
                Boolean ch = statusChange(sent.get(key), b != null);
                if (ch == null) continue;
                sent.put(key, ch);
                try { PacketRepository.send(ContactPackets.class, new ContactContext(h, key, ch ? world : 0)); } catch (Throwable t) { System.out.println("[W59] status: " + t); continue; }
                if (ch) statusOn++; else statusOff++;
            }
            sent.keySet().retainAll(contacts.keySet());
        }
        for (String[] m; (m = PM_IN.poll()) != null; ) {
            Player b = bots.get(norm(m[1]));
            if (b == null) continue; // a human receiver: the engine delivered it
            Player human = Ledger.Wallet.findOnline(m[0]);
            if (human == null || human.isArtificial()) continue;
            pmIn++;
            System.out.println("[W59] pm " + human.getUsername() + " -> " + b.getUsername());
            Long busy = BOT_BUSY.get(b.getUsername());
            if (busy != null && now < busy) continue; // one reply in flight per bot, like a player typing
            List<String> ans = null;
            Companions.asking = true; // answers only: no crew, errand or partner from a PM (as ::ask)
            final Player fb = b, fh = human; final String txt = m[2]; // effectively final for the lambda
            try { ans = pmAnswer(fh.getUsername(), fb.getUsername(), () -> BotChat.Brain.answer(fb, BotChat.Persona.of(fb), fh, txt, true)); } catch (Throwable t) { System.out.println("[W59] pm answer: " + t); } finally { Companions.asking = false; }
            final List<String> out = replyLines(ans, RNG);
            if (out.isEmpty()) continue;
            if (BotChat.CASUAL) try { out.set(0, BotChat.casual(out.get(0), BotChat.Persona.of(b).style, true, RNG)); } catch (Throwable ignored) { }
            final int t = replyTicks(RNG);
            BOT_BUSY.put(b.getUsername(), now + t * 600L + out.size() * 1800L);
            pmReply++;
            final Player bot = b, to = human; final String asTyped = m[1];
            GameWorld.getPulser().submit(new Pulse(t) {
                int i;
                @Override public boolean pulse() {
                    if (!bot.isActive() || !to.isActive() || i >= out.size()) return true;
                    String line = out.get(i++);
                    try { PacketRepository.send(CommunicationMessage.class, new MessageContext(to, asTyped, 0, MessageContext.RECIEVE_MESSAGE, line)); pmOut++; } catch (Throwable e) { System.out.println("[W59] pm send: " + e); return true; }
                    if (i == 1) System.out.println("[W59] pm reply " + bot.getUsername() + " -> " + to.getUsername() + " delayMs=" + t * 600);
                    setDelay(3);
                    return i >= out.size();
                }
            });
        }
    }

    // ------------------------------------------------------------------ 2. bots.party.drop

    /** The party room floor (Falador), plane 0; the engine's BalloonManager drops at 3045+-8, 3378+-6 inside it. */
    static final int ROOM_X0 = 3036, ROOM_X1 = 3055, ROOM_Y0 = 3370, ROOM_Y1 = 3386;
    static final int DROP_CX = 3045, DROP_CY = 3378, DROP_RX = 8, DROP_RY = 6;
    static final long DEFAULT_BUDGET = 20_000L, MIN_PURSE = 50_000L;
    static final int MAX_UNIT = 400, MAX_KINDS = 3, RANGE = 150;
    /** Cheap Exchange goods a player might throw: food, drink, runes, bars. */
    static final int[] GOODS = {2309, 1965, 315, 333, 329, 379, 1917, 1971, 2142, 556, 555, 557, 554, 558, 559, 562, 2349, 2351};
    static long budget = DEFAULT_BUDGET; // set at startup (flag on only; Seed is not class-initialised with the flag off)
    static String doneDay = "", spentDay = ""; static long spentToday, nextCheck, nextTry;
    static SmartAdventurers.Brain host; static long hostSince;

    /** Pure: the daily budget asked for; more than the default only on a farm (Seed.ALLOWED). */
    static long budget(String raw, boolean allowed) {
        long v;
        try { v = raw == null || raw.trim().isEmpty() ? DEFAULT_BUDGET : Long.parseLong(raw.trim().replace("_", "")); } catch (NumberFormatException e) { return DEFAULT_BUDGET; }
        if (v < 0) return DEFAULT_BUDGET;
        return v > DEFAULT_BUDGET && !allowed ? DEFAULT_BUDGET : v;
    }
    /** Pure: inside the party room floor. */
    static boolean inRoom(int x, int y, int z) { return z == 0 && x >= ROOM_X0 && x <= ROOM_X1 && y >= ROOM_Y0 && y <= ROOM_Y1; }
    /** Pure: the gp a bot may spend now: 10% of its purse, within what is left of the day's budget; 0 under 50k. */
    static long cap(long purse, long budgetLeft) { return purse < MIN_PURSE ? 0 : Math.max(0, Math.min(budgetLeft, purse / 10)); }

    /**
     * Pure planner: rows {id, n, unit} of at most 3 kinds, 10-40 units each (15 at most of a non-stackable), each kind
     * in stock, at most MAX_UNIT gp a unit, the whole costing no more than cap(purse, budgetLeft). Empty when nothing fits.
     */
    static List<int[]> plan(long purse, long budgetLeft, int[] ids, int[] units, int[] stocks, boolean[] stackable, Random r) {
        List<int[]> out = new ArrayList<>();
        long room = cap(purse, budgetLeft);
        if (room <= 0) return out;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) if (units[i] > 0 && units[i] <= MAX_UNIT && stocks[i] >= 10) order.add(i);
        Collections.shuffle(order, r);
        for (int i : order) {
            if (out.size() >= MAX_KINDS) break;
            int n = 10 + r.nextInt(31);
            if (!stackable[i]) n = Math.min(n, 15);
            n = (int) Math.min(n, Math.min(stocks[i], room / units[i]));
            if (n < 5) continue;
            out.add(new int[]{ids[i], n, units[i]});
            room -= (long) n * units[i];
        }
        return out;
    }
    static long cost(List<int[]> rows) { long c = 0; for (int[] row : rows) c += (long) row[1] * row[2]; return c; }

    /** Pure: what lands on the floor, {id, amount} each: stackables in piles of up to 5, others one at a time. */
    static List<int[]> drops(int[][] bought, boolean[] stackable) {
        List<int[]> out = new ArrayList<>();
        for (int k = 0; k < bought.length; k++) {
            int left = bought[k][1];
            while (left > 0) { int a = stackable[k] ? Math.min(5, left) : 1; out.add(new int[]{bought[k][0], a}); left -= a; }
        }
        return out;
    }
    /** Pure: drops per tick over d ticks (sum = total, as even as it goes). */
    static int[] spread(int total, int d) {
        int[] per = new int[Math.max(1, d)];
        for (int i = 0; i < total; i++) per[i % per.length]++;
        return per;
    }

    /**
     * Pure model of the money path (Ledger.consume as the bot uses it): the buyer pays unit x taken from its own coins,
     * the suppliers of the lots are credited the same, the stock loses taken units. Returns {buyer, suppliers, stockValue}
     * after; the test checks buyer + suppliers + stockValue before == after + the value dropped.
     */
    static long[] settle(long buyer, long suppliers, long stockValue, List<int[]> rows, int[] stocks) {
        for (int k = 0; k < rows.size(); k++) {
            int[] row = rows.get(k);
            int taken = Math.min(row[1], stocks[k]);
            long c = (long) taken * row[2];
            if (buyer < c) { taken = (int) (buyer / row[2]); c = (long) taken * row[2]; }
            buyer -= c; suppliers += c; stockValue -= c;
        }
        return new long[]{buyer, suppliers, stockValue};
    }

    static String day(long now) { return java.time.LocalDate.ofEpochDay(Math.floorDiv(now, 86_400_000L)).toString(); }

    /** Game thread, every 5 ticks while bots.party.drop is on. */
    static void partyTick(long now) {
        String today = day(now);
        if (!today.equals(spentDay)) { spentDay = today; spentToday = 0; }
        if (host != null) { hostTick(now); return; }
        if (today.equals(doneDay) || now < nextCheck || now < nextTry) return;
        nextCheck = now + 30_000;
        if (now < Spectacle.partyEnd) return; // a Spectacle party is on: not two at once
        int humans = humansInRoom();
        if (humans < 2) return;
        if (RNG.nextInt(4) != 0) return; // not on the dot
        long left = budget - spentToday;
        Location room = Location.create(DROP_CX, DROP_CY, 0);
        SmartAdventurers.Brain best = null; double bd = RANGE + 1;
        for (SmartAdventurers.Brain b : SmartAdventurers.BRAINS.values()) {
            if (!Spectacle.idle(b) || now >= b.idleUntil || b.extraKind != 0 || b.companion != null || b.errandFor != null || Deals.involved(b.bot) || QuestRunner.active(b.bot)) continue;
            if (cap(Ledger.Wallet.coins(b.bot), left) < 500) continue;
            Location at = b.bot.getLocation();
            if (at.getZ() != 0) continue;
            double d = at.getDistance(room);
            if (d >= bd || !NavPlanner.reachable(at, room)) continue;
            best = b; bd = d;
        }
        if (best == null) { nextTry = now + 10 * 60_000L; return; }
        host = best; hostSince = now;
        long walk = Math.min(100_000L, Math.max(30_000L, (long) (bd * 700) + 15_000L));
        Spectacle.partyStart = now + walk; Spectacle.partyEnd = Spectacle.partyStart + 40_000 + RNG.nextInt(20_000); // the walk and the dance are Spectacle's party (its 45 s grace)
        best.partyUntil = Spectacle.partyEnd; best.partyArrived = false; best.partyAt = room.transform(RNG.nextInt(9) - 4, RNG.nextInt(7) - 3, 0);
        long was = best.idleUntil; best.idleUntil = Math.max(best.idleUntil, Spectacle.partyEnd + 5_000);
        if (best.extraBreak == was) best.extraBreak = best.idleUntil; if (best.extraRollBreak == was) best.extraRollBreak = best.idleUntil;
        best.nextSpectacle = Math.max(best.nextSpectacle, Spectacle.partyEnd + 60_000); best.nextExtra = Math.max(best.nextExtra, Spectacle.partyEnd + 60_000);
        System.out.println("[W59] dropParty host " + best.bot.getUsername() + " walks " + (int) bd + " tiles, humans=" + humans);
    }

    static int humansInRoom() {
        int n = 0;
        for (Player h : Repository.getPlayers()) if (h != null && h.isActive() && !h.isArtificial()) { Location l = h.getLocation(); if (inRoom(l.getX(), l.getY(), l.getZ())) n++; }
        return n;
    }

    static void hostTick(long now) {
        SmartAdventurers.Brain b = host;
        if (b.bot == null || !b.bot.isActive() || b.partyUntil <= now) { cancel(b, "did not arrive"); return; }
        if (!b.partyArrived) return;
        host = null;
        int humans = humansInRoom();
        if (humans < 2) { cancel(b, "fewer than 2 players left in the room"); return; } // review: the start gate (2+ humans) holds at the drop too
        Player bot = b.bot;
        int[] ids = GOODS.clone(), units = new int[ids.length], stocks = new int[ids.length]; boolean[] stack = new boolean[ids.length];
        for (int i = 0; i < ids.length; i++) {
            try { units[i] = Ledger.price(ids[i]); stocks[i] = MarketBrain.stockOf(ids[i]); stack[i] = new Item(ids[i]).getDefinition().isStackable(); } catch (Throwable t) { units[i] = 0; }
        }
        List<int[]> rows = plan(Ledger.Wallet.coins(bot), budget - spentToday, ids, units, stocks, stack, RNG);
        List<int[]> got = new ArrayList<>(); List<Boolean> gotStack = new ArrayList<>(); long gp = 0;
        for (int[] row : rows) {
            int taken = Ledger.consume(bot, row[0], row[1], "dropParty"); // the bot's own coins to the lots' suppliers (nothing minted)
            if (taken <= 0) continue;
            got.add(new int[]{row[0], taken}); gotStack.add(new Item(row[0]).getDefinition().isStackable());
            gp += (long) taken * row[2];
        }
        if (got.isEmpty()) { cancel(b, "nothing bought (stock or purse)"); return; }
        boolean[] gs = new boolean[gotStack.size()]; for (int i = 0; i < gs.length; i++) gs[i] = gotStack.get(i);
        final List<int[]> floor = drops(got.toArray(new int[0][]), gs);
        int n = 0; for (int[] g : got) n += g[1];
        spentToday += gp; doneDay = day(now); parties++; partyItems += n; partyGp += gp;
        saveDay(); // review: the day's spend survives the daily restarts (else each restart allowed another party)
        Location at = bot.getLocation();
        System.out.println("[W59] dropParty " + bot.getUsername() + " " + n + " items worth " + gp + " gp at [" + at.getX() + "," + at.getY() + "," + at.getZ() + "] humans=" + humans);
        BotChat.say(bot, BotChat.pick("Drop party! Grab what you can!", "Party drop, help yourselves!", "Free stuff, come and get it!"));
        Player cb = Companions.clanBot();
        if (cb != null) Companions.clanSay(cb, BotChat.pick("Drop party at the Falador party room right now!", "Someone's throwing a drop party in Falador, go go go"));
        final int[] per = spread(floor.size(), 17 + RNG.nextInt(17)); // 10-20 s
        GameWorld.getPulser().submit(new Pulse(1) {
            int tick, next;
            @Override public boolean pulse() {
                int k = bot.isActive() && tick < per.length ? per[tick++] : floor.size() - next; // a host gone offline drops the rest at once
                for (int i = 0; i < k && next < floor.size(); i++) drop(floor.get(next++));
                if (bot.isActive() && RNG.nextInt(6) == 0) Spectacle.anim(bot, 866);
                return next >= floor.size();
            }
        });
    }

    static void drop(int[] g) {
        Location l = null;
        for (int t = 0; t < 6 && l == null; t++) {
            Location c = Location.create(DROP_CX + RNG.nextInt(2 * DROP_RX + 1) - DROP_RX, DROP_CY + RNG.nextInt(2 * DROP_RY + 1) - DROP_RY, 0);
            try { if (RegionManager.isTeleportPermitted(c) && RegionManager.getObject(c) == null) l = c; } catch (Throwable ignored) { }
        }
        if (l == null) l = Location.create(DROP_CX, DROP_CY, 0);
        try { GroundItemManager.create(new Item(g[0], g[1]), l); } catch (Throwable t) { System.out.println("[W59] drop: " + t); } // no owner: every player sees it at once
    }

    /** review: "day spent [done]" in DATA_PATH, so the daily budget and one-party-a-day hold across restarts. */
    static java.io.File dayFile() { return new java.io.File(core.ServerConstants.DATA_PATH, "w59-party-day.txt"); }
    /** Pure: the saved line read back as {day, spent, done?}; null when unreadable. */
    static String[] parseDay(String line) {
        if (line == null) return null;
        String[] a = line.trim().split("\\s+");
        if (a.length < 2 || a[0].length() != 10) return null;
        try { if (Long.parseLong(a[1]) < 0) return null; } catch (NumberFormatException e) { return null; }
        return new String[]{a[0], a[1], a.length >= 3 && "done".equals(a[2]) ? "done" : ""};
    }
    static void loadDay() {
        try {
            java.io.File f = dayFile(); if (!f.exists()) return;
            String[] a = parseDay(new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.US_ASCII));
            if (a == null) return;
            spentDay = a[0]; spentToday = Long.parseLong(a[1]); if (!a[2].isEmpty()) doneDay = a[0];
        } catch (Throwable t) { System.out.println("[W59] party day load: " + t); }
    }
    static void saveDay() {
        try { java.nio.file.Files.write(dayFile().toPath(), (spentDay + " " + spentToday + (spentDay.equals(doneDay) ? " done" : "")).getBytes(java.nio.charset.StandardCharsets.US_ASCII)); }
        catch (Throwable t) { System.out.println("[W59] party day save: " + t); }
    }

    static void cancel(SmartAdventurers.Brain b, String why) {
        host = null; partyCancelled++; nextTry = System.currentTimeMillis() + 20 * 60_000L;
        System.out.println("[W59] dropParty cancelled " + (b.bot != null ? b.bot.getUsername() : "?") + ": " + why + " (no coins moved)");
    }

    // ------------------------------------------------------------------ startup

    @Override public void startup() {
        if (!ANY) return; // all off: no line, no pulse, no tap
        if (PARTY) budget = budget(System.getProperty("bots.party.drop.budget"), Seed.ALLOWED);
        if (PARTY) loadDay();
        System.out.println("[W59] on: friendsPm=" + FRIENDS_PM + " party.drop=" + PARTY + (PARTY ? " budget=" + budget : ""));
        if (FRIENDS_PM) try { tapPm(); } catch (Throwable t) { System.out.println("[W59] pm tap failed: " + t); }
        GameWorld.getPulser().submit(new Pulse(5) {
            @Override public boolean pulse() {
                long now = System.currentTimeMillis();
                if (FRIENDS_PM && pmTapped) try { pmTick(now); } catch (Throwable t) { System.out.println("[W59] pm: " + t); }
                if (PARTY) try { partyTick(now); } catch (Throwable t) { System.out.println("[W59] party: " + t); }
                return false;
            }
        });
    }
}
