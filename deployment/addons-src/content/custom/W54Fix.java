package content.custom;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * w54 caps, logging and hygiene (train-87 Lane D draft). Every fix is behind its own default-off flag; this class's static init
 * only reads system properties (the hour timer starts only when a flag is on). Audit numbers: F = audit-1, G = audit-2.
 *
 *   -Dbots.con.logFix     F15a  the [W46] run line prints the actual Exchange fills (Ledger.consume) instead of the planned counts
 *   -Dbots.con.feeFix     F15c  a sawmill fee booked into the W46 hour at run start is given back when the walk aborts before paying
 *   -Dbots.prayer.logFix  F8    the [W48] run line prints the bones in the pack (what endBone buries) instead of the withdrawn count
 *   -Dbots.caps.seedOnly  F17b  a cap-raising -D knob (ladder hour/run caps) above its default is honoured only on a farm world (Seed.ALLOWED)
 *   -Dbots.mem.weakMaps   G18   Spectacle.PARTY_LAST weak keys; CHALLENGES pruned of expired entries; NavWalker.OUTSIDE_LAST only for our bots
 *   -Dbots.fix.p84First   G20b  Resources.skipHunt: the P84 Karamja pocket skip works without -Dhunt.skipUnreachable
 *   -Dbots.fix.hubFlat    G20c  Hubs thermostat: a flat band (lo >= hi) with the count on it arms neither under nor over
 *   -Dbots.fix.huntEmpty  G20d  HuntMap.build: a drop table with no ids is skipped instead of aborting the rest of the build
 *   -Dbots.fix.priceLine  G21a  BotChat.Items.priceLine: the first "yew" -> "yew logs" style match is kept (labelled break)
 *   -Dbots.fix.wolfRetry  G21c  QuestWolfWhistle.fight: the step's reset also clears the special-attack tries
 *   -Dbots.fix.buyerDay   G21d  PrivateWorldAddons: the buyer's day roll and the ledger snapshot (capsTo) under one lock, spentAll zeroed before the day moves
 *   -Dbots.fix.persist    G16   JSON loads close their FileReader; NavGrid.save keeps the good nav-p0.bin when the rename fails
 */
final class W54Fix {
    private W54Fix() { }

    static final boolean CON_LOG = Boolean.getBoolean("bots.con.logFix");
    static final boolean CON_FEE = Boolean.getBoolean("bots.con.feeFix");
    static final boolean PRAYER_LOG = Boolean.getBoolean("bots.prayer.logFix");
    static final boolean CAPS_SEED = Boolean.getBoolean("bots.caps.seedOnly");
    static final boolean MEM_WEAK = Boolean.getBoolean("bots.mem.weakMaps");
    static final boolean P84_FIRST = Boolean.getBoolean("bots.fix.p84First");
    static final boolean HUB_FLAT = Boolean.getBoolean("bots.fix.hubFlat");
    static final boolean HUNT_EMPTY = Boolean.getBoolean("bots.fix.huntEmpty");
    static final boolean PRICE_LINE = Boolean.getBoolean("bots.fix.priceLine");
    static final boolean WOLF_RETRY = Boolean.getBoolean("bots.fix.wolfRetry");
    static final boolean BUYER_DAY = Boolean.getBoolean("bots.fix.buyerDay");
    static final boolean PERSIST = Boolean.getBoolean("bots.fix.persist");
    static final boolean ANY = CON_LOG || CON_FEE || PRAYER_LOG || CAPS_SEED || MEM_WEAK || P84_FIRST || HUB_FLAT || HUNT_EMPTY || PRICE_LINE || WOLF_RETRY || BUYER_DAY || PERSIST;

    static volatile int conLogs, feeBacks, prayerLogs, capClamps, challengePrunes, outsideSkips, p84Firsts, hubFlats, huntEmpties, priceFixes, wolfResets, buyerRolls, readersClosed, navKeeps;
    static volatile long feeBackGp;

    static {
        if (ANY) { // the hour line only with a lane flag on (own daemon timer, as W50Look)
            long ms = Long.getLong("w54.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w54-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String hourLine() {
        return "[W54] hour: conLog=" + conLogs + " feeBack=" + feeBacks + " feeBackGp=" + feeBackGp + " prayerLog=" + prayerLogs + " capClamp=" + capClamps
                + " challengePrune=" + challengePrunes + " outsideSkip=" + outsideSkips + " p84First=" + p84Firsts + " hubFlat=" + hubFlats + " huntEmpty=" + huntEmpties
                + " priceLine=" + priceFixes + " wolfReset=" + wolfResets + " buyerRoll=" + buyerRolls + " readerClosed=" + readersClosed + " navKeep=" + navKeeps
                + " flags=" + (CON_LOG ? "L" : "-") + (CON_FEE ? "F" : "-") + (PRAYER_LOG ? "P" : "-") + (CAPS_SEED ? "C" : "-") + (MEM_WEAK ? "M" : "-")
                + (P84_FIRST ? "K" : "-") + (HUB_FLAT ? "H" : "-") + (HUNT_EMPTY ? "E" : "-") + (PRICE_LINE ? "Q" : "-") + (WOLF_RETRY ? "W" : "-")
                + (BUYER_DAY ? "B" : "-") + (PERSIST ? "S" : "-");
    }

    // ------------------------------------------------------------------ F15a / F8: the run lines with what really happened

    /** F15a: the planned vs actual fills of one W46 run; null when they agree (nothing to say). */
    static String conLogLine(String bot, int plannedMain, int gotMain, int plannedNails, int gotNails) {
        if (plannedMain == gotMain && plannedNails == gotNails) return null;
        return "[W54] conLog " + bot + " planned " + plannedMain + " got " + gotMain + ", nails planned " + plannedNails + " got " + gotNails;
    }
    static void conLog(String bot, int plannedMain, int gotMain, int plannedNails, int gotNails) {
        String s = conLogLine(bot, plannedMain, gotMain, plannedNails, gotNails);
        if (s != null) { conLogs++; System.out.println(s); }
    }

    /** F8: the withdrawn/bought count vs the bones in the pack endBone will bury; null when equal. */
    static String prayerLogLine(String bot, int withdrawn, int inPack) {
        return withdrawn == inPack ? null : "[W54] prayerLog " + bot + " withdrew " + withdrawn + ", buries " + inPack + " (pack held " + (inPack - withdrawn) + ")";
    }
    static void prayerLog(String bot, int withdrawn, int inPack) {
        String s = prayerLogLine(bot, withdrawn, inPack);
        if (s != null) { prayerLogs++; System.out.println(s); }
    }

    // ------------------------------------------------------------------ F15c: the sawmill fee booked at run start

    /** bot (lower case) -> {hour, fee}: booked into W46Con's hour by W46Hooks.run, not yet paid at the mill. */
    static final Map<String, long[]> FEE_DUE = new ConcurrentHashMap<>();
    static String key(String bot) { return bot == null ? "?" : bot.toLowerCase(Locale.ROOT); }

    static void feeBooked(String bot, long hour, long fee) { if (fee > 0) FEE_DUE.put(key(bot), new long[]{hour, fee}); }
    /** The mill took its fee: a smaller fee than booked (fewer logs) gives the rest back. Returns the gp given back. */
    static long feePaid(String bot, long paid) {
        long[] d = FEE_DUE.remove(key(bot));
        if (d == null || paid >= d[1]) return 0;
        return giveBack(bot, d[0], d[1] - Math.max(0, paid), "paid " + paid + " of " + d[1]);
    }
    /** The run ended before the mill was paid: the whole booked fee goes back. Returns the gp given back. */
    static long feeUnpaid(String bot, String why) {
        long[] d = FEE_DUE.remove(key(bot));
        return d == null ? 0 : giveBack(bot, d[0], d[1], why);
    }
    static long giveBack(String bot, long hour, long gp, String why) {
        unspend(hour, gp);
        feeBacks++; feeBackGp += gp;
        System.out.println("[W54] feeBack " + bot + " " + gp + " gp (" + why + ")");
        return gp;
    }
    /** W46Con.spend undone: the hour only while it is still that hour (W46Con's own methods lock on W46Con.class). */
    static void unspend(long hour, long gp) {
        if (gp <= 0) return;
        synchronized (W46Con.class) {
            if (W46Con.hourKey == hour) W46Con.hourSpent = Math.max(0, W46Con.hourSpent - gp);
            W46Con.spent = Math.max(0, W46Con.spent - gp);
        }
    }

    // ------------------------------------------------------------------ F17b: cap-raising knobs on live

    /** The pure rule: a farm world takes any asked value; elsewhere a value above the default falls back to the default. */
    static long clamp(long asked, long def, boolean farm) {
        long a = Math.max(0, asked);
        return farm || a <= def ? a : def;
    }
    /** Long knob read through the rule (called only with -Dbots.caps.seedOnly on; Seed.ALLOWED read here, never with it off). */
    static long cap(String prop, long def) {
        long asked = Long.getLong(prop, def), got = clamp(asked, def, Seed.ALLOWED);
        if (got != Math.max(0, asked)) { capClamps++; System.out.println("[W54] capClamp " + prop + " " + asked + " -> " + got + " (not a farm world)"); }
        return got;
    }
    static int capInt(String prop, int def) {
        int asked = Integer.getInteger(prop, def); long got = clamp(asked, def, Seed.ALLOWED);
        if (got != Math.max(0, asked)) { capClamps++; System.out.println("[W54] capClamp " + prop + " " + asked + " -> " + got + " (not a farm world)"); }
        return (int) got;
    }

    // ------------------------------------------------------------------ G18: maps that kept dead brains

    /** CHALLENGES (human -> {Brain, expiry}): expired entries out before a new one goes in. Returns how many went. */
    static int pruneChallenges(Map<String, Object[]> m, long now) {
        int n = 0;
        for (Iterator<Map.Entry<String, Object[]>> it = m.entrySet().iterator(); it.hasNext(); ) {
            Object[] v = it.next().getValue();
            if (v == null || v.length < 2 || !(v[1] instanceof Long) || now > (Long) v[1]) { it.remove(); n++; }
        }
        if (n > 0) challengePrunes += n;
        return n;
    }

    // ------------------------------------------------------------------ G20

    /** G20b: the P84 pocket test before the hunt.skipUnreachable gate (only reached with the fix on). */
    static boolean p84First(boolean p84On, int x, int y, int z) { return p84On && z == 0 && P84.inPocket(x, y); }
    /** G20c: a band with no width (lo >= hi) and the count on it: neither under nor over. */
    static boolean flatBand(int lo, int hi, int c) { return lo >= hi && c >= hi && c <= lo; }
    static final java.util.Set<String> HUB_FLAT_SAID = ConcurrentHashMap.newKeySet();
    static boolean hubFlat(String hub, int lo, int hi, int c) {
        if (!flatBand(lo, hi, c)) return false;
        hubFlats++;
        if (HUB_FLAT_SAID.add(String.valueOf(hub))) System.out.println("[W54] hubFlat " + hub + " band " + lo + "-" + hi + " count " + c + ": neither under nor over");
        return true;
    }
    static void huntEmpty(Object ids) { huntEmpties++; System.out.println("[W54] huntEmpty skips a drop table with no npc ids (ids=" + ids + ")"); }

    // ------------------------------------------------------------------ G21

    static final String[] PRICE_PRE = {"", "raw ", "cooked "}, PRICE_SUF = {" logs", " ore", " bar", " bones", " hide", " rune"};
    /** G21a: priceLine's shorthand lookup, the first match kept (the old loop's break left only the inner loop). */
    static Integer priceId(Map<String, Integer> byName, String q) {
        for (String pre : PRICE_PRE) for (String suf : PRICE_SUF) { Integer id = byName.get(pre + q + suf); if (id != null) { priceFixes++; return id; } }
        return null;
    }
    /** The old loop, kept for the unit only (pins the old answer). */
    static Integer priceIdOld(Map<String, Integer> byName, String q) {
        Integer id = null;
        for (String pre : PRICE_PRE) for (String suf : PRICE_SUF) { id = byName.get(pre + q + suf); if (id != null) break; }
        return id;
    }

    // ------------------------------------------------------------------ G16: file handling

    /** A JSON file parsed with its reader closed (org.json.simple). */
    static Object parseJson(org.json.simple.parser.JSONParser parser, File f) throws IOException, org.json.simple.parser.ParseException {
        try (FileReader r = new FileReader(f)) { Object o = parser.parse(r); readersClosed++; return o; }
    }
    /** NavGrid.save's last step: tmp over f, replacing it; when the move fails the good f stays. True when moved. */
    static boolean replaceFile(File tmp, File f) {
        try { Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); return true; } catch (Throwable ignored) { }
        try { Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING); return true; } catch (Throwable t) {
            navKeeps++;
            System.out.println("[W54] navKeep " + f.getName() + " kept, the new copy stays in " + tmp.getName() + " (" + t + ")");
            return false;
        }
    }
}
