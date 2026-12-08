package content.custom;

import core.game.node.entity.skill.Skills;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * w40-smith (the test notes), plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW40Smith <addons-src>/content/custom
 * Run it bare (every flag off), with -Dbots.smith.own=true, and with the farm markers plus
 * -Dsmartbots.seed.fire=chains.smeltNudge,chains.smeltFix2. Passes on the plain train and on the seeded twin (which has its own smith.own recipe). Pure rules are checked directly, the wiring is read
 * from the source. Not checked here: the anvil walk and the engine pulse in a world.
 */
public final class TestW40Smith {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW40Smith] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static boolean all(String src, String... parts) { for (String p : parts) if (!src.contains(p)) { System.out.println("[TestW40Smith]   missing: " + p); return false; } return true; }

    static final class Fake implements SeedFire.Target {
        final Map<Integer, Integer> lv = new HashMap<>(), bk = new HashMap<>(); long coins; final List<String> quests = new ArrayList<>(); int[] at;
        public int level(int s) { return lv.getOrDefault(s, 1); }
        public void raise(int s, int l) { lv.put(s, l); }
        public int bank(int id) { return bk.getOrDefault(id, 0); }
        public void bankAdd(int id, int n) { bk.merge(id, n, Integer::sum); }
        public long coins() { return coins; }
        public void setCoins(long n) { coins = n; }
        public void addCoins(long n) { coins += n; }
        public void quest(String q) { quests.add(q); }
        public void at(int x, int y, int z) { at = new int[]{x, y, z}; }
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";

        // ---------------------------------------------------------------- A the wanted words (the anvil leg never started)
        check("A0 flag: SmithOwn.ON follows -Dbots.smith.own (" + SmithOwn.ON + ")", SmithOwn.ON == Boolean.getBoolean("bots.smith.own"));
        check("A1 the bug: the name as written matches no recipe by the Runner's word rule", !SmithOwn.wordsMatch("Iron platebody", "Iron platebody"));
        String[] names = {"Iron platebody", "Iron 2h sword", "Bronze sq shield", "Steel platelegs", "Mithril med helm", "Iron nails", "Adamant kiteshield", "Rune full helm"};
        boolean a2 = true; for (String n : names) a2 &= SmithOwn.wordsMatch(n, SmithOwn.wantOf(n)) && SmithOwn.wantOf(n).equals(SmithOwn.wantOf(n).toLowerCase(java.util.Locale.ROOT));
        check("A2 wantOf: lower case, and it matches its own recipe (8 names)", a2);
        check("A3 wantOf: null and blanks are safe", SmithOwn.wantOf(null).isEmpty() && SmithOwn.wantOf("  Iron Dagger ").equals("iron dagger") && SmithOwn.wordsMatch("anything", ""));
        check("A4 the words can match a second item (why the anvil step keeps the chosen recipe)", SmithOwn.wordsMatch("Iron longsword", SmithOwn.wantOf("Iron sword")) && !SmithOwn.wordsMatch("Steel sword", SmithOwn.wantOf("Iron sword")));

        // ---------------------------------------------------------------- B the hammer stays in the pack over a bank visit
        Map<Integer, Integer> base = new HashMap<>();
        boolean b1 = SmithOwn.keepHammer(base), b2 = base.getOrDefault(SmithOwn.HAMMER, 0) == 1, b3 = !SmithOwn.keepHammer(base) && base.get(SmithOwn.HAMMER) == 1;
        Map<Integer, Integer> had = new HashMap<>(); had.put(SmithOwn.HAMMER, 2); had.put(1265, 1);
        check("B1 keepHammer: counted once when the Runner did not see it; a pack that had one is left alone; null safe",
                b1 && b2 && b3 && !SmithOwn.keepHammer(had) && had.get(SmithOwn.HAMMER) == 2 && had.size() == 2 && !SmithOwn.keepHammer(null));
        check("B2 the counter line has the two new counters", SmithOwn.line().startsWith("[SmithOwn] on=") && SmithOwn.line().contains(" starts=") && SmithOwn.line().contains(" hammersKept=") && SmithOwn.line().contains(" shortBars="));

        // ---------------------------------------------------------------- C the seed recipes
        String[] sw = {"bots.chains.smeltNudge", "bots.chains.smeltFix2"};
        boolean c1 = true, c2 = true;
        for (String s : sw) {
            SeedFire.Recipe r = SeedFire.find(s);
            c1 &= r != null && r == SeedFire.find(s.substring(s.indexOf('.') + 1)) && r.coinsSet < 0 && r.coinsMin >= 400 && r.task == null && r.at != null && r.at[0] == 3012 && r.at[1] == 3356;
            if (r == null) continue;
            Fake f = new Fake(); f.coins = 13; f.lv.put(Skills.MINING, 60);
            SeedFire.give(f, r);
            c2 &= f.level(Skills.SMITHING) >= 33 && f.level(Skills.MINING) == 60 && f.coins == 20_000 && f.bank(1267) == 1;
            c1 &= SeedFire.holdsJob(new SeedFire.Recipe[]{r}) && "IRON".equals(SeedFire.jobFor("Some Bot", new SeedFire.Recipe[]{r}, 100)) && SeedFire.jobFor("Some Bot", new SeedFire.Recipe[]{r}, 0) == null;
        }
        check("C1 smeltNudge and smeltFix2 have a recipe at Falador east that holds the iron job (share 100: every bot, share 0: none)", c1);
        check("C2 give: Smithing 33+ (iron platebody, over the chain's 15), levels never lowered, coins over the broke line (400), a pickaxe", c2);
        int soRows = 0; for (SeedFire.Recipe r : SeedFire.RECIPES) if (r.name.equals("bots.smith.own")) soRows++;
        boolean soHeld = false; for (String[] j : SeedFire.JOBS) soHeld |= j[0].equals("bots.smith.own");
        check("C3 smith.own: at most one recipe row (" + soRows + ": none on the plain train, the seeded twin's own) and never held by JOBS (the twin's w23 pin does that)", soRows <= 1 && !soHeld);
        SeedFire.Recipe shark = SeedFire.find("fish.shark");
        check("C4 a recipe without a job holds none; null safe", shark != null && !SeedFire.holdsJob(new SeedFire.Recipe[]{shark}) && SeedFire.jobFor("Some Bot", new SeedFire.Recipe[]{shark}, 100) == null
                && SeedFire.jobFor(null, SeedFire.RECIPES, 100) == null && SeedFire.jobFor("x", null, 100) == null);
        int n20 = 0; for (int i = 0; i < 1000; i++) if (SeedFire.jobFor("Bot" + i, new SeedFire.Recipe[]{SeedFire.find("chains.smeltFix2")}, 20) != null) n20++;
        check("C5 share 20: about a fifth of 1000 names (" + n20 + "), the same bots as SeedFire.picked", n20 > 140 && n20 < 260
                && (SeedFire.jobFor("Bot7", new SeedFire.Recipe[]{SeedFire.find("chains.smeltFix2")}, 20) != null) == SeedFire.picked("Bot7", "bots.chains.smeltFix2", 20));
        boolean every = true; for (String[] j : SeedFire.JOBS) every &= SeedFire.find(j[0]) != null && j[1].equals("IRON");
        java.util.Set<String> uniq = new java.util.HashSet<>(); boolean dup = false; for (SeedFire.Recipe r : SeedFire.RECIPES) dup |= !uniq.add(r.name);
        check("C6 every held job names a recipe; no recipe name twice", every && SeedFire.JOBS.length == 2 && !dup);
        boolean asked = System.getProperty(SeedFire.FLAG) != null && !System.getProperty(SeedFire.FLAG).trim().isEmpty();
        check("C7 this jvm: seed.fire " + (SeedFire.ON ? "on, " + SeedFire.ACTIVE.length + " active" : "off") + "; job(null) is null; HELD_NONE " + SeedFire.HELD_NONE,
                SeedFire.ON == (asked && Seed.ALLOWED) && SeedFire.job(null) == null && SeedFire.HELD_NONE == !SeedFire.holdsJob(SeedFire.ACTIVE) && (SeedFire.ON || SeedFire.HELD_NONE));

        // ---------------------------------------------------------------- S source wiring
        if (args.length > 0) {
            String so = read(dir, "SmithOwn.java"), at = read(dir, "AfkTasks.java"), b29 = read(dir, "Batch29.java"), sa = read(dir, "SmartAdventurers.java"), sf = read(dir, "SeedFire.java");
            check("S1 AfkTasks.wants still compares lower-case names (the rule wordsMatch copies)",
                    all(at, "String n = r.name.toLowerCase(Locale.ROOT);", "for (String x : want.split(\" \")) if (!x.isEmpty() && !n.contains(x) && !(x.endsWith(\"s\") && n.contains(x.substring(0, x.length() - 1)))) return false;"));
            check("S2 SmithOwn.apply: lower-case words, the hammer counted, the recipe remembered; no raw name left",
                    all(so, "r.chain(AfkTasks.Process.SMITH, wantOf(rec.name));", "if (keepHammer(r.baseline)) hammersKept++;", "CHOSEN.put(r, rec);") && !so.contains("r.chain(AfkTasks.Process.SMITH, rec.name)"));
            check("S3 SmithOwn: apply and pulse still start with the ON guard; done clears the recipe",
                    all(so, "if (!ON || r == null || p == null || task == null) return;", "if (!ON || !RUNS.contains(r) || FALLBACK.contains(r)) return false;", "CHOSEN.remove(r);"));
            check("S4 the two hooks are train-80's (Batch29 apply/done, the Runner anvil step, the smith leg after the furnace)",
                    all(b29, "if (SmithOwn.ON && job.chain == SMELT) SmithOwn.apply(r, r.p, job.task, spotAt);", "if (SmithOwn.ON) SmithOwn.done(r);")
                    && all(at, "if (SmithOwn.ON && pr == Process.SMITH && SmithOwn.pulse(this, r)) { wait = 2; return; }", "if (process == Process.SMITH && startProcess()) return;", "final Map<Integer, Integer> baseline = new HashMap<>();"));
            int iSeed = sa.indexOf("String sj = Seed.job(bot);"), iFire = sa.indexOf("String w40j = SeedFire.job(bot);"), iDbg = sa.indexOf("List<String> dbg = new ArrayList<>();", iSeed);
            check("S5 chooseJob: SeedFire.job once, after Seed.job and before any scoring; the chain form only through variant + fits",
                    iSeed > 0 && iFire > iSeed && iFire < iDbg && sa.indexOf("SeedFire.job(", iFire + 22) < 0 && (!sa.contains("seedFireJob()") || sa.indexOf("Job fj = seedFireJob();") > iFire)
                    && sa.contains("c = Batch29.Chains.variant(j); if (c != null && !Batch29.Chains.fits(this, c)) c = null;"));
            check("S6 SeedFire.job starts with the ON guard; still no Random in SeedFire", sf.contains("static String job(Player p) {\r\n        if (!ON ") && !sf.contains("Random") && !sf.contains("RNG."));
        }
        System.out.println("[TestW40Smith] " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
