package content.custom;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.*;

/**
 * w49-realism-chat (the test notes). Plain java, no world; executes W49Chat's rules:
 *   java -cp "<build>;server.jar" content.custom.TestW49Chat
 * Run bare (all five flags off) and once per flag: -Dbots.chat.humanTiming=true, -Dbots.chat.inWorld=true,
 * -Dbots.deals.quietCallout=true, -Dbots.clanChat=true, -Dbots.emoteReact=true.
 */
public final class TestW49Chat {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW49Chat] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }

    /** Runs r with System.out captured; returns what it printed. */
    static String capture(Runnable r) {
        PrintStream old = System.out; ByteArrayOutputStream b = new ByteArrayOutputStream();
        System.setOut(new PrintStream(b, true));
        try { r.run(); } finally { System.setOut(old); }
        return b.toString();
    }
    static boolean digits(String s) { for (char c : s.toCharArray()) if (Character.isDigit(c)) return true; return false; }

    /** A fake Exchange ledger: coins credited per supply call at a fixed guide price. */
    static final class Ledger { long coins; int supplies; void supply(int id, int n, Map<Integer, Integer> price) { coins += (long) price.get(id) * n; supplies++; } }

    /**
     * The haul path as Deals.arrive + AfkTasks + Deals.expire run it for a haul nobody buys:
     * "callout" -> held 60 s -> expire -> Ledger.supply(seller, id, n); "supply" -> AfkTasks' Ledger.supply(p, id, n) at once.
     * Returns {coins, supplies, callouts, waitMs}.
     */
    static long[] haul(boolean quiet, int[][] hauls, boolean[] aud, Map<Integer, Integer> price) {
        Ledger l = new Ledger(); long callouts = 0, wait = 0;
        for (int i = 0; i < hauls.length; i++) {
            String route = W49Chat.route(quiet, aud[i]);
            if ("callout".equals(route)) { callouts++; wait += Deals.WINDOW_MS; l.supply(hauls[i][0], hauls[i][1], price); } // unanswered: expire supplies it
            else l.supply(hauls[i][0], hauls[i][1], price);
        }
        return new long[]{l.coins, l.supplies, callouts, wait};
    }

    public static void main(String[] args) {
        boolean t = Boolean.getBoolean("bots.chat.humanTiming"), iw = Boolean.getBoolean("bots.chat.inWorld"), q = Boolean.getBoolean("bots.deals.quietCallout"),
                c = Boolean.getBoolean("bots.clanChat"), e = Boolean.getBoolean("bots.emoteReact");
        System.out.println("[TestW49Chat] flags: humanTiming=" + t + " inWorld=" + iw + " quietCallout=" + q + " clanChat=" + c + " emoteReact=" + e);

        // ---------------------------------------------------------------- flags
        check("F1 each constant follows its own property, default off", W49Chat.TIMING == t && W49Chat.IN_WORLD == iw && W49Chat.QUIET == q && W49Chat.CLAN == c && W49Chat.EMOTE == e
                && W49Chat.ANY == (t || iw || q || c || e));
        String startOut = capture(() -> { if (!W49Chat.ANY) new W49Chat().startup(); }); // off: startup must return before touching the world
        check("F2 all off: startup prints nothing and submits nothing", W49Chat.ANY || startOut.isEmpty());

        // ---------------------------------------------------------------- flags-off identity of the hook functions
        String shark = "A shark once bit a bot. The bot didn't notice. Unsettling.";
        String offOut = capture(() -> {
            String a = W49Chat.inWorld(shark, false);
            check("I1 off: inWorld returns the very same line object", a == shark);
            check("I2 off: an unrelated line too", W49Chat.inWorld("Hello", false) == "Hello" || "Hello".equals(W49Chat.inWorld("Hello", false)));
            check("I3 off: route is always callout (Deals unchanged)", "callout".equals(W49Chat.route(false, false)) && "callout".equals(W49Chat.route(false, true)));
        });
        check("I4 off calls print no [W49] line", !offOut.contains("[W49]"));
        // the flag-guarded runtime calls: flags off -> no W49 lines (the hooks are 'if (W49Chat.X)' lines, so they never run)
        String guarded = capture(() -> { if (W49Chat.IN_WORLD) W49Chat.inWorld(shark, true); });
        check("I5 inWorld hook logs [W49] inWorld only with the flag on", guarded.contains("[W49] inWorld") == iw);

        // ---------------------------------------------------------------- 1. humanTiming
        Random r = new Random(49);
        int lo = 99, hi = 0; for (int i = 0; i < 20_000; i++) { int k = W49Chat.greetTicks(r); lo = Math.min(lo, k); hi = Math.max(hi, k); }
        check("T1 greet delay 4-6 ticks (2.4-3.6 s), inside the 2-4 s ask: " + lo + "-" + hi, lo == 4 && hi == 6);
        boolean qn = true, ln = true, gzShape = true;
        for (int i = 0; i < 2_000; i++) {
            String a = W49Chat.questLine("bob", r), b = W49Chat.levelLine("bob", r);
            if (digits(a) || a.contains("qp")) qn = false;
            if (digits(b) || b.toLowerCase(Locale.ROOT).contains("level ") && !b.equals("grats on the level")) ln = false;
            if (b.length() > 24) gzShape = false;
        }
        check("T2 quest gz never carries a number or 'qp'", qn);
        check("T3 level gz never carries a level number or skill", ln && gzShape);
        Random s1 = new Random(7), s2 = new Random(7); W49Chat.greetTicks(s1); s2.nextInt(2001);
        check("T4 greetTicks draws exactly one int from the Random it is given (never Scenes.RNG)", s1.nextLong() == s2.nextLong());

        // ---------------------------------------------------------------- 2. inWorld
        String on1 = capture(() -> {
            String a = W49Chat.inWorld(shark, true);
            check("W1 shark line keeps its joke without 'bot': " + a, !a.toLowerCase(Locale.ROOT).contains("bot") && a.startsWith("A shark once bit ") && a.endsWith("Unsettling."));
            String flav = "Oi. " + shark + " Mark my words.";
            String b = W49Chat.inWorld(flav, true);
            check("W2 a persona-flavoured copy is swapped too", b.startsWith("Oi. ") && b.endsWith(" Mark my words.") && !b.contains("bit a bot"));
            String u = W49Chat.inWorld("Hmm, that's beyond me. Try the website, it knows everything.", true);
            check("W3 website shrug becomes an in-world pointer: " + u, !u.contains("website") && u.startsWith("Hmm, that's beyond me. ") && java.util.Arrays.asList(W49Chat.SWAPS[1]).indexOf(u.substring(23)) >= 1);
            check("W4 the honest answer lines are untouched", W49Chat.inWorld("Yeah, I'm a bot. Most of us are.", true).equals("Yeah, I'm a bot. Most of us are."));
        });
        check("W5 each swap logs [W49] inWorld only under the live flag", on1.contains("[W49] inWorld") == iw);
        // w70: the pools, the no-repeat pick and the log line
        boolean pools = true;
        for (String[] s : W49Chat.SWAPS) {
            pools &= s.length - 1 >= 4 && s.length - 1 <= 6 && new java.util.HashSet<>(java.util.Arrays.asList(s)).size() == s.length;
            for (int i = 1; i < s.length; i++) { String l = s[i].toLowerCase(Locale.ROOT); pools &= s[i].length() <= 80 && !l.contains("bot") && !l.contains("website") && !l.contains("wiki") && !l.contains("http") && !l.contains("lol") && s[i].chars().allMatch(ch -> ch >= 32 && ch < 127); }
        }
        check("W6 each swap row has a pool of 4-6 distinct plain in-world lines", pools);
        Random pr = new Random(7); boolean na = true; int[] seen = new int[5];
        for (int it = 0; it < 2000; it++) {
            int own = it % 6 - 1, any = (it / 6) % 6 - 1, k = W49Chat.nextAlt(5, own, any, pr);
            na &= k >= 0 && k < 5 && k != own && k != any; seen[k]++;
        }
        for (int cnt : seen) na &= cnt > 0;
        check("W7 nextAlt: in range, never the speaker's last nor the last heard, every line reachable; tiny pools still answer",
                na && W49Chat.nextAlt(1, 0, 0, pr) == 0 && W49Chat.nextAlt(2, 0, 1, pr) == 1 && W49Chat.nextAlt(2, 1, 1, pr) == 0 && W49Chat.nextAlt(3, -1, -1, pr) < 3);
        String web = "Hmm, that's beyond me. Try the website, it knows everything.";
        Object botA = new Object(), botB = new Object(); boolean rep = true; String prevA = null, prevAny = null; java.util.Set<String> said = new java.util.HashSet<>();
        String[] lastSaid = new String[1];
        String on2 = capture(() -> lastSaid[0] = W49Chat.inWorld(web, true, botA));
        prevA = prevAny = lastSaid[0]; said.add(prevA);
        for (int it = 0; it < 200; it++) {
            String b = W49Chat.inWorld(web, true, botB); rep &= !b.equals(prevAny); prevAny = b; said.add(b);
            String a = W49Chat.inWorld(web, true, botA); rep &= !a.equals(prevA) && !a.equals(prevAny); prevA = prevAny = a; said.add(a);
            if (it % 3 == 0) { String sh = W49Chat.inWorld(shark, true, botA); rep &= !sh.contains("bit a bot"); } // another row does not disturb this one
        }
        check("W8 a bot never repeats its last in-world line, nor the one just heard from another bot; " + said.size() + " wordings in 401 replies", rep && said.size() == W49Chat.SWAPS[1].length - 1);
        check("W9 the [W49] inWorld line prints the phrase said, not the meta key: " + on2.trim(),
                iw ? on2.contains("[W49] inWorld '" + lastSaid[0].substring(23) + "'") && !on2.contains("website") : on2.isEmpty());
        boolean onl = true; for (int h = 2; h < 40; h++) { String o = W49Chat.online(h, "Zed"); if (o.toLowerCase(Locale.ROOT).contains("real") || o.toLowerCase(Locale.ROOT).contains("bot") || digits(o)) onl = false; }
        check("W6 'who's online' for 2+ has no 'real adventurers', no count", onl);

        // ---------------------------------------------------------------- 3. quietCallout
        check("Q1 audience: player within 20", W49Chat.audience(20, Double.MAX_VALUE, Double.MAX_VALUE) && !W49Chat.audience(20.5, Double.MAX_VALUE, Double.MAX_VALUE));
        check("Q2 audience: eligible bot buyer within 25", W49Chat.audience(Double.MAX_VALUE, 25, Double.MAX_VALUE) && !W49Chat.audience(Double.MAX_VALUE, 25.5, Double.MAX_VALUE));
        check("Q3 audience: at the GE (20)", W49Chat.audience(Double.MAX_VALUE, Double.MAX_VALUE, 3) && !W49Chat.audience(Double.MAX_VALUE, Double.MAX_VALUE, 21));
        check("Q4 route: quiet + no audience = supply; audience = callout", "supply".equals(W49Chat.route(true, false)) && "callout".equals(W49Chat.route(true, true)));
        Map<Integer, Integer> price = new HashMap<>(); price.put(1511, 40); price.put(436, 55); price.put(317, 9); price.put(1519, 80);
        Random hr = new Random(1126); int N = 500; int[][] hauls = new int[N][]; boolean[] aud = new boolean[N]; int[] ids = {1511, 436, 317, 1519};
        for (int i = 0; i < N; i++) { hauls[i] = new int[]{ids[hr.nextInt(4)], 10 + hr.nextInt(18)}; aud[i] = hr.nextInt(16) == 0; }
        long[] off = haul(false, hauls, aud, price), onq = haul(true, hauls, aud, price);
        check("Q5 coin totals identical on and off for unanswered hauls: " + off[0] + " vs " + onq[0], off[0] == onq[0] && off[1] == onq[1]);
        check("Q6 quiet: only audience hauls call out, the rest skip the 60 s wait: callouts " + off[2] + " -> " + onq[2] + ", wait " + off[3] / 1000 + " s -> " + onq[3] / 1000 + " s",
                off[2] == N && onq[2] < N / 8 && onq[3] < off[3]);

        // ---------------------------------------------------------------- 4. clanChat
        check("C1 addressed: questions and hellos", W49Chat.addressed("where do i mine iron?") && W49Chat.addressed("hi all") && W49Chat.addressed("Hey"));
        check("C2 not addressed: small talk, empty, null", !W49Chat.addressed("lol") && !W49Chat.addressed("brb") && !W49Chat.addressed("  ") && !W49Chat.addressed(null) && !W49Chat.addressed("this is fine"));
        lo = 99; hi = 0; for (int i = 0; i < 20_000; i++) { int k = W49Chat.clanReplyTicks(r, 30); lo = Math.min(lo, k); hi = Math.max(hi, k); }
        check("C3 clan reply waits 5-10 s plus typing (30 chars = 1.2 s): " + lo + "-" + hi + " ticks", lo == 11 && hi == 19);
        long glo = Long.MAX_VALUE, ghi = 0; for (int i = 0; i < 5_000; i++) { long g = W49Chat.banterGapMs(r); glo = Math.min(glo, g); ghi = Math.max(ghi, g); }
        check("C4 bot-to-bot clan lines 15-25 min apart", glo == 15 * 60_000L && ghi == 25 * 60_000L);
        boolean noMeta = true; for (String[] p : W49Chat.BANTER) for (String l : p) if (l != null && (l.toLowerCase(Locale.ROOT).contains("bot") || l.contains("website"))) noMeta = false;
        check("C5 clan banter has no meta words", noMeta);
        String h = capture(() -> { W49Chat.heard(null); });
        check("C6 heard(null) is a no-op", h.isEmpty() && W49Chat.HEARD.isEmpty());

        // ---------------------------------------------------------------- 5. emoteReact
        check("E1 wave and bow are mirrored", (int) W49Chat.react(863, r)[0] == 863 && (int) W49Chat.react(858, r)[0] == 858);
        int danced = 0; for (int i = 0; i < 10_000; i++) if (W49Chat.react(866, r) != null) danced++;
        check("E2 dance back about half the time: " + danced, danced > 4_600 && danced < 5_400);
        Object[] cry = W49Chat.react(860, r), kiss = W49Chat.react(1368, r);
        check("E3 cry and blow-kiss get a short line, no emote", (int) cry[0] == -1 && cry[1] != null && ((String) cry[1]).length() <= 20 && (int) kiss[0] == -1 && kiss[1] != null);
        check("E4 other animations (cheer, eat, mining) get nothing", W49Chat.react(862, r) == null && W49Chat.react(829, r) == null && W49Chat.react(625, r) == null);
        check("E5 fresh: a new social emote only, not the same one still playing", W49Chat.fresh(863, -1) && W49Chat.fresh(863, null) && !W49Chat.fresh(863, 863) && !W49Chat.fresh(-1, 863) && !W49Chat.fresh(862, -1));
        check("E6 30 s per-bot cooldown", W49Chat.BOT_COOL_MS == 30_000 && W49Chat.cool(null, 5) && !W49Chat.cool(10_000L, 9_999) && W49Chat.cool(10_000L, 10_000));
        check("E7 reaction range is 5 tiles", W49Chat.RANGE == 5);

        // ---------------------------------------------------------------- the countable lines
        String f = capture(() -> { W49Chat.fire("clan reply", "a -> b"); W49Chat.fire("quietCallout skipped", "x"); W49Chat.fire("quietCallout skipped", "y"); });
        check("L1 fire prints '[W49] <tag> ...'", f.contains("[W49] clan reply a -> b") && f.contains("[W49] quietCallout skipped x"));
        String hl = W49Chat.hourLine(), hl2 = W49Chat.hourLine();
        check("L2 hour line counts and resets: " + hl, hl.startsWith("hour: ") && hl.contains("quietCallout_skipped=2") && hl.contains("clan_reply=1") && hl2.contains("quietCallout_skipped=0"));

        System.out.println("[TestW49Chat] " + (fail == 0 ? "ALL PASS" : "FAILED") + " pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 1);
    }
}
