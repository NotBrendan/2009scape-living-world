package content.custom;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * w54 caps, logging and hygiene (the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW54Fix <addons-src>/content/custom
 * Run bare (flags off) and with every w54 flag on (-Dbots.con.logFix=true ... -Dbots.fix.persist=true, plus
 * -Dbots.con.ladder.hourCap=60000 to see the F17b clamp). The pure rules and the bookkeeping paths are executed; hook
 * placement is read from the source; G15 is checked with a child-only class loader that records which classes load.
 */
public final class TestW54Fix {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW54Fix] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static String lineWith(String src, String what) { for (String l : src.split("\n")) if (l.contains(what)) return l; return ""; }

    /** Child-only loader over the test class path: every class it defines is recorded. */
    static final class Rec extends URLClassLoader {
        final Set<String> loaded = ConcurrentHashMap.newKeySet();
        Rec(URL[] u) { super(u, ClassLoader.getPlatformClassLoader()); }
        @Override protected Class<?> findClass(String name) throws ClassNotFoundException { Class<?> c = super.findClass(name); loaded.add(name); return c; }
    }
    static URL[] classPath() throws Exception {
        List<URL> u = new ArrayList<>();
        for (String p : System.getProperty("java.class.path").split(File.pathSeparator)) if (!p.isEmpty()) u.add(new File(p).toURI().toURL());
        return u.toArray(new URL[0]);
    }
    /** Initialises one class in a fresh loader; null when it cannot class-init headless (then the check is skipped, said so). */
    static Set<String> loadsOf(String cls) {
        try (Rec r = new Rec(classPath())) {
            Class.forName("content.custom." + cls, true, r);
            return r.loaded;
        } catch (Throwable t) {
            System.out.println("[TestW54Fix] NOTE " + cls + " cannot class-init headless (" + t.getClass().getSimpleName() + "): its G15 check is source-only");
            return null;
        }
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        boolean on = W54Fix.ANY;
        System.out.println("[TestW54Fix] flags " + (on ? "ON" : "off") + ", farm=" + Seed.ALLOWED + ", " + W54Fix.hourLine());

        // ---------------------------------------------------------------- flags
        if (!on) check("A0 flags off: every w54 flag false", !W54Fix.CON_LOG && !W54Fix.CON_FEE && !W54Fix.PRAYER_LOG && !W54Fix.CAPS_SEED && !W54Fix.MEM_WEAK && !W54Fix.P84_FIRST
                && !W54Fix.HUB_FLAT && !W54Fix.HUNT_EMPTY && !W54Fix.PRICE_LINE && !W54Fix.WOLF_RETRY && !W54Fix.BUYER_DAY && !W54Fix.PERSIST);

        // ---------------------------------------------------------------- F16: ranged and magic ladder hour caps
        if (System.getProperty("bots.ranged.ladder.perHour") == null) check("F16a W45Ranged.HOUR_CAP default 18,000", W45Ranged.HOUR_CAP == 18_000L);
        if (System.getProperty("bots.magic.ladder.perHour") == null) check("F16b W41Magic.HOUR_CAP default 18,000", W41Magic.HOUR_CAP == 18_000L);
        check("F16c hourRoom at the new cap: 18,000 fits, one more refused", W45Ranged.hourRoom(0, 18_000, W45Ranged.HOUR_CAP) && !W45Ranged.hourRoom(1, 18_000, W45Ranged.HOUR_CAP)
                && W41Magic.hourRoom(0, 18_000, W41Magic.HOUR_CAP) && !W41Magic.hourRoom(1, 18_000, W41Magic.HOUR_CAP));
        long t0 = 50_000_000L; int c0 = W45Ranged.capped, m0 = W41Magic.capped;
        boolean r1 = W45Ranged.spend(t0, W45Ranged.HOUR_CAP), r2 = W45Ranged.spend(t0 + 1, 1), r3 = W45Ranged.spend(t0 + 3_600_001L, 1);
        boolean g1 = W41Magic.spend(t0, W41Magic.HOUR_CAP), g2 = W41Magic.spend(t0 + 1, 1);
        check("F16d spend: the full hour is booked, 1 gp more refused and counted, the next hour opens", r1 && !r2 && r3 && W45Ranged.capped == c0 + 1 && g1 && !g2 && W41Magic.capped == m0 + 1);
        String w45 = read(dir, "W45Ranged.java"), w41 = read(dir, "W41Magic.java");
        check("F16e the -D .perHour override is still read", lineWith(w45, "static final long HOUR_CAP").contains("Long.getLong(FLAG + \".perHour\", 18_000L)")
                && lineWith(w41, "static final long HOUR_CAP").contains("Long.getLong(\"bots.magic.ladder.perHour\", 18_000L)"));

        // ---------------------------------------------------------------- F17b: cap-raising knobs only on a farm world
        check("F17b-1 clamp: above default refused off-farm, honoured on farm, lower always honoured, negative 0",
                W54Fix.clamp(99_999, 10_000, false) == 10_000 && W54Fix.clamp(99_999, 10_000, true) == 99_999 && W54Fix.clamp(5_000, 10_000, false) == 5_000
                        && W54Fix.clamp(-5, 10, false) == 0 && W54Fix.clamp(-5, 10, true) == 0);
        System.setProperty("w54.test.knob", "500"); System.setProperty("w54.test.int", "9");
        int cl0 = W54Fix.capClamps;
        long k = W54Fix.cap("w54.test.knob", 100); int ki = W54Fix.capInt("w54.test.int", 3);
        check("F17b-2 cap()/capInt() read the knob through the rule (farm=" + Seed.ALLOWED + ")", Seed.ALLOWED ? k == 500 && ki == 9 && W54Fix.capClamps == cl0 : k == 100 && ki == 3 && W54Fix.capClamps == cl0 + 2);
        check("F17b-3 an unset knob is its default, no clamp counted", W54Fix.cap("w54.test.unset", 77) == 77 && W54Fix.capInt("w54.test.unsetI", 7) == 7);
        String asked = System.getProperty("bots.con.ladder.hourCap");
        long askedV = asked == null ? 10_000L : Long.parseLong(asked.trim());
        if (W54Fix.CAPS_SEED) check("F17b-4 seedOnly on: W46Con.HOUR_CAP = " + W46Con.HOUR_CAP + " (asked " + askedV + ")", W46Con.HOUR_CAP == (Seed.ALLOWED || askedV <= 10_000L ? Math.max(0, askedV) : 10_000L));
        else check("F17b-4 seedOnly off: W46Con.HOUR_CAP is the knob as before (" + W46Con.HOUR_CAP + ")", W46Con.HOUR_CAP == Math.max(0, askedV));
        String w46c = read(dir, "W46Con.java"), w48p = read(dir, "W48Prayer.java");
        int sites = 0; for (String f : new String[]{"W45Ranged.java", "W41Magic.java", "W46Con.java", "W48Prayer.java", "W47Slayer.java", "W37Craft.java"}) for (String l : read(dir, f).split("\n")) if (l.contains("Boolean.getBoolean(\"bots.caps.seedOnly\") ? ") && l.contains("W54Fix.cap")) sites++;
        check("F17b-5 12 knob sites read the flag inline before W54Fix (no W54Fix/Seed load with it off): " + sites, sites == 12);
        check("F17b-6 flag off keeps the old expression on each line", lineWith(w46c, "static final long HOUR_CAP").endsWith(": Math.max(0, Long.getLong(FLAG + \".hourCap\", 10_000L)); // w54 F17b")
                && lineWith(w48p, "static final int HOUR_BONES").contains(": Math.max(0, Integer.getInteger(FLAG + \".hourBones\", 120));"));

        // ---------------------------------------------------------------- F15c: the booked sawmill fee given back
        long h = 9_000_001L;
        W46Con.roll(h);
        long hs0 = W46Con.hourSpent, sp0 = W46Con.spent, fb0 = W54Fix.feeBackGp;
        W46Con.started(h, 0, W46Con.MILL, 300 + 1_000); // 300 gp of logs + a 1,000 gp fee booked, as W46Hooks.run does
        W54Fix.feeBooked("Alice", h, 1_000);
        long back = W54Fix.feeUnpaid("alice", "gave up the walk");
        check("F15c-1 aborted walk: the 1,000 gp fee leaves the hour and spent, the 300 paid stays", back == 1_000 && W46Con.hourSpent == hs0 + 300 && W46Con.spent == sp0 + 300 && W54Fix.feeBackGp == fb0 + 1_000);
        check("F15c-2 a second abort gives nothing (one entry per run)", W54Fix.feeUnpaid("Alice", "again") == 0 && W46Con.hourSpent == hs0 + 300);
        W46Con.started(h, 0, W46Con.MILL, 1_000); W54Fix.feeBooked("Bob", h, 1_000);
        long b2 = W54Fix.feePaid("Bob", 600);
        check("F15c-3 the mill took 600 of 1,000 booked: 400 back", b2 == 400 && W46Con.hourSpent == hs0 + 300 + 600);
        W46Con.started(h, 0, W46Con.MILL, 500); W54Fix.feeBooked("Cat", h, 500);
        check("F15c-4 paid in full: nothing back, nothing left due", W54Fix.feePaid("Cat", 500) == 0 && !W54Fix.FEE_DUE.containsKey("cat") && W46Con.hourSpent == hs0 + 300 + 600 + 500);
        W54Fix.feeBooked("Dan", h, 700); W46Con.roll(h + 1); long sp1 = W46Con.spent;
        check("F15c-5 the hour rolled meanwhile: the new hour is not touched, spent is", W54Fix.feeUnpaid("Dan", "x") == 700 && W46Con.hourSpent == 0 && W46Con.spent == sp1 - 700);
        check("F15c-6 a plank run that booked nothing (W7c) gives nothing back", W54Fix.feeUnpaid("Eve", "timeout") == 0 && W54Fix.feePaid("Eve", 400) == 0);
        String sa = read(dir, "SmartAdventurers.java"), w46 = read(dir, "W46Hooks.java");
        int feeHooks = 0; for (String l : sa.split("\n")) if (l.contains("W54Fix.CON_FEE") && (l.contains("W54Fix.feeUnpaid") || l.contains("W54Fix.feePaid"))) feeHooks++;
        check("F15c-7 five guarded mill hooks in SmartAdventurers (timeout, no row, refused, paid, rescued): " + feeHooks, feeHooks == 5);
        check("F15c-8 W46Hooks books the fee behind the flag", lineWith(w46, "W54Fix.feeBooked").trim().startsWith("if (W54Fix.CON_FEE && fee > 0)"));

        // ---------------------------------------------------------------- F15a / F8: run lines
        check("F15a-1 equal plan and fills: no line", W54Fix.conLogLine("Alice", 15, 15, 0, 0) == null);
        String cl = W54Fix.conLogLine("Alice", 15, 5, 30, 30);
        check("F15a-2 partial fill: " + cl, cl != null && cl.matches("\\[W54\\] conLog \\S+ planned \\d+ got \\d+, nails planned \\d+ got \\d+") && cl.contains("planned 15 got 5"));
        String runLine = lineWith(w46, "\"buys \" +");
        check("F15a-3 the [W46] run line prints gotMain / gotNails only with the flag on", runLine.contains("(W54Fix.CON_LOG ? gotMain : plan[2])") && w46.contains("(W54Fix.CON_LOG ? gotMain : plan[3])")
                && w46.contains("(W54Fix.CON_LOG ? gotNails : plan[5]) > 0") && w46.contains("gotNails = got;") && w46.contains("gotMain = got;"));
        check("F8-1 withdrew 12, pack held 2: buries 14", "[W54] prayerLog Alice withdrew 12, buries 14 (pack held 2)".equals(W54Fix.prayerLogLine("Alice", 12, 14)) && W54Fix.prayerLogLine("A", 5, 5) == null);
        check("F8-2 the [W48] run line prints boneCount only with the flag on", read(dir, "W48Hooks.java").contains("\" -> burying \" + (W54Fix.PRAYER_LOG ? b.boneCount : n) + "));

        // ---------------------------------------------------------------- G18: maps
        Map<String, Object[]> ch = new HashMap<>(); long now = 1_000_000L;
        ch.put("old", new Object[]{"brain1", now - 1}); ch.put("live", new Object[]{"brain2", now + 30_000}); ch.put("bad", new Object[]{"x"});
        int pr = W54Fix.pruneChallenges(ch, now);
        check("G18-1 CHALLENGES prune: expired and malformed out, live kept", pr == 2 && ch.size() == 1 && ch.containsKey("live"));
        String spec = read(dir, "Spectacle.java"), nw = read(dir, "NavWalker.java");
        check("G18-2 PARTY_LAST: weak keys only with -Dbots.mem.weakMaps (inline read, no W54Fix load in Spectacle <clinit>)",
                lineWith(spec, "PARTY_LAST =").contains("Boolean.getBoolean(\"bots.mem.weakMaps\") ? java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>()) : new java.util.concurrent.ConcurrentHashMap<>()"));
        Map<Object, String> weak = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
        Object brain = new Object(); weak.put(brain, "tile"); brain = null;
        for (int i = 0; i < 50 && !weak.isEmpty(); i++) { System.gc(); Thread.sleep(20); weak.size(); }
        check("G18-3 the weak map lets a dropped key go (GC)", weak.isEmpty());
        check("G18-4 OUTSIDE_LAST: our-bot check before the put, behind the flag", nw.indexOf("if (W54Fix.MEM_WEAK && !Watchdog.ours(bot))") > 0 && nw.indexOf("if (W54Fix.MEM_WEAK && !Watchdog.ours(bot))") < nw.indexOf("Integer old = OUTSIDE_LAST.put"));

        // ---------------------------------------------------------------- G20
        check("G20b-1 p84First: Karamja pocket on the surface with P84 on only", W54Fix.p84First(true, 2940, 3050, 0) && !W54Fix.p84First(false, 2940, 3050, 0)
                && !W54Fix.p84First(true, 2940, 3050, 1) && !W54Fix.p84First(true, 3200, 3200, 0));
        String res = read(dir, "Resources.java");
        check("G20b-2 the hook sits before the skipUnreachable gate and only fires with that gate off", res.indexOf("if (W54Fix.P84_FIRST && !SKIP_UNREACHABLE_HUNTS") > 0
                && res.indexOf("if (W54Fix.P84_FIRST && !SKIP_UNREACHABLE_HUNTS") < res.indexOf("if (!SKIP_UNREACHABLE_HUNTS || spot == null"));
        check("G20c-1 flatBand: lo==hi==c and an inverted band hold, a normal band never", W54Fix.flatBand(5, 5, 5) && !W54Fix.flatBand(5, 5, 4) && !W54Fix.flatBand(5, 5, 6)
                && W54Fix.flatBand(6, 4, 5) && !W54Fix.flatBand(4, 6, 4) && !W54Fix.flatBand(4, 6, 6));
        int hf0 = W54Fix.hubFlats;
        check("G20c-2 hubFlat counts each flat window, a normal band is not counted", W54Fix.hubFlat("ge", 5, 5, 5) && W54Fix.hubFlat("ge", 5, 5, 5) && !W54Fix.hubFlat("ge", 4, 6, 5) && W54Fix.hubFlats == hf0 + 2);
        check("G20c-3 Hubs hook: else-chained before the old thermostat block", read(dir, "Hubs.java").contains("if (W54Fix.HUB_FLAT && !spawn && W54Fix.hubFlat(h.name, lo, hi, c)) { h.underRun = 0; h.overRun = 0; } else"));
        String hm = read(dir, "HuntMap.java");
        check("G20d HuntMap: an empty family is skipped behind the flag, before family.get(0)", hm.indexOf("if (W54Fix.HUNT_EMPTY && family.isEmpty())") > 0 && hm.indexOf("if (W54Fix.HUNT_EMPTY && family.isEmpty())") < hm.indexOf("family.get(0)"));

        // ---------------------------------------------------------------- G21
        Map<String, Integer> by = new HashMap<>(); by.put("yew logs", 1515); by.put("raw zz hide", 377); by.put("cooked qq rune", 9);
        check("G21a-1 old loop pinned: 'yew' (first row) and 'zz' (raw row) lost, only a last-row match survives", W54Fix.priceIdOld(by, "yew") == null && W54Fix.priceIdOld(by, "zz") == null && Integer.valueOf(9).equals(W54Fix.priceIdOld(by, "qq")));
        check("G21a-2 fixed: 'yew' -> yew logs, 'zz' -> raw zz hide, 'qq' still 9, unknown null", Integer.valueOf(1515).equals(W54Fix.priceId(by, "yew")) && Integer.valueOf(377).equals(W54Fix.priceId(by, "zz")) && Integer.valueOf(9).equals(W54Fix.priceId(by, "qq")) && W54Fix.priceId(by, "nope") == null);
        check("G21a-3 BotChat hook else-chains the old loop", read(dir, "BotChat.java").contains("if (W54Fix.PRICE_LINE) id = W54Fix.priceId(byName, q); else"));
        check("G21c WolfWhistle reset clears st[2] behind the flag", read(dir, "QuestWolfWhistle.java").contains("st[0] = 0; st[1] = 0; if (W54Fix.WOLF_RETRY) { st[2] = 0;"));
        String pwa = read(dir, "PrivateWorldAddons.java");
        check("G21d buyer day: lock in both capsTo and the roll, spentAll zeroed before spentDay, old block kept for flag off",
                pwa.contains("if (W54Fix.BUYER_DAY) { synchronized (PrivateWorldAddons.class) { capsTo0(c); } return; }")
                        && pwa.contains("synchronized (PrivateWorldAddons.class) { spentToday.clear(); spentAll = 0; spentDay = today; }")
                        && pwa.contains("            spentToday.clear();\n            spentDay = today;\n            spentAll = 0;\n"));

        // ---------------------------------------------------------------- G16: persistence
        File tmpDir = Files.createTempDirectory("w54").toFile();
        File js = new File(tmpDir, "a.json"); Files.write(js.toPath(), "{\"k\":[1,2]}".getBytes(StandardCharsets.UTF_8));
        Object o = W54Fix.parseJson(new org.json.simple.parser.JSONParser(), js);
        check("G16-1 parseJson reads the file and closes it (delete succeeds on Windows)", o instanceof org.json.simple.JSONObject && js.delete());
        File good = new File(tmpDir, "nav.bin"), tmp = new File(tmpDir, "nav.bin.tmp");
        Files.write(good.toPath(), new byte[]{1}); Files.write(tmp.toPath(), new byte[]{2, 2});
        boolean mv = W54Fix.replaceFile(tmp, good);
        check("G16-2 replaceFile puts the new copy over the old", mv && good.length() == 2 && !tmp.exists());
        int nk0 = W54Fix.navKeeps;
        boolean mv2 = W54Fix.replaceFile(new File(tmpDir, "missing.tmp"), good);
        check("G16-3 a failed move keeps the good file (old code deleted it first)", !mv2 && good.exists() && good.length() == 2 && W54Fix.navKeeps == nk0 + 1);
        good.delete(); tmpDir.delete();
        int ps = 0; for (String f : new String[]{"HuntMap.java", "Resources.java", "Gates.java", "Watchdog.java", "RouteMap.java"}) for (String l : read(dir, f).split("\n")) if (l.contains("W54Fix.PERSIST ? W54Fix.parseJson(")) ps++;
        check("G16-4 7 JSON loads closed behind the flag, NavGrid rename guarded: " + ps, ps == 7 && read(dir, "NavGrid.java").contains("if (W54Fix.PERSIST) W54Fix.replaceFile(tmp, f); else"));

        // ---------------------------------------------------------------- G15: class-init order
        String afk = read(dir, "AfkTasks.java"), gates = read(dir, "Gates.java"), ng = read(dir, "NavGrid.java");
        check("G15-1 source: the clinit reads name the property first", sa.contains("static { if (Boolean.getBoolean(\"bots.rc.runs\") && RcRuns.ON)") && sa.contains("static { if (Boolean.getBoolean(\"bots.rc.natureLaw\") && W17b.ON)")
                && sa.contains("if (Boolean.getBoolean(\"bots.fish.shark\") && W5aSkills.SHARK && task == AfkTasks.Task.HARPOON)")
                && afk.contains("(Boolean.getBoolean(\"bots.thieve.stalls\") ? W5bSkills.stallProducts(W5bSkills.STALLS, key) : null)") && afk.contains("if (Boolean.getBoolean(\"bots.wc.trees2\") && W13aSkills.TREES2)")
                && gates.contains("if (Boolean.getBoolean(\"bots.slayer.vannakaHunts\") && W6Slayer.ON)") && gates.contains("if (Boolean.getBoolean(\"artisans.altarLoop\") && RcRun.ON)")
                && gates.contains("if (Boolean.getBoolean(\"artisans.altarLoop2\") && RcRun.LOOP2 || Boolean.getBoolean(\"bots.rc.runs\") && RcRuns.ON)")
                && hm.contains("if (Boolean.getBoolean(\"artisans.herbSupply\") && W6Herbs.SUPPLY)") && ng.contains("!(Boolean.getBoolean(\"bots.slayer.batsFix\") && NavLocked.ON)"));
        check("G15-2 the guards match each class's own flag exactly", read(dir, "RcRuns.java").contains("static final boolean ON = Boolean.getBoolean(\"bots.rc.runs\");")
                && read(dir, "W17b.java").contains("static final boolean ON = Boolean.getBoolean(\"bots.rc.natureLaw\");") && read(dir, "W5aSkills.java").contains("static final boolean SHARK = flag(\"bots.fish.shark\");")
                && read(dir, "W5bSkills.java").contains("static final boolean STALLS = flag(\"bots.thieve.stalls\");") && read(dir, "W13aSkills.java").contains("static final boolean TREES2 = flag(\"bots.wc.trees2\");")
                && read(dir, "W6Slayer.java").contains("static final boolean ON = Boolean.getBoolean(\"bots.slayer.vannakaHunts\");") && read(dir, "RcRun.java").contains("static final boolean ON = Boolean.getBoolean(\"artisans.altarLoop\");")
                && read(dir, "RcRun.java").contains("static final boolean LOOP2 = Boolean.getBoolean(\"artisans.altarLoop2\");") && read(dir, "W6Herbs.java").contains("static final boolean SUPPLY = Boolean.getBoolean(\"artisans.herbSupply\");")
                && read(dir, "NavLocked.java").contains("static final boolean ON = Boolean.getBoolean(\"bots.slayer.batsFix\");"));
        boolean anyOff = !Boolean.getBoolean("bots.rc.runs") && !Boolean.getBoolean("bots.rc.natureLaw") && !Boolean.getBoolean("bots.slayer.vannakaHunts") && !Boolean.getBoolean("artisans.altarLoop")
                && !Boolean.getBoolean("artisans.altarLoop2") && !Boolean.getBoolean("artisans.herbSupply") && !Boolean.getBoolean("bots.thieve.stalls") && !Boolean.getBoolean("bots.wc.trees2") && !Boolean.getBoolean("bots.fish.shark");
        int ran = 0;
        if (anyOff) {
            String[][] cases = {{"Gates", "W6Slayer", "RcRun", "RcRuns"}, {"HuntMap", "W6Herbs"}, {"AfkTasks", "W5bSkills", "W13aSkills"}, {"SmartAdventurers", "RcRuns", "W17b", "W5aSkills"}};
            for (String[] c : cases) {
                Set<String> l = loadsOf(c[0]);
                if (l == null) continue;
                ran++;
                List<String> bad = new ArrayList<>(); for (int i = 1; i < c.length; i++) if (l.contains("content.custom." + c[i])) bad.add(c[i]);
                check("G15-3 " + c[0] + " <clinit> with the -D flags off loads none of " + String.join("/", java.util.Arrays.copyOfRange(c, 1, c.length)) + (bad.isEmpty() ? "" : " (loaded: " + bad + ")"), bad.isEmpty());
            }
            check("G15-4 at least one hot class class-inits headless for the load check (ran " + ran + ")", ran >= 1);
        }

        System.out.println("[TestW54Fix] DONE " + pass + " pass, " + fail + " fail (flags " + (on ? "on" : "off") + ")");
        if (fail > 0) System.exit(1);
    }
}
