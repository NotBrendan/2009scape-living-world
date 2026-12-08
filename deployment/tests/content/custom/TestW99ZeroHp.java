package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * w99 (-Dbots.safe.zeroHpDeath, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW99ZeroHp <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.safe.zeroHpDeath=true. The pure rules (W99ZeroHp) are called; the SmartAdventurers wiring
 * (listener, recovery pulse) needs a world, so its order is read from the source: capture first, the old object out of BRAINS and
 * BOTS before restoreSafe, a failed capture returns before anything is removed, no death drop.
 */
public final class TestW99ZeroHp {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW99ZeroHp] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static String body(String src, String from, String to) { int a = src.indexOf(from); int b = a < 0 ? -1 : src.indexOf(to, a + from.length()); return a < 0 || b < 0 ? "" : src.substring(a, b); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sa = read(dir, "SmartAdventurers.java"), w55 = read(dir, "W55Safe.java"), zc = read(dir, "W99ZeroHp.java");
        boolean on = Boolean.getBoolean("bots.safe.zeroHpDeath");
        System.out.println("[TestW99ZeroHp] flag: zeroHpDeath=" + on);

        // ---------------------------------------------------------------- flag, hourly line, flags string
        check("F1 W55Safe.ZERO_HP follows its property (default off)", W55Safe.ZERO_HP == on);
        String hl = W55Safe.hourLine(), fl = W55Safe.flags();
        check("F2 hour line: zeroHp suffix only when ON (off = the t99 line)", hl.contains(" zeroHp=") == on && (!on || hl.endsWith(W99ZeroHp.tail())));
        check("F3 flags string: Z only when ON, off = 13 letters as before", fl.endsWith("Z") == on && fl.length() == (on ? 14 : 13));
        check("F4 suffix and letter appended behind the flag only", count(w55, "(ZERO_HP ? W99ZeroHp.tail() : \"\")") == 1 && count(w55, "W99ZeroHp.") == 1
                && count(w55, "(ZERO_HP ? \"Z\" : \"\")") == 1 && count(w55, "Boolean.getBoolean(\"bots.safe.zeroHpDeath\")") == 1);
        check("F5 the hour timer starts with this flag alone (ZERO_HP in ANY)", w55.contains("|| TRADER_PACK || ZERO_HP;"));

        // ---------------------------------------------------------------- hook wiring (source)
        String enl = body(sa, "static void enlist(AIPlayer bot,", "AIRepository.getPulseRepository().remove(key);");
        int put = enl.indexOf("BRAINS.put(key, brain);"), hook = enl.indexOf("if (W55Safe.ZERO_HP) zeroHpWatch(bot, key, brain);");
        check("H1 one listener per brain bot, behind the flag, right after BRAINS.put", put >= 0 && hook > put && count(sa, "zeroHpWatch(bot, key, brain);") == 1);
        check("H2 W99ZeroHp is reached only from the zeroHp* methods (flag off: never loaded)", count(sa, "W99ZeroHp.") == count(body(sa, "static void zeroHpWatch(", "/** Logs a bot out for a break (B13)."), "W99ZeroHp."));
        String watch = body(sa, "static void zeroHpWatch(", "static void zeroHpQueue(");
        check("L1 listener swallows any throw (never into Player.finishClear) and never removes itself", watch.contains("try { zeroHpQueue(bot, key, brain); } catch (Throwable ignored) { }") && !watch.contains("logoutListeners.remove"));
        String q = body(sa, "static void zeroHpQueue(", "/** Game thread, DELAY_TICKS after the clear.");
        check("L2 listener only queues: no BRAINS/BOTS removal, no clear, no restore, no coin call", !q.contains("BRAINS.remove") && !q.contains("BOTS.remove") && !q.contains(".clear(")
                && !q.contains("restoreSafe") && !q.contains("Wallet.restore") && !q.contains("Wallet.collect") && !q.contains("Ledger.credit") && q.contains("GameWorld.getPulser().submit("));
        check("L3 decide gets inBrains / LP / shutdown from the bot (logout asked = key gone from BRAINS)", q.contains("BRAINS.get(key) == brain") && q.contains("bot.getSkills().getLifepoints()") && q.contains("Ledger.Wallet.SHUTTING_DOWN"));
        check("L4 a failed submit releases the in-flight mark", q.contains("catch (Throwable t) { W99ZeroHp.done(key, false);"));

        // ---------------------------------------------------------------- recovery order (source)
        String r = body(sa, "static void zeroHpRecover(", "static Profile zeroHpProfile(");
        int guard = r.indexOf("if (BRAINS.get(key) != brain || bot.isActive())"), cap = r.indexOf("p = zeroHpProfile(bot, brain, key);"),
                capFail = r.indexOf("\"capture: \" + t)); return; }"), brm = r.indexOf("BRAINS.remove(key);"), fg = r.indexOf("W55Safe.forget(key);"),
                bots = r.indexOf("BOTS.remove(bot);"), rest = r.indexOf("restoreSafe(p, LUMBRIDGE");
        check("R1 guard, capture, capture-fail return, BRAINS.remove, forget, BOTS.remove, restoreSafe in that order",
                guard >= 0 && guard < cap && cap < capFail && capFail < brm && brm < fg && fg < bots && bots < rest);
        check("R2 the old object leaves BOTS exactly once, before the new one joins (no L766 rollback)", count(r, "BOTS.remove(bot)") == 1 && count(r, "BOTS.add") == 0);
        int rp = r.indexOf("restoringProf = p;");
        check("R6 the profile is in the book (restoringProf) before the vanishKeep entry is forgotten and the old object leaves BOTS", rp > brm && rp < fg && fg < bots);
        check("R7 a summoned familiar's cellar seat is freed (endSummon not run)", r.contains("if (brain.summon != 0) try { Summon.free(bot.getUsername()); }"));
        check("R3 vanishKeep entry (LAST_SAVED / VANISH_LOGGED) cleared for the key", r.contains("            W55Safe.forget(key); // LAST_SAVED") && count(sa, "W55Safe.VANISH_KEEP") == 3);
        check("R4 no death drop and no second clear in v1", !r.contains("DeathTask") && !r.contains("GroundItem") && !r.contains("playerRulesDeath") && !r.contains("bot.clear()") && !r.contains("W37Craft.end"));
        check("R5 the in-flight mark always ends (done in the finally)", r.contains("finally { if (!done) W99ZeroHp.done(key, false); }") && count(r, "W99ZeroHp.done(key, true)") == 1);
        String pf = body(sa, "static Profile zeroHpProfile(", "/** Logs a bot out for a break (B13).");
        String lo = body(sa, "static Profile logOut(AIPlayer bot, Brain brain) {", "BRAINS.remove(key);");
        boolean same = true;
        for (String f : new String[]{"p.name = bot.getUsername(); p.veteran = VETERAN.getOrDefault(key, false);", "for (int i = 0; i < 24; i++) p.levels[i] = bot.getSkills().getStaticLevel(i);",
                "p.xp = new double[24]; for (int i = 0; i < 24; i++) p.xp[i] = bot.getSkills().getExperience(i);", "captureItems(bot, p);",
                "p.coins = Ledger.Wallet.coins(bot); p.fav = brain.fav; p.goal = brain.goal; p.home = brain.home; p.high = HIGH_TIER.getOrDefault(key, false);",
                "p.direct = DIRECT_NAMES.contains(key);", "String[] st = STORY.get(key); if (st != null) { p.catchphrase = st[0]; p.grudge = st[1]; }", "s != 13) p.gear.add(eq[s].getId());", "brain.dressBack();"})
            same &= pf.contains(f) && lo.contains(f);
        check("P1 profile = the logOut profile fields (levels, xp, gear, pack/bank/quiver, coins, story)", same && !pf.contains("catch (Throwable ignored) { }\n        captureItems"));
        check("P2 capture throws are not swallowed inside zeroHpProfile (a throw = no respawn)", !body(pf, "Profile p = new Profile();", "return p;").contains("catch ("));
        check("P3 buildProfiles L766 rule untouched", sa.contains("if (b == null || !b.isActive()) { if (W55Safe.VANISH_KEEP) W55Safe.keepVanished(b, arr, written); continue; }"));

        // ---------------------------------------------------------------- pure rules
        W99ZeroHp.reset();
        check("D1 flag off -> ignore", W99ZeroHp.IGNORE.equals(W99ZeroHp.decide(false, true, 0, false, false, false, false)));
        check("D2 logout asked (not in BRAINS) -> ignore", W99ZeroHp.IGNORE.equals(W99ZeroHp.decide(true, false, 0, false, false, false, false)));
        check("D3 LP above 0 -> ignore", W99ZeroHp.IGNORE.equals(W99ZeroHp.decide(true, true, 1, false, false, false, false)));
        check("D4 shutdown -> ignore", W99ZeroHp.IGNORE.equals(W99ZeroHp.decide(true, true, 0, true, false, false, false)));
        check("D5 in flight -> inflight (before cooldown/cap)", W99ZeroHp.INFLIGHT.equals(W99ZeroHp.decide(true, true, 0, false, true, true, true)));
        check("D6 cooldown -> cooldown", W99ZeroHp.COOLDOWN.equals(W99ZeroHp.decide(true, true, 0, false, false, true, true)));
        check("D7 cap -> cap", W99ZeroHp.CAPPED.equals(W99ZeroHp.decide(true, true, 0, false, false, false, true)));
        check("D8 all clear -> queue", W99ZeroHp.QUEUE.equals(W99ZeroHp.decide(true, true, 0, false, false, false, false)));

        long t0 = 1_000_000L;
        check("G1 first clear of a name queues", W99ZeroHp.QUEUE.equals(W99ZeroHp.onClear("a", true, true, 0, false, true, t0)) && W99ZeroHp.queued == 1 && W99ZeroHp.deathState == 1);
        check("G2 a second listener call for the same name is blocked (no double queue)", W99ZeroHp.INFLIGHT.equals(W99ZeroHp.onClear("a", true, true, 0, false, false, t0 + 1)) && W99ZeroHp.queued == 1 && W99ZeroHp.skipInflight == 1);
        W99ZeroHp.done("a", true);
        check("G3 done: out of flight, respawned counted", !W99ZeroHp.IN_FLIGHT.contains("a") && W99ZeroHp.respawned == 1);
        check("G4 the same name within 10 min -> cooldown", W99ZeroHp.COOLDOWN.equals(W99ZeroHp.onClear("a", true, true, 0, false, false, t0 + 9 * 60_000L)) && W99ZeroHp.skipCooldown == 1);
        check("G5 after 10 min it queues again", W99ZeroHp.QUEUE.equals(W99ZeroHp.onClear("a", true, true, 0, false, false, t0 + 10 * 60_000L)) && W99ZeroHp.queued == 2);
        W99ZeroHp.done("a", false);
        check("G6 a failed recovery counts failed and frees the name", W99ZeroHp.failed == 1 && !W99ZeroHp.IN_FLIGHT.contains("a"));
        int seenBefore = W99ZeroHp.seen;
        check("G7 ignore cases count nothing", W99ZeroHp.IGNORE.equals(W99ZeroHp.onClear("b", true, false, 0, false, false, t0)) && W99ZeroHp.seen == seenBefore && W99ZeroHp.queued == 2);
        for (int i = 0; i < W99ZeroHp.CAP; i++) W99ZeroHp.onClear("c" + i, true, true, 0, false, false, t0);
        check("G8 50 per boot, then cap", W99ZeroHp.queued == W99ZeroHp.CAP && W99ZeroHp.CAPPED.equals(W99ZeroHp.onClear("z", true, true, 0, false, false, t0)) && W99ZeroHp.skipCap == 3);
        check("G9 delay 1 tick, cooldown 10 min, cap 50", W99ZeroHp.DELAY_TICKS == 1 && W99ZeroHp.COOLDOWN_MS == 600_000L && W99ZeroHp.CAP == 50);
        check("S1 log lines", W99ZeroHp.line("Calcd", 2848, 3496, 0, false, "Flax").equals("[Safe] zeroHpDeath Calcd at 2848,3496,0 death=false job=Flax")
                && W99ZeroHp.skipLine("Calcd", "cooldown").equals("[Safe] zeroHpDeath skipped Calcd (cooldown)") && W99ZeroHp.failLine("Calcd", "x").equals("[Safe] zeroHpDeath failed Calcd: x"));
        check("S2 W99ZeroHp is pure (no engine import)", !zc.contains("import core.") && !zc.contains("core.game"));

        // ---------------------------------------------------------------- the L766 rollback, modelled (one entry per name, the live items)
        check("B1 old object still in BOTS -> stale entry written, live one skipped (why R1 matters)", "stale".equals(book(true).get(0)) && book(true).size() == 1);
        check("B2 old object removed first -> exactly one entry, the new object's items", "live".equals(book(false).get(0)) && book(false).size() == 1);
        W99ZeroHp.reset();

        System.out.println("[TestW99ZeroHp] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** buildProfiles L765-767 for one name: BOTS order old (inactive, vanishKeep entry = "stale") then new (active, "live"). */
    static List<String> book(boolean oldStillInBots) {
        List<String> arr = new ArrayList<>(); Set<String> written = new HashSet<>();
        List<String[]> bots = new ArrayList<>();
        if (oldStillInBots) bots.add(new String[]{"calcd", "inactive"});
        bots.add(new String[]{"calcd", "active"});
        for (String[] b : bots) {
            if (b[1].equals("inactive")) { if (written.add(b[0])) arr.add("stale"); continue; }
            if (!written.add(b[0])) continue;
            arr.add("live");
        }
        return arr;
    }
}
