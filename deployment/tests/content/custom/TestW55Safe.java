package content.custom;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * w55-bot-safety unit (the test notes): runs W55Safe's decision and money paths offline (no world). Flags off: every
 * flag false, no output, no counters. Any flags: the pure rules (blessGrave refusal, vanishKeep, bankStall exemption, rescue-trip,
 * door skip, stale route index, ::ask rate, refining-edit decline) and the travelling trader pack/stash conservation (bank + pack +
 * Exchange stock before == after; flags-off old loop pinned at its exact duplicate). Source shape: each hook line names its flag.
 * usage: java content.custom.TestW55Safe <addons-src/content/custom dir>; exit 1 on any FAIL.
 */
public final class TestW55Safe {
    static int pass, fail;
    static final PrintStream ORIG = System.out;
    static void check(String what, boolean ok) { if (ok) pass++; else fail++; System.out.println("[TestW55Safe] " + (ok ? "PASS " : "FAIL ") + what); }
    static void eq(String what, long got, long want) { check(what + " = " + want + (got == want ? "" : " (got " + got + ")"), got == want); }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";

        // ---- flags: off unless set; with all off the class prints nothing at init and the hour line is not scheduled
        PrintStream out = System.out; ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true));
        boolean any; String flags;
        try { any = W55Safe.ANY; flags = W55Safe.flags(); } finally { System.setOut(out); }
        boolean anySet = false;
        for (String f : new String[]{"blessGrave", "vanishKeep", "logOutOnce", "bankStall", "rescueTrip", "navRevert", "offGround", "routeIdx", "askRate", "partner", "questCoins", "refineEdit", "traderPack", "zeroHpDeath"})
            anySet |= Boolean.getBoolean("bots.safe." + f);
        check("ANY matches the bots.safe.* properties (" + flags + ")", any == anySet);
        check("class init printed nothing", buf.size() == 0);
        if (!anySet) check("flags string all off", flags.equals("-------------"));

        // ---- G6 blessGrave refusal (pure)
        check("bless: idle 70-Prayer same plane ok", W55Safe.blessRefusal(true, 70, false, false, false, 0, 0) == null);
        check("bless: busy/service bot refused", "busy".equals(W55Safe.blessRefusal(false, 99, false, false, false, 0, 0)));
        check("bless: Prayer 1 refused", "prayer".equals(W55Safe.blessRefusal(true, 1, false, false, false, 0, 0)));
        check("bless: Prayer 69 refused", "prayer".equals(W55Safe.blessRefusal(true, 69, false, false, false, 0, 0)));
        check("bless: Wilderness grave refused", "wild".equals(W55Safe.blessRefusal(true, 80, true, false, false, 0, 0)));
        check("bless: boss lair refused", "wild".equals(W55Safe.blessRefusal(true, 80, false, true, false, 0, 0)));
        check("bless: gated grave refused", "gated".equals(W55Safe.blessRefusal(true, 80, false, false, true, 0, 0)));
        check("bless: other floor refused", "plane".equals(W55Safe.blessRefusal(true, 80, false, false, false, 0, 1)));
        { // failed walk: 5-min cooldown kept (old: removed, the next bot paid at once)
            Map<String, Long> blessed = new HashMap<>(); blessed.put("griefer", System.currentTimeMillis());
            System.setOut(new PrintStream(new ByteArrayOutputStream(), true));
            try { W55Safe.blessFailed(blessed, "griefer"); } finally { System.setOut(out); }
            long left = 30 * 60_000L - (System.currentTimeMillis() - blessed.get("griefer"));
            check("bless: failed walk keeps ~5 min of cooldown (" + left / 1000 + " s)", left > 4 * 60_000L && left <= 5 * 60_000L);
        }
        { // G6 follow-up: a failed paid walk refunds exactly the fare. Model: bot wallet, rune supplier wallet, Exchange stock value.
            // Fare A (coins only, Wallet.pay sinks 300); fare B (runes from the Exchange: bot pays the supplier 300, stock loses 300 of runes).
            for (int kind = 0; kind < 2; kind++) {
                final int k = kind; final long cost = 300;
                for (int on = 0; on < 2; on++) {
                    final long[] w = {10_000, 2_000, 5_000}; // bot, supplier, stock value
                    long before = w[0] + w[1] + w[2];
                    java.util.function.BooleanSupplier pay = () -> { if (w[0] < cost) return false; w[0] -= cost; if (k == 1) { w[1] += cost; w[2] -= cost; } return true; };
                    long fare;
                    System.setOut(new PrintStream(new ByteArrayOutputStream(), true));
                    try {
                        if (on == 1) { fare = W55Safe.payFare(() -> w[0], pay); fare -= W55Safe.refundFare("bot", "griefer", fare, g -> { w[0] += g; return true; }); }
                        else { pay.getAsBoolean(); fare = cost; } // flags off: the old path, paid and never refunded
                    } finally { System.setOut(out); }
                    long after = w[0] + w[1] + w[2];
                    String tag = (k == 0 ? "coin fare" : "Exchange-rune fare") + (on == 1 ? " flag on" : " flag off");
                    if (on == 1) check("bless refund: " + tag + ": conserved (" + before + " == " + after + "), bot wallet " + w[0] + ", nothing owed back", before == after && w[0] == 10_000 && fare == 0);
                    else check("bless refund: " + tag + ": pins old leak of exactly " + cost + " gp (" + (before - after) + ")", before - after == cost && fare == cost);
                }
            }
            check("bless refund: unpaid fare -> -1, nothing refunded", W55Safe.payFare(() -> 50, () -> false) == -1);
            final long[] given = {0};
            check("bless refund: zero fare (walk, no teleport) refunds nothing", W55Safe.refundFare("bot", "p", 0, g -> { given[0] += g; return true; }) == 0 && given[0] == 0);
            System.setOut(new PrintStream(new ByteArrayOutputStream(), true));
            long r; try { r = W55Safe.refundFare("bot", "p", 77, g -> false); } finally { System.setOut(out); }
            check("bless refund: failed give reports 0 (fare stays owed in the walk)", r == 0);
            String tt = read(dir, "TradeTalk.java");
            check("bless refund: TradeTalk pays via W55Safe.payFare only under BLESS, old line kept in else", tt.contains("if (W55Safe.BLESS) { if (bot.getLocation().getDistance(there) > 20 && (fare[0] = W55Safe.payFare(") && tt.contains("else if (bot.getLocation().getDistance(there) > 20 && !Ledger.Wallet.payTeleport(bot)) return"));
            check("bless refund: two refund hooks (stone gone, walk failed)", count(tt, "fare[0] -= W55Safe.refundFare(") == 2);
        }

        // ---- G7a vanishKeep / G7c bankStall (pure)
        check("vanish: remembered and not written -> kept", W55Safe.keepDecision(true, false));
        check("vanish: already written -> not doubled", !W55Safe.keepDecision(true, true));
        check("vanish: never saved -> nothing", !W55Safe.keepDecision(false, false));
        { // w64 F1/F2: the kept entry is the live state at the first sighting; logOut forgets it
            org.json.simple.JSONObject snap = new org.json.simple.JSONObject(); org.json.simple.JSONArray oldGear = new org.json.simple.JSONArray(), oldPack = new org.json.simple.JSONArray(), oldAmmo = new org.json.simple.JSONArray(), lv = new org.json.simple.JSONArray();
            oldGear.add(1127); oldGear.add(1163); { org.json.simple.JSONArray e = new org.json.simple.JSONArray(); e.add(1515); e.add(27); oldPack.add(e); } oldAmmo.add(892); oldAmmo.add(500); lv.add(70);
            snap.put("name", "W64 Bot"); snap.put("coins", 90_000L); snap.put("gear", oldGear); snap.put("pack", oldPack); snap.put("bank", new org.json.simple.JSONArray()); snap.put("ammo", oldAmmo); snap.put("levels", lv); snap.put("fav", 3);
            org.json.simple.JSONArray gear = new org.json.simple.JSONArray(); gear.add(1127);
            org.json.simple.JSONObject it = new org.json.simple.JSONObject(); { org.json.simple.JSONArray bk = new org.json.simple.JSONArray(), e = new org.json.simple.JSONArray(); e.add(1513); e.add(4); bk.add(e); it.put("pack", new org.json.simple.JSONArray()); it.put("bank", bk); } // what putItems writes for an empty pack, one bank stack, no quiver
            org.json.simple.JSONObject n = W55Safe.liveEntry(snap, 1_200L, gear, it);
            check("vanish w64: coins spent since the save do not come back", ((Number) n.get("coins")).longValue() == 1_200L && ((Number) snap.get("coins")).longValue() == 90_000L);
            check("vanish w64: gear, pack, bank and quiver are the live ones", n.get("gear") == gear && ((org.json.simple.JSONArray) n.get("pack")).isEmpty() && ((org.json.simple.JSONArray) n.get("bank")).size() == 1 && !n.containsKey("ammo"));
            check("vanish w64: name, levels and the rest stay from the save", "W64 Bot".equals(n.get("name")) && n.get("levels") == lv && ((Number) n.get("fav")).intValue() == 3);
            W55Safe.remember("w64 bot", snap); W55Safe.VANISH_LOGGED.add("w64 bot"); W55Safe.forget("w64 bot");
            check("vanish w64: logOut forgets the kept entry and the sighting", !W55Safe.LAST_SAVED.containsKey("w64 bot") && !W55Safe.VANISH_LOGGED.contains("w64 bot"));
            W55Safe.VANISH_LOGGED.add("w64 bot"); W55Safe.remember("w64 bot", snap);
            check("vanish w64: saved while active again -> the next vanish is a first sighting", W55Safe.LAST_SAVED.get("w64 bot") == snap && !W55Safe.VANISH_LOGGED.contains("w64 bot"));
            W55Safe.forget("w64 bot");
        }
        { // review: logOut twice on one object after nameClash renamed the first profile (old name check missed it: two OFFLINE profiles)
            java.util.Set<Object> seen = new java.util.HashSet<>(); Object bot = new Object(), back = new Object();
            check("logOutOnce: first logOut runs", !W55Safe.secondCall(seen, bot));
            check("logOutOnce: second logOut on the same object skipped (renamed profile too)", W55Safe.secondCall(seen, bot));
            check("logOutOnce: the bot back from its break (new object) logs out again", !W55Safe.secondCall(seen, back));
        }
        check("bankStall: idle near bank exempt", W55Safe.exempt(false, true, false, false, false));
        check("bankStall: mid-task near bank, not trying -> exempt", W55Safe.exempt(false, true, false, true, false));
        check("bankStall: mid-task trying near bank (Draynor fire line) -> rescued", !W55Safe.exempt(false, true, false, true, true));
        check("bankStall: GE stays exempt", W55Safe.exempt(true, true, false, true, true));
        check("bankStall: hangout stays exempt", W55Safe.exempt(false, true, true, true, true));
        check("bankStall: nowhere -> not exempt", !W55Safe.exempt(false, false, false, false, false));

        // ---- G10 rescue-trip (pure)
        check("trip: first stall, open dest -> paid trip", W55Safe.tripAllowed(0, true, false, false));
        check("trip: second stall -> free bank rescue", !W55Safe.tripAllowed(1, true, false, false));
        check("trip: gated dest -> refused", !W55Safe.tripAllowed(0, false, false, false));
        check("trip: Wilderness dest -> refused", !W55Safe.tripAllowed(0, true, true, false));
        check("trip: boss dest -> refused", !W55Safe.tripAllowed(0, true, false, true));
        { // wallet model: a stuck trip retried 5 times pays once with the flag (old: every window)
            long fare = 130, wallet = 1000, oldPaid = 0, newPaid = 0; int stall = 0;
            for (int w = 0; w < 5; w++) { oldPaid += fare; if (W55Safe.tripAllowed(stall, true, false, false)) { newPaid += fare; stall++; } }
            eq("trip: old rule paid 5 fares", oldPaid, 5 * fare);
            eq("trip: new rule paid 1 fare", newPaid, fare);
            check("trip: wallet left " + (wallet - newPaid), wallet - newPaid == 870);
        }

        // ---- G9 door hop / G17b stale index (pure)
        check("nav: plain hop within 2 skipped", W55Safe.skipHop(1.5, false));
        check("nav: door hop within 2 kept", !W55Safe.skipHop(1.0, true));
        check("nav: hop 3 away kept", !W55Safe.skipHop(3, false));
        check("routeIdx: index 6 on a 2-hop route is stale", W55Safe.staleIdx(6, 2));
        check("routeIdx: index == size is stale", W55Safe.staleIdx(2, 2));
        check("routeIdx: index 1 on 2 hops fine", !W55Safe.staleIdx(1, 2));

        // ---- G12a ::ask rate
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true));
        try {
            long t0 = 1_000_000L;
            check("ask: first ask passes", !W55Safe.askThrottled("Spammer", t0));
            check("ask: 1 s later throttled", W55Safe.askThrottled("spammer", t0 + 1_000));
            check("ask: other player not throttled", !W55Safe.askThrottled("Other", t0 + 1_000));
            check("ask: 5 s later passes", !W55Safe.askThrottled("Spammer", t0 + 5_000));
        } finally { System.setOut(out); }

        // ---- G14a refining edit (pure)
        check("refine: coins up (>0) declines", W55Safe.declineEdit(500));
        check("refine: refining accept (-1) declines", W55Safe.declineEdit(-1));
        check("refine: nothing offered keeps sig", !W55Safe.declineEdit(0));

        // ---- G14b travelling trader: pack then stash (Ledger.supply per haul stack, pack cleared). Items: bank + pack + Exchange.
        {
            int[][] stock = {{440, 50}, {453, 30}, {1511, 20}}; // ore, coal, logs; the pack takes only 2 stacks
            Map<Integer, Integer> price = new HashMap<>(); price.put(440, 25); price.put(453, 45); price.put(1511, 4);
            // old loop (flags off): the refused stack goes back to the bank but stays in the haul -> priced and supplied
            long[] o = run(stock, price, false); // {before, after, priceTotal}
            eq("trader old: duplicated items = refused stack (20 logs)", o[1] - o[0], 20);
            eq("trader old: price includes the refused stack", o[2], 50 * 25 + 30 * 45 + 20 * 4);
            long[] n = run(stock, price, true);
            eq("trader new: bank + pack + Exchange conserved", n[1] - n[0], 0);
            eq("trader new: price only what was packed", n[2], 50 * 25 + 30 * 45);
        }

        // ---- source shape: each hook names its flag and the old statement is still there
        String tt = read(dir, "TradeTalk.java"), sa = read(dir, "SmartAdventurers.java"), wd = read(dir, "Watchdog.java"), nw = read(dir, "NavWalker.java"),
                og = read(dir, "OffGround.java"), rm = read(dir, "RouteMap.java"), cp = read(dir, "Companions.java"), qr = read(dir, "QuestRunner.java"),
                qp = read(dir, "QuestPiratesTreasure.java"), pt = read(dir, "PlayerTrades.java"), tr = read(dir, "TravellingTraders.java");
        eq("hooks: TradeTalk W55Safe.BLESS", count(tt, "W55Safe.BLESS"), 4); // refusal + failed walk, and the G6 follow-up fare pay + stone-gone refund
        check("hooks: TradeTalk old BLESSED.remove kept in else", tt.contains("else BLESSED.remove(speaker.getUsername().toLowerCase(Locale.ROOT));"));
        eq("hooks: SmartAdventurers VANISH_KEEP", count(sa, "W55Safe.VANISH_KEEP"), 3); // w64: + the logOut forget
        check("hooks: logOut forgets the kept entry right after BRAINS.remove", sa.replace("\r", "").contains("        BRAINS.remove(key);\n        if (W55Safe.VANISH_KEEP) W55Safe.forget(key);"));
        eq("hooks: SmartAdventurers LOGOUT_ONCE", count(sa, "W55Safe.LOGOUT_ONCE"), 1);
        eq("hooks: Watchdog BANK_STALL", count(wd, "W55Safe.BANK_STALL"), 1);
        check("hooks: Watchdog old normalPlace in the off branch", wd.contains(": normalPlace(p, at))) { s.since = now; continue; }"));
        eq("hooks: Watchdog RESCUE_TRIP", count(wd, "W55Safe.RESCUE_TRIP"), 2);
        eq("hooks: NavWalker NAV_DOOR", count(nw, "W55Safe.NAV_DOOR"), 2);
        eq("hooks: OffGround OFF_GROUND", count(og, "W55Safe.OFF_GROUND"), 1);
        eq("hooks: RouteMap ROUTE_IDX", count(rm, "W55Safe.ROUTE_IDX"), 1);
        eq("hooks: Companions ASK_RATE", count(cp, "W55Safe.ASK_RATE"), 1);
        eq("hooks: Companions PARTNER", count(cp, "W55Safe.PARTNER"), 1);
        eq("hooks: QuestRunner QUEST_COINS", count(qr, "W55Safe.QUEST_COINS"), 1);
        eq("hooks: QuestPiratesTreasure QUEST_COINS", count(qp, "W55Safe.QUEST_COINS"), 1);
        eq("hooks: PlayerTrades REFINE_EDIT", count(pt, "W55Safe.REFINE_EDIT"), 1);
        check("hooks: PlayerTrades old s.offered > 0 in the off branch", pt.contains(": s.offered > 0) {"));
        eq("hooks: TravellingTraders TRADER_PACK", count(tr, "W55Safe.TRADER_PACK"), 2);

        System.out.println("[TestW55Safe] RESULT " + (fail == 0 ? "PASS" : "FAIL") + " pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }

    /** One pack-and-stash: returns {items before, items after (bank + pack + Exchange), haul price}. The pack holds 2 stacks. */
    static long[] run(int[][] stock, Map<Integer, Integer> price, boolean fixed) {
        Map<Integer, Integer> bank = new LinkedHashMap<>(), pack = new LinkedHashMap<>(), exchange = new HashMap<>(), haul = new LinkedHashMap<>();
        for (int[] s : stock) bank.put(s[0], s[1]);
        long before = total(bank) + total(pack) + total(exchange);
        for (int[] s : stock) { bank.remove(s[0]); haul.merge(s[0], s[1], Integer::sum); } // packFromBank: out of the bank into the haul
        int pr;
        java.util.function.BiPredicate<Integer, Integer> toPack = (id, n) -> { if (pack.size() >= 2) return false; pack.merge(id, n, Integer::sum); return true; };
        java.util.function.BiConsumer<Integer, Integer> toBank = (id, n) -> bank.merge(id, n, Integer::sum);
        if (fixed) {
            System.setOut(new PrintStream(new ByteArrayOutputStream(), true));
            try { pr = W55Safe.packHaul(haul, toPack, toBank, price::get); } finally { System.setOut(ORIG); }
        } else { // TravellingTraders.packFromBank as it is (flags off)
            pr = 0; for (Map.Entry<Integer, Integer> h : haul.entrySet()) pr += price.get(h.getKey()) * h.getValue();
            for (Map.Entry<Integer, Integer> h : haul.entrySet()) if (!toPack.test(h.getKey(), h.getValue())) toBank.accept(h.getKey(), h.getValue());
        }
        for (Map.Entry<Integer, Integer> h : haul.entrySet()) exchange.merge(h.getKey(), h.getValue(), Integer::sum); // stash: Ledger.supply each haul stack
        pack.clear(); // and the pack is cleared
        return new long[]{before, total(bank) + total(pack) + total(exchange), pr};
    }
    static long total(Map<Integer, Integer> m) { long t = 0; for (int v : m.values()) t += v; return t; }
}
