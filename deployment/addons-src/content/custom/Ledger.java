package content.custom;

import core.ServerConstants;
import core.game.ge.GrandExchange;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.world.repository.Repository;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Who supplied what, and who gets paid when it sells (plan A5: "bots pay bots", FIFO).
 *
 * Every unit a bot puts into bot stock is a queue entry (supplier, quantity). When a buyer takes units out
 * (another bot's purchase, a player's GE purchase, the flood guard, the clerk fund) the oldest entries go
 * first and their suppliers are paid the guide price in coins, into their wallet. Coins are real items in the
 * bot's bank (see {@link Wallet}); nothing is created except where a player's coins, an NPC shop or the
 * capped clerk fund pays. Units that were in stock before the ledger existed belong to "world" and pay nobody.
 *
 * Persisted to data/eco/ledger.json every 10 minutes and on the hourly tick.
 */
public final class Ledger {
    static final class Entry { String supplier; int qty; long time; Entry(String s, int q, long t) { supplier = s; qty = q; time = t; } }

    static final Map<Integer, Deque<Entry>> QUEUES = new HashMap<>();
    static final Map<String, Long> EARNED = new HashMap<>();   // lifetime coins earned per supplier (for the ledger line)
    static final Map<String, Long> SPENT = new HashMap<>();
    static long clerkPaidToday;
    /** Lifetime totals for the economy page: coins bots paid out, coins handed to bots (endowments, clerk fund), coins credited to suppliers. */
    static volatile long PAID, GIVEN, CREDITED;
    /** Audit E-12: the part of GIVEN that was sale credits and owed coins handed over (not new money). GIVEN keeps its old meaning for the page. */
    static volatile long GIVEN_CREDITS;
    /** econ3 L4 (-Dclerk.fix2): the lifetime counters are added to under one lock (game thread and MarketBrain timer both write them); flag off = the plain += of before. Counters only, no coins. */
    static final Object CNT = new Object();
    static void addPaid(long d) { addPaid(d, CLERK_FIX2); }
    static void addPaid(long d, boolean fix) { if (fix) { synchronized (CNT) { PAID += d; } } else PAID += d; }
    static void addCredited(long d) { if (CLERK_FIX2) { synchronized (CNT) { CREDITED += d; } } else CREDITED += d; }
    static void addGiven(long d, boolean sale) { if (CLERK_FIX2) { synchronized (CNT) { GIVEN += d; if (sale) GIVEN_CREDITS += d; } } else { GIVEN += d; if (sale) GIVEN_CREDITS += d; } }
    /** Quest rewards (QuestRunner): coins the server paid bots for finishing quests, and the guide value of the items it handed them. Not "given": the quest paid. */
    static volatile long QUEST_PAID, QUEST_ITEMS;

    static synchronized void questPaid(long coins, long itemValue) { QUEST_PAID += Math.max(0, coins); QUEST_ITEMS += Math.max(0, itemValue); }
    static String clerkDay = "";
    static final long CLERK_DAILY_CAP = 2_000_000;
    static final int CLERK_DISCOUNT_PERCENT = 60;
    static final long CLERK_AFTER_MS = 24L * 3600 * 1000;
    static final long STARTER_AFTER_MS = 6L * 3600 * 1000;

    static File file() { return new File(ServerConstants.GRAND_EXCHANGE_DATA_PATH, "ledger.json"); }

    /** A bot (or "world") put units into bot stock. Call this instead of GrandExchange.addBotOffer. */
    public static synchronized boolean supply(Player who, int id, int n) { // w64 (c): false = the Exchange refused the units or threw (nothing booked); callers that ignore it are unchanged
        assertThread("Ledger.supply", QUEUE_THREADS); // audit 10-23 batch14 item4
        if (n <= 0) return true;
        try { if (!GrandExchange.Companion.addBotOffer(id, n)) { System.out.println("[Ledger] bot stock refused " + n + " x " + id + ": no lot booked (audit 10-23 X-16)"); try { Failures.Econ.supplyRefused(id, n, who); } catch (Throwable ignored) { } return false; } } catch (Throwable t) { return false; } // audit 10-23 X-16: a refused supply booked a lot nobody could ever sell
        try { core.cache.def.impl.ItemDefinition d = core.cache.def.impl.ItemDefinition.forId(id); if (d != null && !d.isUnnoted() && d.getNoteId() > 0) id = d.getNoteId(); } catch (Throwable ignored) { } // audit 10-23 X-16: noted goods are stocked under the unnoted id (addBotOffer); the lot must be keyed the same or it is never paid
        String s = who == null ? "world" : who.getUsername();
        if (who != null) W85Drops.supplied(id, n); // w85 counter (log only): bot units entering the ledger this hour, priced at the hourly line
        if (who != null && routeOn()) routeRecord(id, s); // w77: supplier of record for this item (flag on only)
        Deque<Entry> q = QUEUES.computeIfAbsent(id, k -> new ArrayDeque<>());
        Entry last = q.peekLast();
        if (last != null && last.supplier.equals(s) && System.currentTimeMillis() - last.time < 60_000) last.qty += n;
        else q.addLast(new Entry(s, n, System.currentTimeMillis()));
        return true;
    }

    /** The flood guard threw n units of this item away: the oldest lots lose them too, unpaid (consultant check Q2). */
    public static synchronized int trim(int id, int n) {
        assertThread("Ledger.trim", QUEUE_THREADS); // audit 10-23 batch14 item4
        Deque<Entry> q = QUEUES.get(id);
        int left = n;
        while (q != null && left > 0 && !q.isEmpty()) { // newest first: whoever kept piling on takes the loss (second consultant check C)
            Entry e = q.peekLast();
            if (e.qty <= left) { left -= e.qty; q.pollLast(); } else { e.qty -= left; left = 0; }
        }
        return n - left;
    }

    /** A bot came back under a different name (its old one couldn't be recreated): its lots and money owed follow it. */
    public static synchronized void rename(String from, String to) {
        assertThread("Ledger.rename", QUEUE_THREADS); // audit 10-23 batch14 item4
        if (from == null || to == null || from.equalsIgnoreCase(to)) return;
        int n = 0;
        for (Deque<Entry> q : QUEUES.values()) for (Entry e : q) if (e.supplier.equalsIgnoreCase(from)) { e.supplier = to; n++; }
        Long owed; synchronized (Wallet.OFFLINE) { owed = Wallet.OFFLINE.remove(from.toLowerCase(Locale.ROOT)); }
        if (owed != null && owed > 0) Wallet.credit(to, owed);
        if (n > 0 || owed != null) System.out.println("[Ledger] " + from + " is now " + to + ": " + n + " lots" + (owed != null ? ", " + owed + " gp owed" : "") + " moved");
    }

    /**
     * audit 10-23 O-1: files whose load failed (or partly failed) this boot. A copy is kept as <name>.bad-<ms>, as E-9 does for
     * the ledger. With block set, writeAtomic then refuses to write over the original until a clean load (loadedClean), so the
     * next boot reads the same file again. move renames the file aside instead of copying it (saves then start a fresh file:
     * for files that must keep taking new data, such as real players' grave items). Neither: a copy only (a partial load whose
     * bad entries are written back unchanged by the saver).
     */
    static final java.util.Set<String> LOAD_FAILED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    static String fileKey(File f) { return f.getAbsoluteFile().toPath().normalize().toString(); }
    public static File quarantine(File f, String who, Object why, boolean move, boolean block) {
        File bad = new File(f.getParentFile(), f.getName() + ".bad-" + System.currentTimeMillis());
        boolean kept;
        try {
            if (move) kept = f.renameTo(bad);
            else { java.nio.file.Files.copy(f.toPath(), bad.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); kept = true; }
        } catch (Throwable t) { kept = false; }
        if (block) LOAD_FAILED.add(fileKey(f));
        System.out.println("[" + who + "] load of " + f.getName() + " failed: " + why + (kept ? "; the file is kept as " + bad.getName() : "; could not keep a copy")
                + (block ? "; " + f.getName() + " will not be saved this boot" : move ? "; saving to a fresh file" : "") + " (audit 10-23 O-1)");
        try { Failures.Life.quarantined(f, who, why, kept ? bad : null, block); } catch (Throwable ignored) { } // batch 19c §10 file-quarantined
        return kept ? bad : null;
    }
    public static void loadedClean(File f) { LOAD_FAILED.remove(fileKey(f)); }
    /** audit 10-23 batch14 item2: true while writeAtomic refuses this file (its load failed or a sanity check blocked it). */
    public static boolean blocked(File f) { return f != null && LOAD_FAILED.contains(fileKey(f)); }
    static final Map<String, Long> NOT_SAVING_LOGGED = new java.util.concurrent.ConcurrentHashMap<>(); // audit 10-23 batch14 item1: the refusal line once an hour per file (tiles.json flushes every 20 legs)

    /** batch 22 O-4b: writeAtomic fsyncs (trials read these); an fsync failure is logged once an hour per file and the save goes on. */
    static final java.util.concurrent.atomic.AtomicLong FSYNCS = new java.util.concurrent.atomic.AtomicLong(), FSYNC_FAILED = new java.util.concurrent.atomic.AtomicLong();
    static final Map<String, Long> FSYNC_LOGGED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Writes a file all at once: a crash mid-save can no longer leave half a file that fails to load (audit #3). */
    public static void writeAtomic(File f, String text) throws java.io.IOException {
        if (f != null && LOAD_FAILED.contains(fileKey(f))) { Long last = NOT_SAVING_LOGGED.get(fileKey(f)); if (last == null || System.currentTimeMillis() - last > 3_600_000L) { NOT_SAVING_LOGGED.put(fileKey(f), System.currentTimeMillis()); System.out.println("[Ledger] not saving " + f.getName() + ": its load failed this boot, the file on disk is kept as it is (audit 10-23 O-1)"); } try { Failures.Life.saveRefused(f); } catch (Throwable ignored) { } return; } // batch 19c §10 save-refused (once per boot per file)
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        try (java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp); java.io.Writer w = new java.io.OutputStreamWriter(fo)) { // FileWriter's charset (the default), as before
            w.write(text); w.flush();
            try { fo.getFD().sync(); FSYNCS.incrementAndGet(); } // batch 22 O-4b: the temp file is on disk before the rename, so a power cut cannot leave a renamed empty file
            catch (java.io.IOException e) { FSYNC_FAILED.incrementAndGet(); Long last = FSYNC_LOGGED.get(fileKey(f)); if (last == null || System.currentTimeMillis() - last > 3_600_000L) { FSYNC_LOGGED.put(fileKey(f), System.currentTimeMillis()); System.out.println("[O-4b] fsync of " + tmp.getName() + " failed: " + e + "; saved without it, as before batch 22"); } }
        }
        try { java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE); }
        catch (java.nio.file.AtomicMoveNotSupportedException | java.nio.file.AccessDeniedException e) { // some filesystems: plain replace, or write in place as a last resort
            try { java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            catch (java.io.IOException e2) { try (FileWriter w = new FileWriter(f)) { w.write(text); } tmp.delete(); }
        }
    }

    /**
     * audit 10-23 batch14 item4: log-only thread-ownership check. Never throws; one line and one stack trace per operation and call
     * site per hour when the calling thread is not one of the allowed names. Silent once shutdown has begun (the saves then run on the
     * console or shutdown-hook thread with the world stopped). Names are the engine's and the add-ons' own thread names.
     */
    static final String GAME = "Major Update Worker", GE_WORKER = "GE Update Worker"; // core.worker.MajorUpdateWorker, core.game.ge.GrandExchange (overlay)
    static String[] QUEUE_THREADS = {GAME, "MarketBrain"}, SOLD_THREADS = {GAME, "MarketBrain", "Economy"}, CLERK_THREADS = {"MarketBrain"}, BANK_THREADS = {GAME};
    static final Map<String, Long> THREAD_LOGGED = new java.util.concurrent.ConcurrentHashMap<>();
    static volatile int threadViolations;
    public static void assertThread(String op, String... allowed) {
        try {
            if (Wallet.SHUTTING_DOWN) return;
            String n = Thread.currentThread().getName();
            for (String a : allowed) if (a.equals(n)) return;
            threadViolations++;
            Throwable here = new Throwable("[ThreadViolation] " + op + " stack");
            StackTraceElement[] st = here.getStackTrace(); String site = st.length > 2 ? st[2].toString() : "?"; // [0] here, [1] the checked method, [2] its caller
            String key = op + "@" + site;
            long now = System.currentTimeMillis(); Long last = THREAD_LOGGED.get(key);
            if (last != null && now - last < 3_600_000L) return;
            THREAD_LOGGED.put(key, now);
            System.out.println("[ThreadViolation] " + op + " called on thread \"" + n + "\" from " + site + ", expected " + String.join(" / ", allowed) + " (audit 10-23 batch14; logged once an hour per call site)");
            try { Failures.Life.threadViolation(op, n, site); } catch (Throwable ignored) { } // batch 19c §8.2 thread-violation (same once-an-hour key)
            here.printStackTrace(System.out);
        } catch (Throwable ignored) { }
    }

    /** The bot whose lot is next in line for this item, or null. */
    public static synchronized String headSupplier(int id) {
        Deque<Entry> q = QUEUES.get(id);
        Entry e = q == null ? null : q.peekFirst();
        return e == null ? null : e.supplier;
    }

    /**
     * A buyer takes n units out of stock, paying suppliers oldest-first at the guide price. A bot buyer must be able
     * to afford it; a null buyer is a player purchase, the flood guard or the clerks (coins come from outside).
     * Returns the number of units actually taken.
     */
    public static synchronized int consume(Player buyer, int id, int n, String reason) {
        assertThread("Ledger.consume", QUEUE_THREADS); // audit 10-23 batch14 item4
        if (n <= 0) return 0;
        int unit = price(id);
        if (buyer != null) {
            long cost = (long) unit * n;
            long have = Wallet.coins(buyer);
            if (have < cost) { n = (int) Math.max(0, have / Math.max(1, unit)); if (n <= 0) return 0; cost = (long) unit * n; }
            int taken = MarketBrain.takeFromStock(id, n);
            if (taken <= 0) return 0;
            int own = settle(id, taken, unit, reason, buyer.getUsername()); // audit E-11: its own units come back free (it paid for them and nobody was credited)
            boolean paidOk = Wallet.pay(buyer, (long) unit * (taken - own)); // w78 D1: the result is read on the sinkRoute path only
            if (taken > own) SPENT.merge(buyer.getUsername(), (long) unit * (taken - own), Long::sum);
            if (!routeOn()) noteWorldSink(id, lastNobody, unit); // w74: visibility only, the buyer was charged for these and settle paid nobody
            else routeAfterPay(id, lastNobody, unit, buyer.getUsername(), paidOk, buyer.isArtificial()); // w77 + w78 D1/D2: noted and owed back only if the pay went through; owed only for a bot buyer
            return taken;
        }
        int taken = MarketBrain.takeFromStock(id, n);
        if (taken > 0) settle(id, taken, unit, reason, "outside");
        return taken;
    }

    /**
     * A face-to-face deal: the buyer takes n units out of one particular supplier's lots (not the head of the queue),
     * paying that supplier at guide. Returns the number of units taken.
     */
    public static synchronized int consumeFrom(Player buyer, String supplier, int id, int n) {
        assertThread("Ledger.consumeFrom", QUEUE_THREADS); // audit 10-23 batch14 item4
        Deque<Entry> q = QUEUES.get(id);
        if (q == null || n <= 0) return 0;
        n = Math.min(n, waiting(supplier, id));
        int unit = price(id);
        if (n <= 0 || Wallet.coins(buyer) < (long) unit * n) return 0;
        int taken = MarketBrain.takeFromStock(id, n);
        if (taken <= 0) return 0;
        Wallet.pay(buyer, (long) unit * taken);
        SPENT.merge(buyer.getUsername(), (long) unit * taken, Long::sum);
        int left = taken;
        for (java.util.Iterator<Entry> it = q.iterator(); it.hasNext() && left > 0; ) {
            Entry e = it.next();
            if (!e.supplier.equals(supplier)) continue;
            int take = Math.min(left, e.qty); e.qty -= take; left -= take;
            if (e.qty <= 0) it.remove();
        }
        long coins = (long) unit * taken;
        if (coins > 0 && Wallet.credit(supplier, coins)) { EARNED.merge(supplier, coins, Long::sum); SmartAdventurers.FIRST_PAID.putIfAbsent(supplier.toLowerCase(java.util.Locale.ROOT), System.currentTimeMillis()); }
        return taken;
    }

    /** Units already gone from stock (a player bought them on the GE): pay the suppliers for them. */
    public static synchronized void sold(int id, int n, int unit, String reason) {
        assertThread("Ledger.sold", SOLD_THREADS); // audit 10-23 batch14 item4
        if (n > 0) settle(id, n, unit, reason, "player");
    }

    // w74 (the test notes): coins a bot buyer paid in consume() for units settle() credited to nobody ("world" lots and
    // units beyond the lot queue, with or without a queue before). Visibility only, no flag: who pays what is unchanged.
    // Guarded by Ledger.class (consume, settle and worldSinkLine all hold it). Since boot, not saved.
    static int lastNobody;
    static long worldSinkGp, worldSinkUnits;
    static final Map<Integer, long[]> WORLD_SINK = new HashMap<>(); // item id -> {units, gp}
    static synchronized void noteWorldSink(int id, int units, int unit) {
        if (units <= 0) return;
        long gp = (long) unit * units;
        worldSinkUnits += units; worldSinkGp += gp;
        long[] c = WORLD_SINK.computeIfAbsent(id, k -> new long[2]); c[0] += units; c[1] += gp;
    }
    /** w76 (the test notes): worldSinkGp at the last clerk round that took it; guarded by Ledger.class like the counters. */
    static long worldSinkMark;
    /** w76: world-stock gp paid to nobody since the last call (the last clerk round), and the mark moves up: the counter is reset per round. */
    static synchronized long sinkSinceRound() { long d = Math.max(0, worldSinkGp - worldSinkMark); worldSinkMark = worldSinkGp; return d; }
    /** The hourly "[Economy] world stock sink" line (without the "[Economy] " prefix). */
    public static synchronized String worldSinkLine() {
        java.util.List<Map.Entry<Integer, long[]>> top = new java.util.ArrayList<>(WORLD_SINK.entrySet());
        top.sort((a, b) -> a.getValue()[1] != b.getValue()[1] ? Long.compare(b.getValue()[1], a.getValue()[1]) : Integer.compare(a.getKey(), b.getKey()));
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < top.size() && i < 5; i++) { if (i > 0) s.append(','); s.append(top.get(i).getKey()).append(':').append(top.get(i).getValue()[1]); }
        return "world stock sink: gp=" + worldSinkGp + " units=" + worldSinkUnits + " items=" + (s.length() == 0 ? "-" : s) + " (paid to nobody)";
    }

    /** Returns how many of the n units were the buyer's own lots (audit E-11). */
    static int settle(int id, int n, int unit, String reason, String buyer) {
        Deque<Entry> q = QUEUES.get(id);
        int left = n, own = 0, nobody = 0;
        boolean had = q != null && !q.isEmpty(); // batch 19c §4.2: the queue existed before this settle
        while (left > 0 && q != null && !q.isEmpty()) {
            Entry e = q.peekFirst();
            int take = Math.min(left, e.qty);
            e.qty -= take; left -= take;
            if (e.qty <= 0) q.pollFirst();
            if (buyer.equals(e.supplier)) own += take;
            else if ("world".equals(e.supplier)) nobody += take; // w74: a "world" lot pays nobody
            else {
                long coins = (long) unit * take;
                if (coins > 0 && Wallet.credit(e.supplier, coins)) { EARNED.merge(e.supplier, coins, Long::sum); SmartAdventurers.FIRST_PAID.putIfAbsent(e.supplier.toLowerCase(java.util.Locale.ROOT), System.currentTimeMillis()); }
            }
        }
        // units beyond the queue were pre-ledger "world" stock: nobody to pay
        if (left > 0 && had && q.isEmpty()) try { Failures.Econ.unpaidStock(id, left, reason); } catch (Throwable ignored) { } // batch 19c §4.2 item-unpaid-stock
        lastNobody = nobody + left; // w74: world lots + units beyond the queue (had or not), read by consume under the same lock
        return own;
    }

    /** How many units of an item a supplier still has waiting in stock. */
    public static synchronized int waiting(String supplier, int id) {
        Deque<Entry> q = QUEUES.get(id);
        if (q == null) return 0;
        int n = 0;
        for (Entry e : q) if (e.supplier.equals(supplier)) n += e.qty;
        return n;
    }

    /**
     * The clerk liquidity fund: once an hour, entries that have sat unsold for a day whose supplier is broke are
     * bought by the clerks at a discount, up to a daily cap. The only coins that do not come from a player, a bot,
     * an NPC shop or alchemy, and they are logged.
     */
    static volatile long WRITTEN_OFF; static long bootAt = System.currentTimeMillis();
    /** High Alchemy coins (the game pays them, like the clerk fund): capped per day so a bow glut can't become a mint. */
    static volatile long ALCHED, alchedToday; static String alchDay = "";
    static final long ALCH_DAILY_CAP = Long.getLong("alch.cap", 150_000);
    /** batch 25 R10: coins players' AFK alchs made (AfkMagic, its own per-player daily cap); never in ALCHED or alchRoom, which stay the bots'. */
    static volatile long PLAYER_ALCHED;
    static synchronized void playerAlched(long coins) { if (coins > 0) PLAYER_ALCHED += coins; }
    static synchronized boolean alchRoom(long coins) {
        String today = new java.text.SimpleDateFormat("yyyyMMdd").format(new java.util.Date());
        if (!today.equals(alchDay)) { alchDay = today; alchedToday = 0; }
        if (alchedToday + coins > ALCH_DAILY_CAP) return false;
        alchedToday += coins; ALCHED += coins; return true;
    }

    /**
     * audit 10-23 batch14 item3: the other daily caps (Bounty's 500k a day, the bot buyer's global and per-account spend) are
     * kept in ledger.json under "caps" as {day, value}, like clerkDay/clerkPaidToday and alchDay/alchedToday: restored at load
     * when the day matches, zero on the first use after midnight. Each keeps its own zone (Bounty: UTC calendar day, was 24 h
     * from boot; the bot buyer: America/New_York). A restart used to hand out a fresh day's allowance.
     */
    static String utcDay() { return java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString(); }
    @SuppressWarnings("unchecked")
    static JSONObject capsJson() {
        JSONObject c = new JSONObject();
        try { c.put("bountyDay", Bounty.paidDay); c.put("bountyPaidToday", Bounty.paidToday); } catch (Throwable ignored) { }
        try { PrivateWorldAddons.capsTo(c); } catch (Throwable ignored) { }
        return c;
    }
    static void restoreCaps(JSONObject c) {
        if (c == null) return;
        String today = utcDay(); StringBuilder b = new StringBuilder();
        try { if (today.equals(c.get("bountyDay")) && c.get("bountyPaidToday") instanceof Number) { Bounty.paidDay = today; Bounty.paidToday = ((Number) c.get("bountyPaidToday")).longValue(); b.append("bounty ").append(Bounty.paidToday).append(" gp"); } } catch (Throwable t) { System.out.println("[Ledger] bounty cap restore: " + t); }
        try { String r = PrivateWorldAddons.capsFrom(c); if (r != null) b.append(b.length() > 0 ? ", " : "").append(r); } catch (Throwable t) { System.out.println("[Ledger] buyer cap restore: " + t); }
        System.out.println("[Ledger] daily caps (bounty day " + today + " UTC): " + (b.length() > 0 ? b + " already used today" : "nothing used yet today") + (alchedToday > 0 ? ", alch " + alchedToday + " gp (" + alchDay + ")" : "") + " (audit 10-23 batch14 item3)");
    }

    /** A real player's account (a save file exists): their credits are never written off (consultant check Q4). */
    static boolean isPlayerSave(String lower) {
        try {
            File dir = new File(core.ServerConstants.PLAYER_SAVE_PATH);
            if (!dir.isDirectory()) return false;
            String[] names = dir.list();
            if (names == null) return false;
            for (String f : names) { String base = f.endsWith(".json") ? f.substring(0, f.length() - 5) : f; if (base.equalsIgnoreCase(lower) || base.equalsIgnoreCase(lower.replace(' ', '_'))) return true; }
        } catch (Throwable ignored) { }
        return false;
    }

    /** Credits owed to names nobody will ever log in as (bots from before names were kept) are written off (audit 10-21 E1). */
    static void writeOffDeadCredits() { writeOffDead(false, null); }
    static final long WRITE_OFF_AFTER_MS = 15 * 60_000L; // everyone has spawned by then
    static boolean keepCredit(String k) { return Wallet.findOnline(k) != null || SmartAdventurers.KNOWN_NAMES.contains(k) || Artisans.TRADE_OF.containsKey(k) || ServiceBots.knows(k) || isPlayerSave(k); }
    /**
     * w74: the write-off, returning the coins written off (-1 = earlier than WRITE_OFF_AFTER_MS after boot, nothing done).
     * boot = CoinWatch runs it before its start figures (-Dcoinwatch.writeOffFirst): same rule, its own "[Ledger] boot write-off"
     * line, so the judges' "[Ledger] wrote off N gp owed" sum (subtracted from the roster start) does not count it twice.
     * keep = test hook (null = keepCredit). Callers hold Ledger.class.
     */
    static long writeOffDead(boolean boot, java.util.function.Predicate<String> keep) {
        if (System.currentTimeMillis() - bootAt < WRITE_OFF_AFTER_MS) return -1;
        long total = 0; int n = 0;
        for (Map.Entry<String, Long> e : Wallet.OFFLINE.entrySet()) {
            String k = e.getKey();
            if (keep != null ? keep.test(k) : keepCredit(k)) continue;
            if (Wallet.OFFLINE.remove(k, e.getValue())) { total += e.getValue(); n++; }
        }
        if (n > 0) { WRITTEN_OFF += total; System.out.println(boot ? "[Ledger] boot write-off: " + String.format("%,d", total) + " gp owed to " + n + " dead names, before CoinWatch's start figures (not in them)"
                                                                   : "[Ledger] wrote off " + String.format("%,d", total) + " gp owed to " + n + " names that no longer exist"); }
        return total;
    }

    /** P37: one lot bought under its own short Ledger hold, re-checked there (still queued, still eligible), so the game thread's supply/consume wait one lot, not a whole round. Returns the coins credited, 0 when skipped. */
    private static long clerkBuy(int id, Entry e, Deque<Entry> q, int pct, int max, boolean head) { return clerkBuy(id, e, q, pct, max, head, Long.MAX_VALUE); }
    /** econ1: room = gp left in the round budget (Long.MAX_VALUE = no limit, as before); the lot is cut to fit it. */
    private static long clerkBuy(int id, Entry e, Deque<Entry> q, int pct, int max, boolean head, long room) {
        synchronized (Ledger.class) {
            if (e.qty <= 0 || "world".equals(e.supplier) || QUEUES.get(id) != q || (head ? q.peekFirst() != e : !q.contains(e))) return 0;
            int unit = price(id) * pct / 100;
            int take = Math.min(e.qty, max);
            if (room != Long.MAX_VALUE && unit > 0) take = (int) Math.min((long) take, Math.max(0, room) / unit); // econ1 bandBudget
            long cost = (long) unit * take;
            if (cost <= 0 || clerkPaidToday + cost > dailyCap()) return 0;
            int taken = TEST_STOCK != null ? TEST_STOCK.applyAsInt(id, take) : MarketBrain.takeFromStock(id, take);
            if (taken <= 0) return 0;
            e.qty -= taken; if (e.qty <= 0) q.remove(e);
            long coins = (long) unit * taken;
            if (!Wallet.credit(e.supplier, coins)) { if (!CLERK_FIX2) return 0; Wallet.OFFLINE.merge(e.supplier.toLowerCase(Locale.ROOT), coins, Long::sum); } // econ2 L1: the lot is gone, so the coins are kept as owed (as collect() does), not dropped
            EARNED.merge(e.supplier, coins, Long::sum); clerkPaidToday += coins; return coins;
        }
    }
    /** P37: the hourly round runs on MarketBrain's Timer: a 5 ms breather every 50 lots, never on the game thread. */
    private static void clerkBreather(int lots) {
        if (lots % 50 != 0 || !"MarketBrain".equals(Thread.currentThread().getName())) return;
        try { Thread.sleep(5); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }

    /** P85 (cash audit 11-16): the boot clerk round ran 2 min after a restart while the bots were still offline (Wallet.coinsOf = 0),
     *  so every supplier looked broke and 70-220k gp was paid out per restart. -Dclerk.bootGrace=true skips rounds for 30 min after boot. */
    static boolean CLERK_BOOT_GRACE = Boolean.getBoolean("clerk.bootGrace");
    /** P85: optional cap on gp paid in one clerk round (0 = no cap, default). */
    static final long CLERK_ROUND_CAP = Long.getLong("clerk.roundCap", 0L);
    static volatile int CLERK_GRACE_SKIPS;
    /** money-logs: -Dclerk.kindLog=true adds a "[Clerk] kinds" line (gp paid per kind) after each round. Log only. */
    static final boolean CLERK_KIND_LOG = Boolean.getBoolean("clerk.kindLog");

    // ---------------- econ1 (the design notes): three independent flags, all default off ----------------
    /** econ1 H1+H2: each payout is added to the round's cached wealth and the poverty line re-tested; a bailout is sized to reach 1,000 gp; offline suppliers are not "broke". */
    static boolean CLERK_WEALTH_LIVE = Boolean.getBoolean("clerk.wealthLive");
    /** econ1 H3: the round budget comes from the fleet total against the band; the daily cap follows the fleet size. */
    static boolean CLERK_BAND_BUDGET = Boolean.getBoolean("clerk.bandBudget");
    /** econ1: the flood guard's cut is an export, paid to the lot owners at EXPORT_PCT of botRef (MarketBrain.hourly -> trimPaid). */
    static boolean EXPORT_PAY = Boolean.getBoolean("market.exportPay");
    /** econ2 (the design notes M1, M2, M4, L1, L2, L3): one flag, default off = today's behaviour. */
    static final boolean CLERK_FIX2 = Boolean.getBoolean("clerk.fix2");
    /** econ2 M1: the unit price bots and the clerk use: botRef (guide held within 70-150% of the base) with the flag, the raw guide without. */
    static int price(int id) { return CLERK_FIX2 ? MarketBrain.botRef(id) : MarketBrain.value(id); }
    /** econ2 M2 (pure): bot stock is never listed under the item's base price. */
    static int floorPick(int ref, Integer base, boolean fix) { return fix && base != null ? Math.max(ref, base) : ref; }
    /** econ3 M2 buy side: what a bot pays a player is counted from min(botRef, base), so 90-100% of it stays under the 110% x max(botRef, base) bot stock sells at. Pure. */
    static int ceilPick(int ref, Integer base, boolean fix) { return fix && base != null && base > 0 ? Math.min(ref, base) : ref; }
    /** econ3 M3: everything highAlch takes is there and affordable (at the price consume charges) before the day's alch allowance is booked. Pure. */
    static boolean alchReady(int n, int bowStock, int natStock, int fireStock, boolean fireStaff, long coins, long bowP, long natP, long fireP) {
        if (n <= 0 || bowStock < n || natStock < n) return false;
        if (!fireStaff && fireStock < 5 * n) return false;
        return coins >= (bowP + natP + (fireStaff ? 0 : 5 * fireP)) * n;
    }
    /** econ3 (log only): with -Dclerk.kindLog the "[Clerk] kinds" line is printed every round, all-zero rounds too, so a silent hour shows. */
    static boolean kindsDue(boolean kindLog, int items, boolean econ) { return kindLog; }
    /** econ2 L3 (pure): coins a teleport still costs after law/air runes bought from the Exchange. */
    static long teleRest(int law, int air, long lawP, long airP) { return (law >= 1 ? 0 : lawP) + (3L - Math.min(3, Math.max(0, air))) * airP; }
    /** econ2 L7 (log only, with -Dclerk.kindLog): coins minted by brokeShopSale / sellOld since the last "[Clerk] mint" line. */
    static final java.util.concurrent.atomic.AtomicLong MINT_SHOP = new java.util.concurrent.atomic.AtomicLong(), MINT_OLD = new java.util.concurrent.atomic.AtomicLong();
    static int mintKind(String method) { return method == null ? 0 : method.contains("brokeShopSale") ? 1 : method.contains("sellOld") ? 2 : 0; }
    static void noteMint(String method, long coins) { int k = mintKind(method); if (k == 1) MINT_SHOP.addAndGet(coins); else if (k == 2) MINT_OLD.addAndGet(coins); }
    static String mintLine() { long s = MINT_SHOP.getAndSet(0), o = MINT_OLD.getAndSet(0); return s == 0 && o == 0 ? null : "[Clerk] mint brokeShopSale=" + s + " sellOld=" + o; }
    static final long BAND_MID = Math.max(1L, Long.getLong("clerk.bandMid", 300_000L)), BAND_TOP = Math.max(1L, Long.getLong("clerk.bandTop", 350_000L));
    static final long BAND_ROUND_MAX = Math.max(0L, Long.getLong("clerk.bandRoundMax", 60_000L)), EXPORT_ROUND_MAX = Math.max(0L, Long.getLong("market.exportRoundMax", 30_000L));
    static final int BAND_FLEET = Math.max(1, Integer.getInteger("clerk.bandFleet", 102)), BAND_DIV = Math.max(1, Integer.getInteger("clerk.bandDiv", 2));
    static final int BAND_DAY_ROUNDS = Math.max(1, Integer.getInteger("clerk.bandDayRounds", 12)), EXPORT_PCT = Math.max(0, Math.min(100, Integer.getInteger("market.exportPct", 50)));
    static final long BAIL_LINE = 1_000, FUND_LINE = 5_000;
    // ---------------- w76 (the test notes): one flag, default off = train-93 behaviour ----------------
    /** w76 -Dclerk.sinkRecycle: the world-stock gp bots paid to nobody since the last round raises the round's clerk budget (and the day cap) by
     *  that much, capped: coins that left through world stock come back through the clerk's fund/bailout/export, never more than left. */
    static boolean SINK_RECYCLE = Boolean.getBoolean("clerk.sinkRecycle");
    /** w76: most gp recycled in one round (-Dclerk.sinkRecycle.cap, default 40,000: about twice the ~14-22k/h live sink estimate). */
    static final long SINK_RECYCLE_CAP = Math.max(0L, Long.getLong("clerk.sinkRecycle.cap", 40_000L));
    /** w76 (pure): gp recycled this round = min(sink, cap); with the band on also never past the band middle: total + the round's band
     *  spending (max(band budget, export already paid)) + recycle <= mid scaled to the fleet. 0 with no fleet total read or no bots. */
    static long recycleBudget(long sink, long cap, boolean band, long total, int bots, long mid, int fleet, long bandRaw, long trimPaid) {
        long r = Math.max(0, Math.min(sink, cap));
        if (!band) return r;
        if (total < 0 || bots <= 0) return 0;
        return Math.max(0, Math.min(r, scaled(mid, bots, fleet) - total - Math.max(bandRaw, trimPaid)));
    }
    /** w76: day-cap lift = gp the recycle actually paid today (not saved: a restart only makes the cap tighter). Guarded by Ledger.class. */
    static long recycleToday;

    // ---------------- w77 (the test notes): one flag, default off = train-93 behaviour ----------------
    /** w77 -Dclerk.sinkRoute: the gp a bot buyer paid in consume() for "world" units (paid to nobody) is owed to the bot that most
     *  recently stocked that item (supplier of record) and paid to it at the next clerk round, straight into its purse (Wallet.credit),
     *  not through the clerk's lots. Items no fleet bot ever stocked go to the recent suppliers in turn. Coins back <= coins out,
     *  capped per round (-Dclerk.sinkRoute.cap) and never past the band middle. Mutually exclusive with clerk.sinkRecycle (that one wins). */
    static boolean SINK_ROUTE = Boolean.getBoolean("clerk.sinkRoute");
    static final long SINK_ROUTE_CAP = Math.max(0L, Long.getLong("clerk.sinkRoute.cap", 40_000L));
    static final int ROUTE_RECENT_MAX = 64;
    static boolean routeOn() { return SINK_ROUTE && !SINK_RECYCLE; }
    /** w77 test seam: the fleet's active bots, lower case (null = SmartAdventurers.BRAINS with an active bot). */
    static java.util.Set<String> TEST_FLEET;
    // Guarded by Ledger.class (supply, consume and sinkRoute all hold it). Since boot, not saved: a restart drops at most one round's owed gp.
    static final Map<Integer, String> ROUTE_OF = new HashMap<>();             // item id -> last bot that stocked it
    static final LinkedHashMap<String, Boolean> ROUTE_RECENT = new LinkedHashMap<>(16, 0.75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> e) { return size() > ROUTE_RECENT_MAX; } };
    static final Map<String, Long> ROUTE_OWED = new LinkedHashMap<>();        // supplier of record -> gp owed since the last round
    static long routeSink, routePool;                                           // sink gp since the last round; the part with no supplier of record
    static volatile boolean routeBothLogged;
    static synchronized void routeRecord(int id, String who) { if (who == null || "world".equals(who)) return; ROUTE_OF.put(id, who); ROUTE_RECENT.put(who, Boolean.TRUE); }
    static synchronized void routeAccrue(int id, int units, int unit, String buyer) {
        if (units <= 0 || unit <= 0) return;
        long gp = (long) unit * units;
        routeSink += gp;
        String to = ROUTE_OF.get(id);
        if (to == null || to.equalsIgnoreCase(buyer)) routePool += gp; else ROUTE_OWED.merge(to, gp, Long::sum);
    }
    /** w78 (the test notes), sinkRoute on only: consume's tail after Wallet.pay. D1: a failed pay (buyer kept its coins)
     *  is neither noted as sink nor owed to anyone. D2: only a bot buyer's gp is owed back to the fleet; a human's world-stock gp is
     *  noted as sink (as with the flag off) but not routed. Returns true if the gp was accrued for the route. */
    static synchronized boolean routeAfterPay(int id, int units, int unit, String buyer, boolean paid, boolean bot) {
        if (!paid) return false;
        noteWorldSink(id, units, unit);
        if (!bot) return false;
        routeAccrue(id, units, unit, buyer);
        return true;
    }
    static java.util.Map<String, String> activeFleet() { // lower -> name
        java.util.Map<String, String> m = new HashMap<>();
        if (TEST_FLEET != null) { for (String n : TEST_FLEET) m.put(n.toLowerCase(Locale.ROOT), n); return m; }
        try { for (SmartAdventurers.Brain br : SmartAdventurers.BRAINS.values()) if (br != null && br.bot != null && br.bot.isActive()) m.put(br.bot.getUsername().toLowerCase(Locale.ROOT), br.bot.getUsername()); } catch (Throwable ignored) { }
        return m;
    }
    /** Pure: split want (name -> gp) down to budget, pro rata, floor; returns name -> gp to pay (zeros dropped). */
    static Map<String, Long> routeSplit(Map<String, Long> want, long budget) {
        long sum = 0; for (long v : want.values()) sum += Math.max(0, v);
        Map<String, Long> out = new LinkedHashMap<>();
        if (sum <= 0 || budget <= 0) return out;
        for (Map.Entry<String, Long> e : want.entrySet()) {
            long v = Math.max(0, e.getValue());
            long pay = sum <= budget ? v : (long) ((double) v * budget / sum);
            if (pay > 0) out.put(e.getKey(), pay);
        }
        return out;
    }
    static long routePaidTotal; static int routeRounds; // lifetime, for tests and the economy page
    /** w77: one clerk round's route. Takes the owed gp under the Ledger lock (reset per round, no carry-over), pays fleet bots only. */
    static long sinkRoute() {
        if (!routeOn()) { if (SINK_ROUTE && !routeBothLogged) { routeBothLogged = true; System.out.println("[Economy] sink route: off, clerk.sinkRecycle is on (the two are mutually exclusive)"); } return 0; }
        final boolean band = CLERK_BAND_BUDGET;
        final long bandRaw = band ? bandBudget(econTotal, econBots, BAND_MID, BAND_ROUND_MAX, BAND_FLEET, BAND_DIV) : 0;
        final java.util.Map<String, String> fleet = activeFleet();
        long sink, budget, paid = 0, unrouted = 0; int to = 0;
        synchronized (Ledger.class) {
            sink = routeSink; long pool = routePool;
            Map<String, Long> owed = new LinkedHashMap<>(ROUTE_OWED);
            java.util.List<String> recent = new ArrayList<>(ROUTE_RECENT.keySet());
            routeSink = 0; routePool = 0; ROUTE_OWED.clear();
            budget = recycleBudget(sink, SINK_ROUTE_CAP, true, econTotal, econBots, BAND_MID, BAND_FLEET, bandRaw, econTrimPaid); // band middle always respected
            Map<String, Long> want = new LinkedHashMap<>();
            for (Map.Entry<String, Long> e : owed.entrySet()) { String n = fleet.get(e.getKey().toLowerCase(Locale.ROOT)); if (n != null) want.merge(n, e.getValue(), Long::sum); else pool += e.getValue(); }
            java.util.List<String> turn = new ArrayList<>();
            for (int i = recent.size() - 1; i >= 0; i--) { String n = fleet.get(recent.get(i).toLowerCase(Locale.ROOT)); if (n != null && !turn.contains(n)) turn.add(n); } // most recent first
            if (pool > 0 && !turn.isEmpty()) { long each = pool / turn.size(), rest = pool % turn.size(); for (int i = 0; i < turn.size(); i++) want.merge(turn.get(i), each + (i < rest ? 1 : 0), Long::sum); }
            else unrouted = pool;
            for (Map.Entry<String, Long> e : routeSplit(want, budget).entrySet()) {
                if (Wallet.credit(e.getKey(), e.getValue())) { paid += e.getValue(); to++; }
            }
            routePaidTotal += paid; routeRounds++;
        }
        System.out.println("[Economy] sink route: gp=" + paid + " to=" + to + " bots sink=" + sink + " budget=" + budget + " unrouted=" + unrouted + " cap=" + SINK_ROUTE_CAP + " total=" + econTotal + " fleet=" + econBots);
        return paid;
    }

    /** Pure: a gp figure quoted for the reference fleet (102 bots), scaled to the bots counted now. */
    static long scaled(long atFleet, int bots, int fleet) { return bots <= 0 || fleet <= 0 ? 0 : atFleet * bots / fleet; }
    /** Pure: clerk gp allowed this round = clamp((mid - total) / div, 0, roundMax), mid and roundMax scaled to the fleet; 0 at or above mid, 0 with no bots. */
    static long bandBudget(long total, int bots, long mid, long roundMax, int fleet, int div) {
        if (total < 0 || bots <= 0) return 0;
        long gap = scaled(mid, bots, fleet) - total;
        return gap <= 0 ? 0 : Math.max(0, Math.min(gap / Math.max(1, div), scaled(roundMax, bots, fleet)));
    }
    /** Pure: export (trim) gp allowed this round = min(exportMax scaled, top scaled - total), never under 0: export pays up to the band top, not past it. */
    static long exportBudget(long total, int bots, long top, long exportMax, int fleet) {
        if (total < 0 || bots <= 0) return 0;
        return Math.max(0, Math.min(scaled(top, bots, fleet) - total, scaled(exportMax, bots, fleet)));
    }
    /** Pure: the day's cap under bandBudget = dayRounds full round budgets (720,000 at 102 bots, against 2,000,000 fixed). */
    static long bandDailyCap(int bots, long roundMax, int fleet, int dayRounds) { return scaled(roundMax, bots, fleet) * Math.max(1, dayRounds); }
    /** Pure: units of a lot to buy so a supplier holding wealth reaches line (rounded up, at least 1, at most max); 0 when already at the line. */
    static int unitsToLine(long wealth, long line, int unit, int max) {
        if (wealth >= line || max <= 0) return 0;
        if (unit <= 0) return max;
        return (int) Math.max(1, Math.min(max, (line - wealth + unit - 1) / unit));
    }
    /** Pure: the bailout re-test. A supplier at or over the line is no longer poor (fund uses line + 1: its test is "over 5,000"). */
    static boolean isPoor(long wealth, long line) { return wealth < line; }

    // ---------------- boot1 (the design notes): one flag, default off = today's behaviour ----------------
    /** boot1 (-Dclerk.bootFair): MarketBrain's hourly (flood-guard trim, then the clerk round) runs once per wall-clock hour slot (minute -Dclerk.bootFairMinute, default :35) instead of at boot + 2 min and every 60 min after it. A slot that falls in the boot grace, or while the fleet is still logging in, is run late as soon as both are over: not dropped, and never twice. CoinWatch.total() also counts the profiles not spawned yet. */
    static boolean BOOT_FAIR = Boolean.getBoolean("clerk.bootFair");
    static final int FAIR_MINUTE = Math.max(0, Math.min(59, Integer.getInteger("clerk.bootFairMinute", 35))), FAIR_FLEET_PCT = 90;
    static final long HOUR_MS = 3_600_000L, GRACE_MS = 30 * 60_000L, FAIR_HOLD_MAX_MS = 45 * 60_000L;
    /** boot1: when the last hourly ran: this boot's own, and before the first one the ledger file's last save (set in load(): the hourly saves right after its clerk round, so a slot older than the file has been served). Reads the file time only: no save-format change. */
    static volatile long fairLastRound;
    /** boot1 test seams (TestEcon1 offline only; null in a world): the stock take and the online lookup of clerkRound. */
    static java.util.function.IntBinaryOperator TEST_STOCK; static java.util.Set<String> TEST_ONLINE;
    /** Pure: the start (ms) of the newest hour slot at or before now. */
    static long slotAt(long now, int minute) { long off = minute * 60_000L; return Math.floorDiv(now - off, HOUR_MS) * HOUR_MS + off; }
    /** Pure: null = run the hourly now; else why not: "served" (this slot's hourly has run), "grace" (under 30 min after boot: P85), "fleet" (under 90% of the roster in, at most 45 min after boot). */
    static String fairHold(long now, long boot, long last, int minute, int in, int roster) {
        if (last >= slotAt(now, minute)) return "served";
        if (now - boot < GRACE_MS) return "grace";
        if ((long) in * 100L < (long) FAIR_FLEET_PCT * roster && now - boot < FAIR_HOLD_MAX_MS) return "fleet";
        return null;
    }

    static volatile long econTotal = -1, econTrimBudget, econTrimPaid; static volatile int econBots;
    static long dailyCap() { return (CLERK_BAND_BUDGET && econBots > 0 ? bandDailyCap(econBots, BAND_ROUND_MAX, BAND_FLEET, BAND_DAY_ROUNDS) : CLERK_DAILY_CAP) + (SINK_RECYCLE ? recycleToday : 0); } // w76: + recycled gp
    /** MarketBrain's hourly, before the flood-guard trims: one fleet-total read for the trims and the clerk round that follows. No-op with both flags off. */
    static void econRoundStart() { econRoundStart(null); }
    /** boot1 seam: fleet = {total gp, bots} (TestEcon1); null = CoinWatch.total(), as before. */
    static void econRoundStart(long[] fleet) {
        econTrimPaid = 0; econTrimBudget = 0; econTotal = -1; econBots = 0;
        if (!CLERK_BAND_BUDGET && !EXPORT_PAY && !routeOn()) return; // w77: the route needs the fleet total too
        synchronized (Ledger.class) { String today = new java.text.SimpleDateFormat("yyyyMMdd").format(new java.util.Date()); if (!today.equals(clerkDay)) { clerkDay = today; clerkPaidToday = 0; recycleToday = 0; } } // bug hunt C F1: the day rolls over before the trims, not only in clerkRound after them
        try { long[] t = fleet != null ? fleet : CoinWatch.total(); econTotal = t[0]; econBots = (int) t[1]; } catch (Throwable t) { System.out.println("[Clerk] econ1: fleet total unreadable, nothing paid this round: " + t); }
        if (EXPORT_PAY) econTrimBudget = exportBudget(econTotal, econBots, BAND_TOP, EXPORT_ROUND_MAX, BAND_FLEET);
    }
    /** econ1 (-Dmarket.exportPay): Ledger.trim with pay. The same lots lose the units (newest first); a bot owner gets EXPORT_PCT of botRef a unit while the round's export budget and the day's cap last. Returns gp paid. */
    public static long trimPaid(int id, int n) {
        assertThread("Ledger.trim", QUEUE_THREADS);
        int unit = 0; try { unit = (int) ((long) MarketBrain.botRef(id) * EXPORT_PCT / 100); } catch (Throwable ignored) { }
        long paid = 0;
        synchronized (Ledger.class) {
            Deque<Entry> q = QUEUES.get(id);
            int left = n;
            while (q != null && left > 0 && !q.isEmpty()) {
                Entry e = q.peekLast();
                int cut = Math.min(e.qty, left);
                if (e.qty <= left) q.pollLast(); else e.qty -= left;
                left -= Math.max(0, cut);
                if (unit <= 0 || cut <= 0 || "world".equals(e.supplier)) continue;
                long room = Math.min(econTrimBudget - econTrimPaid, dailyCap() - clerkPaidToday);
                long coins = unit * Math.min((long) cut, Math.max(0, room) / unit);
                if (coins <= 0 || !Wallet.credit(e.supplier, coins)) continue;
                EARNED.merge(e.supplier, coins, Long::sum); clerkPaidToday += coins; econTrimPaid += coins; paid += coins;
            }
        }
        return paid;
    }

    public static String clerkRound() { return clerkRound(System.currentTimeMillis()); }
    /** boot1 seam: the round with its clock passed in (TestEcon1); the same code. */
    static String clerkRound(long now) { // P37: no longer synchronized for the whole round; the Ledger monitor is held per lot (review)
        assertThread("Ledger.clerkRound", CLERK_THREADS); // audit 10-23 batch14 item4
        if (CLERK_BOOT_GRACE && now - bootAt < 30 * 60_000L) { CLERK_GRACE_SKIPS++; return "clerk fund: boot grace, round skipped (" + (now - bootAt) / 60_000L + " min after boot) (P85)"; }
        if (SINK_ROUTE) try { sinkRoute(); } catch (Throwable t) { System.out.println("[Economy] sink route: failed " + t); } // w77 -Dclerk.sinkRoute (off: nothing)
        int items = 0, starters = 0, lots = 0; long paid = 0, kFund = 0, kBail = 0, kExport = 0;
        final boolean live = CLERK_WEALTH_LIVE, band = CLERK_BAND_BUDGET; // econ1
        final long bandCap = band ? Math.max(0, bandBudget(econTotal, econBots, BAND_MID, BAND_ROUND_MAX, BAND_FLEET, BAND_DIV) - econTrimPaid) : 0; // export pay already spent part of the round
        final long baseCap = band ? (CLERK_ROUND_CAP > 0 ? Math.min(CLERK_ROUND_CAP, bandCap) : bandCap) : CLERK_ROUND_CAP; final boolean capOn = band || CLERK_ROUND_CAP > 0;
        // w76 -Dclerk.sinkRecycle: the world-stock sink since the last round raises this round's cap and the day cap (off: recycle = 0, cap = baseCap)
        final long sink = SINK_RECYCLE ? sinkSinceRound() : 0;
        final long recycle = SINK_RECYCLE ? recycleBudget(sink, SINK_RECYCLE_CAP, band, econTotal, econBots, BAND_MID, BAND_FLEET, band ? bandBudget(econTotal, econBots, BAND_MID, BAND_ROUND_MAX, BAND_FLEET, BAND_DIV) : 0, econTrimPaid) : 0;
        final long cap = capOn ? baseCap + recycle : baseCap;
        long dayCapBefore = 0; if (recycle > 0) synchronized (Ledger.class) { dayCapBefore = dailyCap(); recycleToday += recycle; }
        final Map<String, Boolean> on = new HashMap<>(); // econ1 H2: one online lookup per supplier per round
        java.util.function.Predicate<String> offline = n -> !on.computeIfAbsent(n.toLowerCase(Locale.ROOT), k -> TEST_ONLINE != null ? TEST_ONLINE.contains(k) : W57Sync.MARKET ? W57Sync.clerkOnline(k, n) : Wallet.findOnline(n) != null); // w64 D4: flag on, online = the round's game-thread snapshot (taken by the coinsOf line below, before this first runs)
        final Map<String, Long> wealth = new HashMap<>(); // audit E-8: one player scan per supplier per round, not one per lot and per sort comparison
        java.util.function.ToLongFunction<String> coinsOf = W57Sync.MARKET ? W57Sync.coinsOf(wealth) : n -> wealth.computeIfAbsent(n.toLowerCase(Locale.ROOT), k -> Wallet.coinsOf(n));
        List<Object[]> heads = new ArrayList<>(); // {itemId, entry, deque}
        synchronized (Ledger.class) {
            String today = new java.text.SimpleDateFormat("yyyyMMdd").format(new java.util.Date());
            if (!today.equals(clerkDay)) { clerkDay = today; clerkPaidToday = 0; recycleToday = 0; }
            try { writeOffDeadCredits(); } catch (Throwable t) { System.out.println("[Ledger] write-off: " + t); }
            for (Map.Entry<Integer, Deque<Entry>> qe : QUEUES.entrySet()) {
                Entry e = qe.getValue().peekFirst();
                if (e != null && !"world".equals(e.supplier) && now - e.time >= CLERK_AFTER_MS) heads.add(new Object[]{qe.getKey(), e, qe.getValue()});
            }
        }
        for (Object[] o : heads) {
            Entry e = (Entry) o[1]; @SuppressWarnings("unchecked") Deque<Entry> q = (Deque<Entry>) o[2];
            if (capOn && paid >= cap) break; // P85
            if (live && offline.test(e.supplier)) continue; // econ1 H2: its coins are in its saved profile, not zero
            if (coinsOf.applyAsLong(e.supplier) > 5_000) continue; // not broke: wait for a real buyer
            long coins = clerkBuy((Integer) o[0], e, q, CLERK_DISCOUNT_PERCENT, 100, true, band ? cap - paid : Long.MAX_VALUE);
            if (coins > 0) { paid += coins; kFund += coins; items++; clerkBreather(++lots); if (live) wealth.merge(e.supplier.toLowerCase(Locale.ROOT), coins, Long::sum); }
        }
        // Starter bailout: a newcomer's lot waits behind the old suppliers' queues for ever. Lots of suppliers with
        // under 1,000 gp, anywhere in the queue, are bought after 6 h (same 60% price, same daily cap, poorest first).
        List<Object[]> poor = new ArrayList<>(); // {itemId, entry, deque}
        synchronized (Ledger.class) {
            for (Map.Entry<Integer, Deque<Entry>> qe : QUEUES.entrySet())
                for (Entry e : qe.getValue())
                    if (!"world".equals(e.supplier) && now - e.time >= STARTER_AFTER_MS && e.qty > 0) poor.add(new Object[]{qe.getKey(), e, qe.getValue(), e.supplier});
        }
        if (live) poor.removeIf(o -> offline.test((String) o[3])); // econ1 H2
        poor.removeIf(o -> coinsOf.applyAsLong((String) o[3]) >= 1_000);
        poor.sort((a, b) -> Long.compare(coinsOf.applyAsLong((String) a[3]), coinsOf.applyAsLong((String) b[3])));
        for (Object[] o : poor) {
            if (capOn && paid >= cap) break; // P85
            @SuppressWarnings("unchecked") Deque<Entry> q = (Deque<Entry>) o[2];
            int bailMax = 100;
            if (live) { long w = coinsOf.applyAsLong((String) o[3]); if (!isPoor(w, BAIL_LINE)) continue; bailMax = unitsToLine(w, BAIL_LINE, price((Integer) o[0]) * CLERK_DISCOUNT_PERCENT / 100, 100); } // econ1 H1: top up to the line, not a liquidation
            long coins = clerkBuy((Integer) o[0], (Entry) o[1], q, CLERK_DISCOUNT_PERCENT, bailMax, false, band ? cap - paid : Long.MAX_VALUE);
            if (coins > 0) { paid += coins; kBail += coins; items++; starters++; clerkBreather(++lots); if (live) wealth.merge(((String) o[3]).toLowerCase(Locale.ROOT), coins, Long::sum); }
        }
        if (starters > 0) System.out.println("[Economy] starter bailout: bought " + starters + " lots from newcomers under 1,000 gp");
        // Wholesale export (owner notes #2): an artisan's finished goods unsold after 12 h are shipped to the other
        // kingdoms at 90% of guide, so the artisans get their working capital back and keep buying from gatherers.
        int exported = 0;
        List<Object[]> stale = new ArrayList<>(); // {itemId, entry, deque}
        synchronized (Ledger.class) {
            for (Map.Entry<Integer, Deque<Entry>> qe : QUEUES.entrySet())
                for (Entry e : qe.getValue())
                    if (e.qty > 0 && now - e.time >= 12L * 3600 * 1000 && Artisans.TRADE_OF.containsKey(e.supplier.toLowerCase(Locale.ROOT))) stale.add(new Object[]{qe.getKey(), e, qe.getValue()});
        }
        for (Object[] o : stale) {
            Entry e = (Entry) o[1]; @SuppressWarnings("unchecked") Deque<Entry> q = (Deque<Entry>) o[2];
            if (capOn && paid >= cap) break; // P85: export counts against the round cap too
            if (!Artisans.TRADE_OF.containsKey(e.supplier.toLowerCase(Locale.ROOT))) continue; // renamed since the scan
            long coins = clerkBuy((Integer) o[0], e, q, 90, 200, false, band ? cap - paid : Long.MAX_VALUE);
            if (coins > 0) { paid += coins; kExport += coins; items++; exported++; clerkBreather(++lots); }
        }
        synchronized (Ledger.class) { for (Deque<Entry> q : QUEUES.values()) q.removeIf(x -> x.qty <= 0); }
        if (exported > 0) System.out.println("[Economy] export: shipped " + exported + " stale artisan lots abroad at 90% of guide");
        long recycled = 0; // w76: gp paid only because of the recycle (above the base round cap or above the day cap it had before)
        if (recycle > 0) synchronized (Ledger.class) { recycled = Math.max(0, Math.min(recycle, Math.max(capOn ? paid - baseCap : 0, clerkPaidToday - dayCapBefore))); recycleToday -= recycle - recycled; }
        long today; synchronized (Ledger.class) { today = clerkPaidToday; }
        final boolean econ = live || band || EXPORT_PAY;
        if (kindsDue(CLERK_KIND_LOG, items, econ)) System.out.println("[Clerk] kinds fund=" + kFund + " bailout=" + kBail + " export=" + kExport + (econ ? " trim=" + econTrimPaid + " budget=" + (band ? cap : -1) + " total=" + econTotal + " bots=" + econBots + " flags=" + (live ? "W" : "-") + (band ? "B" : "-") + (EXPORT_PAY ? "X" : "-") : "") + (SINK_RECYCLE ? " recycle=" + recycled + " recycleBudget=" + recycle + " sink=" + sink : "")); // money-logs: log only; econ1 fields at the end
        if (CLERK_KIND_LOG) { String m = mintLine(); if (m != null) System.out.println(m); } // econ2 L7: log only
        return items == 0 ? null : "clerk fund bought " + items + " stale lots for " + String.format("%,d", paid) + " gp (today " + String.format("%,d", today) + " of " + String.format("%,d", dailyCap()) + ")";
    }

    public static synchronized String summary() {
        int lots = 0; long units = 0;
        for (Deque<Entry> q : QUEUES.values()) for (Entry e : q) { lots++; units += e.qty; }
        long earned = 0, spent = 0;
        for (long v : EARNED.values()) earned += v;
        for (long v : SPENT.values()) spent += v;
        return lots + " lots / " + String.format("%,d", units) + " attributed units; bots earned " + String.format("%,d", earned) + " gp and spent " + String.format("%,d", spent) + " gp so far";
    }

    @SuppressWarnings("unchecked")
    public static synchronized void save() {
        try { MarketBrain.drainFills(); } catch (Throwable ignored) { } // audit E-2: pay for bot-stock fills still queued (shutdown save)
        try {
            JSONObject root = new JSONObject();
            JSONObject items = new JSONObject();
            for (Map.Entry<Integer, Deque<Entry>> qe : QUEUES.entrySet()) {
                JSONArray arr = new JSONArray();
                for (Entry e : qe.getValue()) { JSONObject j = new JSONObject(); j.put("s", e.supplier); j.put("q", e.qty); j.put("t", e.time); arr.add(j); }
                if (!arr.isEmpty()) items.put(String.valueOf(qe.getKey()), arr);
            }
            root.put("items", items);
            JSONObject earned = new JSONObject(); earned.putAll(EARNED); root.put("earned", earned);
            JSONObject spent = new JSONObject(); spent.putAll(SPENT); root.put("spent", spent);
            root.put("clerkDay", clerkDay); root.put("clerkPaidToday", clerkPaidToday);
            root.put("caps", capsJson()); // audit 10-23 batch14 item3
            root.put("questPaid", QUEST_PAID); root.put("questItems", QUEST_ITEMS); root.put("paid", PAID); root.put("given", GIVEN); root.put("givenCredits", GIVEN_CREDITS); root.put("credited", CREDITED); root.put("restored", Wallet.RESTORED); root.put("writtenOff", WRITTEN_OFF); root.put("alched", ALCHED); root.put("playerAlched", PLAYER_ALCHED); root.put("alchDay", alchDay); root.put("alchedToday", alchedToday);
            JSONObject off = new JSONObject(); synchronized (Wallet.OFFLINE) { off.putAll(Wallet.OFFLINE); } root.put("offline", off); // coins owed to bots that are logged out
            file().getParentFile().mkdirs();
            writeAtomic(file(), root.toJSONString()); // a crash mid-write used to truncate the ledger (review 10-22)
        } catch (Throwable t) { System.out.println("[Ledger] save failed: " + t); try { Failures.Life.saveFailed("ledger.json", t); } catch (Throwable ignored) { } } // batch 19c §10 save-failed
    }

    public static synchronized void load() {
        File f = file();
        if (!f.exists()) return;
        fairLastRound = f.lastModified(); // boot1: read only
        try {
            JSONObject root = (JSONObject) new JSONParser().parse(new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8)); // read and closed, so a bad file can be moved aside (E-9)
            JSONObject items = (JSONObject) root.get("items");
            if (items != null) for (Object k : items.keySet()) {
                Deque<Entry> q = new ArrayDeque<>();
                for (Object o : (JSONArray) items.get(k)) { JSONObject j = (JSONObject) o; q.addLast(new Entry(String.valueOf(j.get("s")), ((Number) j.get("q")).intValue(), ((Number) j.get("t")).longValue())); }
                QUEUES.put(Integer.parseInt(String.valueOf(k)), q);
            }
            JSONObject earned = (JSONObject) root.get("earned");
            if (earned != null) for (Object k : earned.keySet()) EARNED.put(String.valueOf(k), ((Number) earned.get(k)).longValue());
            JSONObject spent = (JSONObject) root.get("spent");
            if (spent != null) for (Object k : spent.keySet()) SPENT.put(String.valueOf(k), ((Number) spent.get(k)).longValue());
            if (root.get("clerkDay") != null) clerkDay = String.valueOf(root.get("clerkDay"));
            if (root.get("clerkPaidToday") != null) clerkPaidToday = ((Number) root.get("clerkPaidToday")).longValue();
            if (root.get("paid") != null) PAID = ((Number) root.get("paid")).longValue();
            if (root.get("given") != null) GIVEN = ((Number) root.get("given")).longValue();
            if (root.get("givenCredits") != null) GIVEN_CREDITS = ((Number) root.get("givenCredits")).longValue(); // audit E-12 (absent in older files)
            if (root.get("restored") != null) Wallet.RESTORED = ((Number) root.get("restored")).longValue();
            if (root.get("writtenOff") != null) WRITTEN_OFF = ((Number) root.get("writtenOff")).longValue();
            if (root.get("alched") != null) ALCHED = ((Number) root.get("alched")).longValue();
            if (root.get("playerAlched") != null) PLAYER_ALCHED = ((Number) root.get("playerAlched")).longValue(); // batch 25 R10 (absent in older files)
            if (root.get("alchDay") != null) alchDay = String.valueOf(root.get("alchDay"));
            if (root.get("alchedToday") != null) alchedToday = ((Number) root.get("alchedToday")).longValue();
            if (root.get("questPaid") != null) QUEST_PAID = ((Number) root.get("questPaid")).longValue();
            if (root.get("questItems") != null) QUEST_ITEMS = ((Number) root.get("questItems")).longValue();
            if (root.get("credited") != null) CREDITED = ((Number) root.get("credited")).longValue();
            restoreCaps(root.get("caps") instanceof JSONObject ? (JSONObject) root.get("caps") : null); // audit 10-23 batch14 item3
            JSONObject off = (JSONObject) root.get("offline");
            if (off != null) synchronized (Wallet.OFFLINE) { for (Object k : off.keySet()) Wallet.OFFLINE.merge(String.valueOf(k), ((Number) off.get(k)).longValue(), Long::sum); }
            System.out.println("[Ledger] loaded: " + summary());
        } catch (Throwable t) { // audit E-9: the next 10-minute save would have written an empty ledger over the only copy
            File bad = new File(f.getParentFile(), f.getName() + ".bad-" + System.currentTimeMillis());
            boolean moved = f.renameTo(bad);
            System.out.println("[Ledger] load failed: " + t + (moved ? "; the unreadable file is kept as " + bad.getName() : "; could not move the unreadable file aside"));
        }
    }

    /** Coins as real items in a bot's bank; a bot that is offline keeps its balance in the ledger until it is back. */
    public static final class Wallet {
        static final int COINS = 995;
        static final Map<String, Long> OFFLINE = new java.util.concurrent.ConcurrentHashMap<>(); // credits for bots not currently online (audit: was a plain HashMap written from several threads)

        public static long coins(Player p) {
            try { return p.getBank().getAmount(COINS) + (long) p.getInventory().getAmount(COINS); } catch (Throwable t) { return 0; }
        }

        /** The server's name index doesn't know bots (AIPlayer skips it), so look through the players (audit 10-21 B1). */
        public static Player findOnline(String name) {
            if (name == null) return null;
            Player p = null;
            try { p = Repository.getPlayerByName(name); } catch (Throwable ignored) { }
            if (p != null && p.isActive()) return p;
            for (Player q : Repository.getPlayers()) if (q != null && q.isActive() && q.getUsername().equalsIgnoreCase(name)) return q;
            return null;
        }

        /** Coins put back from a saved profile at a restart: not new money, so not counted as "given" (audit 10-21 E2). */
        public static boolean restore(Player p, long amount) {
            long before = GIVEN;
            boolean ok = give(p, amount);
            GIVEN = before; RESTORED += amount;
            return ok;
        }
        public static volatile long RESTORED;

        public static long coinsOf(String name) {
            Player p = findOnline(name);
            return p != null ? coins(p) : OFFLINE.getOrDefault(name.toLowerCase(Locale.ROOT), 0L);
        }

        /**
         * A teleport: a law rune and three airs, like a player casting it. Runes the Exchange has are bought from it
         * (the runecrafter and the essence miners get paid through the ledger); only the part it can't supply is paid
         * in coins that leave the game, as before. the owner's notes 2026-10-20 (#5).
         */
        public static boolean payTeleport(Player p) { return payTeleport(p, callerKind()); }

        /** Batch 22-1: the calling method as the paid-action kind ("Preflight.out"), for the callers that give no reason. Rare calls only. */
        static String callerKind() {
            try { return StackWalker.getInstance().walk(f -> f.skip(2).findFirst()).map(fr -> fr.getClassName().replaceFirst("^.*\\.", "") + "." + fr.getMethodName()).orElse("teleport"); }
            catch (Throwable t) { return "teleport"; }
        }

        /** Batch 22-1: a toll or fare paid in coins, with the gp log line every paid path has (see payTeleport). Same result as pay(). */
        public static boolean payFee(Player p, long amount, String why) {
            boolean ok = pay(p, amount);
            if (ok && p != null && p.isArtificial()) System.out.println("[Paid] " + p.getUsername() + " " + why + " " + amount + " gp");
            return ok;
        }

        /** Batch 22-1: with the reason (the paid-action kind CoinWatch counts fleet-wide, and the gp log line's text). */
        public static boolean payTeleport(Player p, String why) {
            if (W50Look.REAL_TELE && W50Look.telePending(p)) { W50Look.teleDupFares++; return true; } // w50 (-Dbots.realTeleAnim): a fare asked again while its cast is still going is not charged twice (the second teleport only moves the landing)
            if (!Seed.ON || p == null || !p.isArtificial()) return payTeleport0(p, why); // W8 capFix scenario: flags off = the call below unchanged
            if (W6Magic.TELE) { long[] tb = Scen.teleBefore(p); boolean tok = payTeleport0(p, why); Scen.teleAfter(p, tb, tok, why); return tok; } // w14 scen tele: the cast (or its fare fallback) judged on its own rules
            long c0 = coins(p), want = price(563) + 3L * price(556);
            boolean ok = payTeleport0(p, why);
            Scen.fare(p, why, ok, c0 - coins(p), want);
            return ok;
        }

        static boolean payTeleport0(Player p, String why) {
            if (W52Coin.REPLAY_VIRTUAL && W52Coin.isVirtual(p)) return W52Coin.virtualTeleport(p, why, Math.max(100, price(563) + 3L * price(556))); // w52 (-Dbots.coin.replayVirtual): a replayer's fare is a pure sink, no runes taken from bot stock
            if (W60Fire.ALCH2 && W60Fire.saveHook(p, why)) return false; // w72 (-Dbots.magic.alchAll.fix2): a Magic 55+ bot under 1,000 gp keeps its coins for a cast and walks (convenience reasons only; never a flee or rescue)
            if (W6Magic.TELE && W6MagicCast.castTele(p, why)) return true; // W6 Magic (-Dbots.magic.tele): a real cast from its own runes (shortfall bought from bot stock); else the fare below
            final long lawP = price(563), airP = price(556); // econ2 M1/L3: the same unit price consume() charges
            long cost = Math.max(100, lawP + 3L * airP);
            if (p == null || coins(p) < cost) return false;
            if (CLERK_FIX2) return payTeleport2(p, why, cost, lawP, airP);
            CoinWatch.paid(p, why); // batch 22 task 4: the coin-drain alarm's paid-action count (bug 296); never throws
            int law = MarketBrain.stockOf(563) >= 1 ? consume(p, 563, 1, "teleport") : 0;
            int air = MarketBrain.stockOf(556) >= 3 ? consume(p, 556, 3, "teleport") : 0;
            long rest = (law >= 1 ? 0 : lawP) + (3L - air) * airP;
            if (p.isArtificial()) System.out.println("[Paid] " + p.getUsername() + " " + why + " " + cost + " gp (runes " + (law >= 1 && air >= 3 ? "from the Exchange" : "partly in coins " + Math.max(1, rest)) + ")"); // batch 22-1: every paid teleport has a gp line
            if (law >= 1 && air >= 3) return true;
            return pay(p, Math.max(1, rest));
        }

        /** econ2 L3 (-Dclerk.fix2): the paid-action count and the gp line only once the teleport is really paid for. */
        static boolean payTeleport2(Player p, String why, long cost, long lawP, long airP) {
            int law = MarketBrain.stockOf(563) >= 1 ? consume(p, 563, 1, "teleport") : 0;
            int air = MarketBrain.stockOf(556) >= 3 ? consume(p, 556, 3, "teleport") : 0;
            long rest = teleRest(law, air, lawP, airP);
            boolean runes = law >= 1 && air >= 3;
            if (!runes && !pay(p, Math.max(1, rest))) { System.out.println("[Paid] " + p.getUsername() + " " + why + " FAILED: " + Math.max(1, rest) + " gp short after runes (law " + law + " air " + air + ")"); return false; }
            CoinWatch.paid(p, why);
            if (p.isArtificial()) System.out.println("[Paid] " + p.getUsername() + " " + why + " " + cost + " gp (runes " + (runes ? "from the Exchange" : "partly in coins " + Math.max(1, rest)) + ")");
            return true;
        }

        /** Takes coins from the bank first, then the inventory. Returns false (and takes nothing) if short. */
        public static boolean pay(Player p, long amount) {
            assertThread("Wallet.pay", BANK_THREADS); // audit 10-23 batch14 item4
            if (amount <= 0) return true;
            if (coins(p) < amount) return false;
            addPaid(amount);
            try {
                long fromBank = Math.min(amount, p.getBank().getAmount(COINS));
                boolean okB = true, okI = true; // batch 19c §4.7: the removes' results, read for pay-failed-with-coins only (pay still returns as before)
                if (fromBank > 0) okB = p.getBank().remove(new Item(COINS, (int) fromBank));
                long rest = amount - fromBank;
                if (rest > 0) okI = p.getInventory().remove(new Item(COINS, (int) rest));
                if (CLERK_FIX2 && (!okB || !okI)) { // econ2 L2: no effect without pay: put back the half that did leave, undo PAID, report false
                    if (okB && fromBank > 0) p.getBank().add(new Item(COINS, (int) fromBank));
                    if (okI && rest > 0) p.getInventory().add(new Item(COINS, (int) rest));
                    addPaid(-amount);
                    try { Failures.Econ.payFailed(p, amount, coins(p), (okB ? "" : "bank remove false ") + (okI ? "" : "pack remove false") + " (undone)"); } catch (Throwable ignored) { }
                    return false;
                }
                try { Failures.walletMove(p, -amount); if (!okB || !okI) Failures.Econ.payFailed(p, amount, amount, (okB ? "" : "bank remove false ") + (okI ? "" : "pack remove false")); } catch (Throwable ignored) { } // batch 19c §4.1 / §4.7
                return true;
            } catch (Throwable t) { try { Failures.Econ.payFailed(p, amount, coins(p), String.valueOf(t)); } catch (Throwable ignored) { } return false; } // batch 19c §4.7: had the coins, the remove threw
        }

        public static boolean credit(String name, long amount) {
            if (amount <= 0) return false;
            addCredited(amount);
            Player p = findOnline(name);
            if (p == null || !p.isActive() || SHUTTING_DOWN) { OFFLINE.merge(name.toLowerCase(Locale.ROOT), amount, Long::sum); return true; } // audit 10-23 X-7: at shutdown a queued pulse never runs; owed coins are saved and collected at the next login
            if (!p.isArtificial()) { final Player hp = p; final long amt = amount; core.game.world.GameWorld.getPulser().submit(new core.game.system.task.Pulse(1) { @Override public boolean pulse() { try { hp.sendMessage("<col=0b5e1f>Your Exchange lot sold for " + String.format("%,d", amt) + " gp; it's in your bank."); } catch (Throwable ignored) { } return true; } }); }
            // Banks are only touched on the game thread (audit #1): a credit from a timer thread is queued there.
            if (!Thread.currentThread().getName().contains("Major Update")) {
                final Player who = p; final long amt = amount;
                core.game.world.GameWorld.getPulser().submit(new core.game.system.task.Pulse(1) { @Override public boolean pulse() { if (!who.isActive() || !give(who, amt, true)) OFFLINE.merge(who.getUsername().toLowerCase(Locale.ROOT), amt, Long::sum); return true; } }); // audit 10-23 S-9: a bot that logged out meanwhile is owed it, not its cleared bank
                return true;
            }
            return give(p, amount, true);
        }

        public static boolean give(Player p, long amount) {
            boolean ok = give(p, amount, false);
            if (ok && CLERK_KIND_LOG) try { noteMint(StackWalker.getInstance().walk(f -> f.skip(1).findFirst()).map(StackWalker.StackFrame::getMethodName).orElse(null), amount); } catch (Throwable ignored) { } // econ2 L7: log only
            return ok;
        }

        /** audit 10-23 X-7: set first thing at shutdown; credits then go to OFFLINE (saved with the ledger) instead of pulses that never run. */
        public static volatile boolean SHUTTING_DOWN;

        /** sale: a sale credit or owed coins being handed over, counted in GIVEN_CREDITS as well (audit E-12). */
        static boolean give(Player p, long amount, boolean sale) {
            assertThread("Wallet.give", BANK_THREADS); // audit 10-23 batch14 item4
            if (amount <= 0) return false;
            addGiven(amount, sale);
            try {
                int cur = p.getBank().getAmount(COINS);
                long over = Math.max(0, (long) cur + amount - Integer.MAX_VALUE); // audit E-12: what doesn't fit the stack was silently lost; now kept as owed
                long total = Math.min(Integer.MAX_VALUE, cur + amount);
                if (cur > 0) p.getBank().remove(new Item(COINS, cur));
                if (p.getBank().add(new Item(COINS, (int) total))) { try { Failures.walletMove(p, amount - over); } catch (Throwable ignored) { } return owe(p, over); } // batch 19c §4.1
                // bank full (no coin stack to add to): the pack, and failing that put the old stack back (audit #14)
                if (cur > 0) p.getBank().add(new Item(COINS, cur));
                try { Failures.bankFull(p, "wallet.give", COINS); } catch (Throwable ignored) { } // batch 19c §4.5 bank-full
                if (p.getInventory().add(new Item(COINS, (int) Math.min(Integer.MAX_VALUE, amount - over)))) { try { Failures.walletMove(p, amount - over); } catch (Throwable ignored) { } return owe(p, over); } // batch 19c §4.1
                addGiven(-amount, sale); // audit 10-23 X-8: nothing was handed over
                try { Failures.Econ.itemLost(p, COINS, amount, "wallet.give", "-"); } catch (Throwable ignored) { } // batch 19c §4.2 item-lost-on-handover
                return false;
            } catch (Throwable t) { return false; }
        }

        /** Audit E-12: coins beyond a full stack wait in OFFLINE (collected at the next login or return), logged. Always true. */
        static boolean owe(Player p, long over) {
            if (over <= 0) return true;
            OFFLINE.merge(p.getUsername().toLowerCase(Locale.ROOT), over, Long::sum);
            System.out.println("[Ledger] " + p.getUsername() + "'s coin stack is full: " + String.format("%,d", over) + " gp kept as owed");
            return true;
        }

        /** When a bot comes back (same name), hand over what it earned while away. */
        public static long collect(Player p) {
            Long due = OFFLINE.remove(p.getUsername().toLowerCase(Locale.ROOT));
            if (due == null || due <= 0) return 0;
            if (!give(p, due, true)) { OFFLINE.merge(p.getUsername().toLowerCase(Locale.ROOT), due, Long::sum); return 0; } // audit 10-23 X-8: full bank and pack: still owed, not lost
            try { Failures.econNote(p, Failures.COLLECT); } catch (Throwable ignored) { } // batch 19c §4.1
            return due;
        }
    }
}
