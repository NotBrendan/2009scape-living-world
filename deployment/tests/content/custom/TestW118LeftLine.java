package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * w118 (-Dcoinwatch.leftLine, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW118LeftLine <addons-src>/content/custom
 * Counters only. The pure helpers (reason, line, ignoredLine, count, left, tail) are called; the SmartAdventurers wiring is read from the
 * source (the heartbeat and the w99 listener need a world). Run bare (flag off) and with -Dcoinwatch.leftLine=true.
 */
public final class TestW118LeftLine {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW118LeftLine] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String s = read(dir, "SmartAdventurers.java").replace("\r\n", "\n");
        boolean on = Boolean.getBoolean("coinwatch.leftLine");
        System.out.println("[TestW118LeftLine] flag: leftLine=" + on);

        check("F1 ON follows its property (default off)", W118LeftLine.ON == on);
        check("F2 counters start at 0", W118LeftLine.LEFT.get() == 0 && W118LeftLine.IGNORED.get() == 0);

        // ---------------------------------------------------------------- pure rule
        long now = 1_000_000L;
        check("R1 live brain, no w99 queue: cleared (the silent vanish)", "cleared".equals(W118LeftLine.reason(true, -1, now)));
        check("R2 brain gone from BRAINS: logout", "logout".equals(W118LeftLine.reason(false, -1, now)));
        check("R3 w99 queued 10 s ago: zeroHp (wins over logout: the recovery removes the brain)", "zeroHp".equals(W118LeftLine.reason(false, now - 10_000, now)));
        check("R4 w99 queued 61 s ago: not zeroHp (an old recovery)", "cleared".equals(W118LeftLine.reason(true, now - 61_000, now)));
        check("R5 window is 60 s", W118LeftLine.ZERO_WINDOW_MS == 60_000L);
        String ln = W118LeftLine.line("Mapne726", 121421, 0, 94, 2869, 3594, 0, "Mountain troll", false, "cleared", 1, "true");
        check("L1 line format", "[CoinWatch] left: Mapne726 coins=121421 lp=0/94 at 2869,3594,0 job=Mountain_troll death=false reason=cleared (1) inRepo=true".equals(ln));
        check("L4 fix1 inRepo after (n); the judge regex death=(true|false) reason= still matches", ln.endsWith(" (1) inRepo=true") && Pattern.compile("death=(true|false) reason=").matcher(ln).find());
        check("L2 spaced bot name kept, null job = '-'", W118LeftLine.line("Inavi Jones4", 5, 3, 10, 1, 2, 0, null, true, "logout", 2, "?").startsWith("[CoinWatch] left: Inavi Jones4 coins=5 lp=3/10 at 1,2,0 job=- death=true reason=logout"));
        check("L3 ignored line", "[Safe] zeroHpDeath Crustie720 ignored: lp=12 inBrains=true".equals(W118LeftLine.ignoredLine("Crustie720", 12, true)));
        int t1 = W118LeftLine.count("cleared"), t2 = W118LeftLine.count("logout"), t3 = W118LeftLine.count("zeroHp");
        check("C1 count totals and splits by reason", t1 == 1 && t2 == 2 && t3 == 3 && W118LeftLine.CLEARED.get() == 1 && W118LeftLine.LOGOUT.get() == 1 && W118LeftLine.ZERO.get() == 1);

        // ---------------------------------------------------------------- wiring (source)
        check("W1 heartbeat exit: one guarded call, still returns true", count(s, "if (!bot.isActive()) { if (W118LeftLine.ON) leftLine(bot, key, brain); return true; }") == 1);
        check("W2 the old heartbeat exit line is gone (no second path)", count(s, "if (!bot.isActive()) return true; // logged out or cleared: the heartbeat ends with it") == 0);
        int lb = s.indexOf("static void leftLine("), le = s.indexOf("static void zeroHpQueue(");
        String leftSrc = lb > 0 && le > lb ? s.substring(lb, le) : "";
        check("W3 fix1 #3: leftLine reads the per-object brain.zeroQueuedAt, not W99ZeroHp.LAST", leftSrc.contains("W118LeftLine.reason(BRAINS.get(key) == brain, brain.zeroQueuedAt, now)") && !leftSrc.contains("W99ZeroHp"));
        int q = s.indexOf("if (!W99ZeroHp.QUEUE.equals(d))"), zq = s.indexOf("brain.zeroQueuedAt = System.currentTimeMillis();");
        check("W3b fix1 #3: zeroQueuedAt set once, only past the QUEUE check; Brain field starts at -1", count(s, "brain.zeroQueuedAt = ") == 1 && q > 0 && zq > q && s.contains("volatile long zeroQueuedAt = -1;"));
        check("W3c fix1 #4: the ignored line prints only for a live brain, IGNORED counts all", s.contains("W118LeftLine.IGNORED.incrementAndGet(); if (BRAINS.get(key) == brain) System.out.println(W118LeftLine.ignoredLine("));
        check("W3d fix1 #5: the zeroHpQueue javadoc sits right above zeroHpQueue again", s.contains("changes no world state. */\n    static void zeroHpQueue(") && lb < le);
        check("W3e fix1: leftLine feeds GONE and prints inRepo", leftSrc.contains("W118LeftLine.left(key, coins, why);") && leftSrc.contains("W118LeftLine.count(why), inRepo)"));
        String cw = read(dir, "CoinWatch.java").replace("\r\n", "\n");
        check("W3f fix1: CoinWatch status line gets the tail once, guarded, right after the baseline pct (before '; hour')", count(cw, "if (W118LeftLine.ON) line.append(goneTail());") == 1
                && cw.indexOf("append(pct(baseline, cur)).append(\")\");\n            if (W118LeftLine.ON) line.append(goneTail());") > 0 && count(cw, "W118LeftLine.") == 4);
        check("W4 leftLine never throws (catch Throwable)", s.contains("catch (Throwable t) { System.out.println(\"[CoinWatch] left: \" + bot.getUsername() + \" (read failed: \""));
        check("W5 w99 IGNORE line guarded by W118LeftLine.ON, before the IGNORE return", s.indexOf("if (W118LeftLine.ON && W99ZeroHp.IGNORE.equals(d))") > 0
                && s.indexOf("if (W118LeftLine.ON && W99ZeroHp.IGNORE.equals(d))") < s.indexOf("if (W99ZeroHp.IGNORE.equals(d) || W99ZeroHp.INFLIGHT.equals(d)) return;"));
        check("W6 W118LeftLine referenced only in the 2 hooks + the helper (counters only; fix1: +left)", count(s, "W118LeftLine.") == 8);
        String w = read(dir, "W118LeftLine.java");
        check("W7 helper changes no world state (no Player/engine import, prints nothing itself)", !w.contains("import core.") && !w.contains("System.out"));

        // ---------------------------------------------------------------- fix1: gone / r3 tail on the CoinWatch total line
        Map<String, Long> live = new HashMap<>(), off = new HashMap<>(), g = W118LeftLine.GONE;
        check("G1 off: the tail builder returns \"\" (the total line unchanged)", "".equals(W118LeftLine.tail(false, g, live, off)));
        String empty = W118LeftLine.tail(true, g, live, off);
        check("G2 on, nothing gone: K=0 G=0 still printed, r3 all none", ", gone 0 bots 0 gp, r3=Mapne726:0:none,Critiode709:0:none,Hylkon718:0:none".equals(empty));
        Pattern total = Pattern.compile("^\\[CoinWatch\\] total (\\d+) gp, (\\d+) bots"), full = Pattern.compile("^\\[CoinWatch\\] total \\d+ gp, \\d+ bots, baseline -?\\d+ gp \\([^)]*\\), gone (\\d+) bots (\\d+) gp, r3=(\\w+:\\d+:(on|offline|gone|none),){2}\\w+:\\d+:(on|offline|gone|none)$");
        String base = "[CoinWatch] total 1500000 gp, 60 bots, baseline 1400000 gp (+7.1%)";
        java.util.regex.Matcher tm = total.matcher(base + empty);
        check("G3 on line keeps the TOTAL prefix regex and matches the spec form", tm.find() && "1500000".equals(tm.group(1)) && "60".equals(tm.group(2)) && full.matcher(base + empty).matches());
        W118LeftLine.left("Mapne726", 121421, "cleared"); W118LeftLine.left("critiode709", 50000, "zeroHp"); W118LeftLine.left("Somebody1", 777, "logout"); W118LeftLine.left("Other2", 3000, "cleared");
        check("G4 left(): cleared + zeroHp kept (lowercase keys), logout not", g.size() == 3 && g.get("mapne726") == 121421L && g.get("critiode709") == 50000L && !g.containsKey("somebody1"));
        String t = W118LeftLine.tail(true, g, live, off);
        check("G5 G = the sum of the open entries, r3 frozen gone values", t.equals(", gone 3 bots 174421 gp, r3=Mapne726:121421:gone,Critiode709:50000:gone,Hylkon718:0:none") && full.matcher(base + t).matches());
        live.put("mapne726", 130000L);
        t = W118LeftLine.tail(true, g, live, off);
        check("G6 comeBack (key active again) removes the entry; r3 reads the live wallet: on", !g.containsKey("mapne726") && t.equals(", gone 2 bots 53000 gp, r3=Mapne726:130000:on,Critiode709:50000:gone,Hylkon718:0:none"));
        off.put("critiode709", 49000L); off.put("hylkon718", 8000L);
        t = W118LeftLine.tail(true, g, live, off);
        check("G7 in OFFLINE again removes the entry; r3 state offline with the profile coins", g.size() == 1 && t.equals(", gone 1 bots 3000 gp, r3=Mapne726:130000:on,Critiode709:49000:offline,Hylkon718:8000:offline"));
        live.put("hylkon718", 9000L);
        check("G8 r3 order of precedence: live over offline", W118LeftLine.tail(true, g, live, off).endsWith("Hylkon718:9000:on"));
        long sum = 0; for (int i = 0; i < 20; i++) { W118LeftLine.left("Bot" + i, 1000L * i + 7, i % 2 == 0 ? "cleared" : "zeroHp"); sum += 1000L * i + 7; }
        live.put("bot3", 1L); sum -= 3007; off.put("bot4", 1L); sum -= 4007;
        java.util.regex.Matcher gm = Pattern.compile("gone (\\d+) bots (\\d+) gp").matcher(W118LeftLine.tail(true, g, live, off));
        check("G9 G equals the sum of open entries (18 of 20 still gone + Other2)", gm.find() && Long.parseLong(gm.group(1)) == 19 && Long.parseLong(gm.group(2)) == sum + 3000);
        g.clear();

        System.out.println("[TestW118LeftLine] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
