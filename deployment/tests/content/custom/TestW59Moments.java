package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.io.File;
import core.game.node.entity.player.Player;
import java.util.*;
import java.util.regex.Pattern;

/**
 * w59-moments-b (the test notes): -Dbots.friendsPm and -Dbots.party.drop, both default off. Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW59Moments <addons-src>/content/custom
 * Bare: flags off (startup returns, nothing counted, no other file names W59Moments). With -Dbots.friendsPm=true and/or
 * -Dbots.party.drop=true: the pure rules (status changes, reply delay, planner caps, drop split, money model) are executed;
 * the packet tap and the world pulses need a running world and are checked from the source.
 */
public final class TestW59Moments {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW59Moments] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    static final int[] IDS = {2309, 379, 556, 554, 2351, 1917, 999};
    static final int[] UNITS = {50, 250, 6, 5, 300, 20, 5000};
    static final boolean[] STACK = {false, false, true, true, false, false, false};

    static Player fakePlayer(String name) throws Exception { // as TestFarmSave: no server, no session
        java.lang.reflect.Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe"); f.setAccessible(true);
        Object u = f.get(null);
        Player p = (Player) u.getClass().getMethod("allocateInstance", Class.class).invoke(u, Player.class);
        for (Class<?> c = p.getClass(); c != null; c = c.getSuperclass()) { try { java.lang.reflect.Field n = c.getDeclaredField("name"); n.setAccessible(true); n.set(p, name); break; } catch (NoSuchFieldException ignored) { } }
        Object det = u.getClass().getMethod("allocateInstance", Class.class).invoke(u, core.game.node.entity.player.info.PlayerDetails.class); // no session, as TestFarmSave
        for (Class<?> c = p.getClass(); c != null; c = c.getSuperclass()) { try { java.lang.reflect.Field n = c.getDeclaredField("details"); n.setAccessible(true); n.set(p, det); break; } catch (NoSuchFieldException ignored) { } }
        return p;
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        boolean on = W59Moments.ANY;

        // --- flags
        check("flags read from bots.friendsPm / bots.party.drop", W59Moments.FRIENDS_PM == Boolean.getBoolean("bots.friendsPm") && W59Moments.PARTY == Boolean.getBoolean("bots.party.drop"));
        if (!on) {
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream(); java.io.PrintStream was = System.out;
            System.setOut(new java.io.PrintStream(buf));
            try { new W59Moments().startup(); } finally { System.setOut(was); }
            check("flags off: startup prints nothing and starts nothing (no world touched)", buf.size() == 0 && !W59Moments.pmTapped);
            check("flags off: no counters, no party gp", W59Moments.pmIn + W59Moments.pmOut + W59Moments.pmReply + W59Moments.parties + W59Moments.statusOn == 0 && W59Moments.partyGp == 0 && W59Moments.spentToday == 0);
            check("flags off: hour line says flags=--", W59Moments.hourLine().endsWith("flags=--"));
        } else {
            check("flag on: hour line names the flags", W59Moments.hourLine().contains("flags=" + (W59Moments.FRIENDS_PM ? "P" : "-") + (W59Moments.PARTY ? "D" : "-")));
        }

        // --- friendsPm pure rules
        check("norm: case, underscores, spaces", W59Moments.norm("Bob_The_Bot").equals("bob the bot") && W59Moments.norm(" Zezima ").equals("zezima") && W59Moments.norm(null).isEmpty());
        check("status: first sight online -> packet on", W59Moments.statusChange(null, true) == Boolean.TRUE);
        check("status: first sight offline -> no packet (engine sent offline)", W59Moments.statusChange(null, false) == null);
        check("status: online -> logOut -> off", W59Moments.statusChange(true, false) == Boolean.FALSE);
        check("status: off -> comeBack -> on", W59Moments.statusChange(false, true) == Boolean.TRUE);
        check("status: unchanged -> no packet", W59Moments.statusChange(true, true) == null && W59Moments.statusChange(false, false) == null);
        Random r = new Random(7); int lo = 99, hi = 0;
        for (int i = 0; i < 2000; i++) { int t = W59Moments.replyTicks(r); lo = Math.min(lo, t); hi = Math.max(hi, t); }
        check("reply delay 2-8 s (4..14 ticks), lo=" + lo + " hi=" + hi, lo >= 4 && hi <= 14 && hi * 600 >= 7400 && lo * 600 <= 2400);
        check("reply keeps two lines at most", W59Moments.replyLines(Arrays.asList("a", "b", "c"), r).equals(Arrays.asList("a", "b")));
        int empty = 0, one = 0;
        for (int i = 0; i < 400; i++) { List<String> l = W59Moments.replyLines(null, r); if (l.isEmpty()) empty++; else if (l.size() == 1) one++; }
        check("no answer: silent or one short line, about half each (" + empty + "/" + one + ")", empty + one == 400 && empty > 140 && one > 140);

        // --- party: budget and room
        check("budget default 20,000", W59Moments.budget(null, false) == 20_000 && W59Moments.budget("", true) == 20_000);
        check("budget below default honoured live", W59Moments.budget("5000", false) == 5000);
        check("budget above default refused live, honoured on a farm", W59Moments.budget("90000", false) == 20_000 && W59Moments.budget("90_000", true) == 90_000);
        check("budget junk / negative -> default", W59Moments.budget("lots", true) == 20_000 && W59Moments.budget("-5", true) == 20_000);
        check("room bounds hold the balloon area (3045+-8, 3378+-6) and the Spectacle floor", W59Moments.inRoom(3037, 3372, 0) && W59Moments.inRoom(3053, 3384, 0) && W59Moments.inRoom(3045, 3378, 0)
                && !W59Moments.inRoom(3045, 3378, 1) && !W59Moments.inRoom(3035, 3378, 0) && !W59Moments.inRoom(3045, 3387, 0));
        check("cap: 10% of purse within the day's budget; 0 under 50k", W59Moments.cap(49_999, 20_000) == 0 && W59Moments.cap(50_000, 20_000) == 5_000 && W59Moments.cap(1_000_000, 20_000) == 20_000 && W59Moments.cap(1_000_000, 3_000) == 3_000 && W59Moments.cap(1_000_000, -10) == 0);

        // --- party planner over many draws
        boolean capsOk = true, kindsOk = true, qtyOk = true, unitOk = true, stockOk = true; int plans = 0, nonEmpty = 0;
        for (int i = 0; i < 3000; i++) {
            long purse = 40_000 + r.nextInt(2_000_000); long left = r.nextInt(25_000);
            int[] stocks = new int[IDS.length]; for (int k = 0; k < stocks.length; k++) stocks[k] = r.nextInt(4) == 0 ? r.nextInt(12) : 10 + r.nextInt(500);
            List<int[]> p = W59Moments.plan(purse, left, IDS, UNITS, stocks, STACK, r); plans++;
            if (!p.isEmpty()) nonEmpty++;
            if (W59Moments.cost(p) > W59Moments.cap(purse, left)) capsOk = false;
            if (p.size() > 3) kindsOk = false;
            for (int[] row : p) {
                int k = idx(row[0]);
                if (row[1] < 5 || row[1] > 40 || (!STACK[k] && row[1] > 15)) qtyOk = false;
                if (row[2] > W59Moments.MAX_UNIT || row[2] != UNITS[k]) unitOk = false;
                if (row[1] > stocks[k] || stocks[k] < 10) stockOk = false;
            }
        }
        check("planner: cost <= min(budget left, 10% purse) in " + plans + " plans (" + nonEmpty + " non-empty)", capsOk && nonEmpty > 1000);
        check("planner: at most 3 kinds", kindsOk);
        check("planner: 5-40 units a kind, 15 at most of a non-stackable", qtyOk);
        check("planner: unit <= 400 gp (the 5,000 gp item never picked), at the guide unit", unitOk);
        check("planner: only stocked kinds (>= 10), never more than the stock", stockOk);
        check("planner: under 50k purse -> nothing", W59Moments.plan(49_000, 20_000, IDS, UNITS, new int[]{999, 999, 999, 999, 999, 999, 999}, STACK, r).isEmpty());
        check("planner: no budget left -> nothing", W59Moments.plan(5_000_000, 0, IDS, UNITS, new int[]{999, 999, 999, 999, 999, 999, 999}, STACK, r).isEmpty());

        // --- drops and spread
        List<int[]> fl = W59Moments.drops(new int[][]{{556, 37}, {2309, 12}}, new boolean[]{true, false});
        int runes = 0, bread = 0, maxPile = 0; for (int[] g : fl) { if (g[0] == 556) { runes += g[1]; maxPile = Math.max(maxPile, g[1]); } else { bread += g[1]; if (g[1] != 1) maxPile = 99; } }
        check("drops: every unit lands (37 runes in piles <= 5, 12 bread one at a time)", runes == 37 && bread == 12 && maxPile == 5 && fl.size() == 8 + 12);
        boolean spreadOk = true;
        for (int total = 0; total < 80; total++) for (int d = 17; d <= 33; d++) { int[] per = W59Moments.spread(total, d); int s = 0, mx = 0, mn = 99; for (int x : per) { s += x; mx = Math.max(mx, x); mn = Math.min(mn, x); } if (s != total || per.length != d || mx - mn > 1) spreadOk = false; }
        check("spread: 17-33 ticks (10-20 s), all items, even", spreadOk);

        // --- money: conservation of the path (model of Ledger.consume: buyer pays, suppliers credited, stock taken)
        boolean conserved = true; long dropped = 0;
        for (int i = 0; i < 2000; i++) {
            long purse = 50_000 + r.nextInt(1_000_000), sup = r.nextInt(100_000);
            int[] stocks = new int[IDS.length]; for (int k = 0; k < stocks.length; k++) stocks[k] = 10 + r.nextInt(300);
            long stockVal = 0; for (int k = 0; k < IDS.length; k++) stockVal += (long) stocks[k] * UNITS[k];
            List<int[]> p = W59Moments.plan(purse, 20_000, IDS, UNITS, stocks, STACK, r);
            int[] rowStock = new int[p.size()]; for (int k = 0; k < p.size(); k++) rowStock[k] = stocks[idx(p.get(k)[0])];
            long[] after = W59Moments.settle(purse, sup, stockVal, p, rowStock);
            long value = W59Moments.cost(p); dropped += value;
            if (purse + sup + stockVal != after[0] + after[1] + after[2] + value) conserved = false;
            if (purse - after[0] != value || after[1] - sup != value || after[0] < 0) conserved = false; // coins only move bot -> suppliers, none minted
            if (value > purse / 10) conserved = false;
        }
        check("money: wallets + Exchange stock value before == after + dropped value (2000 parties, " + dropped + " gp dropped)", conserved && dropped > 0);

        // --- review: executed checks (the day file line, and the packet tap on the real engine map with a fake inner packet)
        check("review: day line parses (day spent done)", Arrays.equals(W59Moments.parseDay("2026-11-27 12345 done"), new String[]{"2026-11-27", "12345", "done"})
                && Arrays.equals(W59Moments.parseDay("2026-11-27 0\n"), new String[]{"2026-11-27", "0", ""}));
        check("review: bad day lines ignored", W59Moments.parseDay(null) == null && W59Moments.parseDay("") == null && W59Moments.parseDay("2026-11-27 -5") == null && W59Moments.parseDay("2026-11-27 lots") == null && W59Moments.parseDay("x 5") == null);
        {
            @SuppressWarnings({"unchecked", "rawtypes"}) java.util.Map<Class<?>, Object> map = (java.util.Map) core.net.packet.PacketRepository.OUTGOING_PACKETS;
            Object was = map.get(core.net.packet.out.CommunicationMessage.class);
            final int[] sent = {0};
            try {
                map.put(core.net.packet.out.CommunicationMessage.class, new core.net.packet.OutgoingPacket<core.net.packet.context.MessageContext>() { @Override public void send(core.net.packet.context.MessageContext c) { sent[0]++; } });
                W59Moments.tapPm();
                Object w59 = map.get(core.net.packet.out.CommunicationMessage.class);
                // a second wrapper on top, as W49Chat.tapClan installs when both flags are on (either order chains the same way)
                final core.net.packet.OutgoingPacket inner2 = (core.net.packet.OutgoingPacket) w59;
                map.put(core.net.packet.out.CommunicationMessage.class, new core.net.packet.OutgoingPacket<core.net.packet.context.MessageContext>() { @Override @SuppressWarnings("unchecked") public void send(core.net.packet.context.MessageContext c) { inner2.send(c); } });
                @SuppressWarnings("unchecked") core.net.packet.OutgoingPacket<core.net.packet.context.MessageContext> top = (core.net.packet.OutgoingPacket<core.net.packet.context.MessageContext>) map.get(core.net.packet.out.CommunicationMessage.class);
                int q0 = W59Moments.PM_IN.size();
                top.send(null); // a null context: heard() returns, the inner still sends
                top.send(new core.net.packet.context.MessageContext(null, "someone", 0, core.net.packet.context.MessageContext.SEND_MESSAGE, "private words")); // no player: ignored
                top.send(new core.net.packet.context.MessageContext(null, "someone", 0, core.net.packet.context.MessageContext.CLAN_MESSAGE, "clan words"));
                check("review: tap installs a wrapper and every send reaches the inner packet exactly once (3 sends, 2 wrappers)", w59 != null && W59Moments.pmTapped && sent[0] == 3);
                check("review: nothing queued from contexts without a real sender", W59Moments.PM_IN.size() == q0);
            } catch (Throwable t) {
                check("review: packet tap executed (" + t + ")", false);
            } finally {
                if (was != null) map.put(core.net.packet.out.CommunicationMessage.class, was); else map.remove(core.net.packet.out.CommunicationMessage.class);
                W59Moments.pmTapped = false; W59Moments.PM_IN.clear();
            }
        }

        // --- wiring from the source
        String w = read(dir, "W59Moments.java");
        check("party buys through Ledger.consume(bot, ...), never Wallet.give / supply / coins item", count(w, "Ledger.consume(bot,") == 1 && !w.contains("Wallet.give") && !w.contains("Wallet.restore") && !w.contains("Ledger.supply") && !w.contains("new Item(995"));
        check("startup returns before anything with both flags off", w.contains("if (!ANY) return; // all off"));
        check("budget: Seed only read with the party flag on", w.contains("if (PARTY) budget = budget(System.getProperty(\"bots.party.drop.budget\"), Seed.ALLOWED);"));
        check("hour timer only with a flag on", w.contains("if (ANY) { // the hour line only with a lane flag on"));
        check("PM: the CommunicationMessage packet is wrapped, the inner one still sends", w.contains("PacketRepository.OUTGOING_PACKETS.put(CommunicationMessage.class") && w.contains("inner.send(ctx);"));
        check("PM: no engine name index change (bots stay out of playerNames)", !w.contains("addPlayer") && !w.contains("playerNames"));
        { // follow-up (privacy): a PM answer keeps nothing from the PM text in bot memory; public chat still does (pinned)
            Player h = fakePlayer("Pm_human_w59");
            String k = h.getUsername().toLowerCase(java.util.Locale.ROOT); // the engine formats the name ("pm human w59")
            BotChat.Memory.MET.remove(k);
            java.io.PrintStream out0 = System.out; java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            System.setOut(new java.io.PrintStream(buf, true));
            List<String> got;
            int dropped0 = W59Moments.pmTopicDropped;
            try { got = W59Moments.pmAnswer("Pm_human_w59", "Bot", () -> { BotChat.Memory.topic(h, "the secret stash"); BotChat.Memory.topic(h, "a good price for dragon bones"); return Arrays.asList("Try the bank."); }); }
            finally { System.setOut(out0); }
            check("PM memory: reply still returned", got != null && got.size() == 1);
            check("PM memory: no Met entry created or changed after a PM", !BotChat.Memory.MET.containsKey(k));
            check("PM memory: dropped counted (" + (W59Moments.pmTopicDropped - dropped0) + ") and logged once", W59Moments.pmTopicDropped - dropped0 == 2 && buf.toString().contains("[W59] pm Pm_human_w59 -> Bot: topic not kept"));
            check("PM memory: guard cleared after the answer", !BotChat.Memory.noTopic);
            boolean threw = false;
            try { W59Moments.pmAnswer("x", "y", () -> { throw new RuntimeException("boom"); }); } catch (RuntimeException e) { threw = true; }
            check("PM memory: guard cleared even when the answer throws", threw && !BotChat.Memory.noTopic);
            BotChat.Memory.topic(h, "the bank"); // public chat / ::ask path: unchanged behaviour
            BotChat.Memory.Met m = BotChat.Memory.MET.get(k);
            check("PM memory: outside a PM the topic is still kept (old behaviour)", m != null && "the bank".equals(m.lastTopic));
            BotChat.Memory.MET.remove(k);
            check("hook: W59 PM reply runs through pmAnswer", w.contains("ans = pmAnswer(fh.getUsername(), fb.getUsername(), () -> BotChat.Brain.answer(fb, BotChat.Persona.of(fb), fh, txt, true));"));
            String bc = read(dir, "BotChat.java");
            check("hook: Memory.topic returns first when noTopic", bc.contains("static void topic(Player p, String what) {" + "\n" + "            if (noTopic) { noTopicDropped++; return; }"));
        }
        check("log tags present", w.contains("\"[W59] pm \"") && w.contains("\"[W59] pm reply \"") && w.contains("\"[W59] dropParty \" + bot.getUsername() + \" \" + n + \" items worth \"") && w.contains("\"[W59] hour: pmIn="));
        int others = 0;
        for (File f : Objects.requireNonNull(new File(dir).listFiles())) if (f.getName().endsWith(".java") && !f.getName().equals("W59Moments.java") && read(dir, f.getName()).contains("W59Moments")) others++;
        check("no hook line in any other source file (flags-off identity)", others == 0);

        System.out.println("[TestW59Moments] " + pass + " passed, " + fail + " failed (flags " + (on ? "on" : "off") + ")");
        if (fail > 0) { System.out.println("FAIL"); System.exit(1); }
    }

    static int idx(int id) { for (int k = 0; k < IDS.length; k++) if (IDS[k] == id) return k; return -1; }
}
