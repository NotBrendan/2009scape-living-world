package content.custom;

import core.game.node.entity.skill.Skills;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.regex.Pattern;

/**
 * w41-magic (the test notes), plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW41Magic <addons-src>/content/custom
 * Run it bare (flag off), with -Dbots.magic.ladder=true, with a tiny -Dbots.magic.ladder.perHour (the refused path), and
 * with the farm markers plus -Dsmartbots.seed.fire=magic.ladder (and the same without the markers: refused on live).
 * Pure rules are checked directly, the wiring is read from the source. Not checked here: a cast in a world.
 */
public final class TestW41Magic {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW41Magic] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static boolean all(String src, String... parts) { for (String p : parts) if (!src.contains(p)) { System.out.println("[TestW41Magic]   missing: " + p); return false; } return true; }
    static int count(String src, String part) { int n = 0; for (int i = src.indexOf(part); i >= 0; i = src.indexOf(part, i + 1)) n++; return n; }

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
    static IntUnaryOperator held(int... kv) { Map<Integer, Integer> m = new HashMap<>(); for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]); return id -> m.getOrDefault(id, 0); }
    // farm-like guide prices: elemental and mind runes 7 gp, chaos 200 (high on purpose), death 400
    static final IntUnaryOperator PRICE = id -> id == W41Magic.CHAOS ? 200 : id == W41Magic.DEATH ? 400 : 7;

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        final int F = W41Magic.FIRE;

        // ---------------------------------------------------------------- A the table
        check("A0 flag: W41Magic.ON follows -Dbots.magic.ladder (" + W41Magic.ON + ")", W41Magic.ON == Boolean.getBoolean("bots.magic.ladder"));
        int[][] want = { // {spell id, level, catalyst, element, element n, air n, xp x10}: javap of the jar's AirSpell/WaterSpell/EarthSpell/FireSpell
            {1, 1, 558, 0, 0, 1, 55}, {4, 5, 558, 555, 1, 1, 75}, {6, 9, 558, 557, 2, 1, 95}, {8, 13, 558, 554, 3, 2, 115},
            {10, 17, 562, 0, 0, 2, 135}, {14, 23, 562, 555, 2, 2, 165}, {17, 29, 562, 557, 3, 2, 195}, {20, 35, 562, 554, 4, 3, 225},
            {24, 41, 560, 0, 0, 3, 255}, {27, 47, 560, 555, 3, 3, 285}, {33, 53, 560, 557, 4, 3, 315}, {38, 59, 560, 554, 5, 4, 345}};
        check("A1 twelve steps, the 2009 rows (ids, levels, runes, xp)", Arrays.deepEquals(want, W41Magic.LADDER) && W41Magic.NAMES.length == 12);
        boolean a2 = true; for (int i = 1; i < 12; i++) a2 &= W41Magic.LADDER[i][1] > W41Magic.LADDER[i - 1][1] && W41Magic.LADDER[i][6] > W41Magic.LADDER[i - 1][6];
        check("A2 levels and xp rise step by step", a2);
        check("A3 top(): 1->Wind Strike, 4->Wind Strike, 5->Water Strike, 16->Fire Strike, 17->Wind Bolt, 30->Earth Bolt, 58->Earth Blast, 59 and 99->Fire Blast",
                W41Magic.top(1) == 0 && W41Magic.top(4) == 0 && W41Magic.top(5) == 1 && W41Magic.top(16) == 3 && W41Magic.top(17) == 4 && W41Magic.top(30) == 6 && W41Magic.top(58) == 10 && W41Magic.top(59) == 11 && W41Magic.top(99) == 11);
        check("A4 names and ids", "Earth Bolt".equals(W41Magic.name(17)) && "Wind Strike".equals(W41Magic.name(1)) && "Fire Blast".equals(W41Magic.name(38)) && W41Magic.indexOf(99) == -1 && W41Magic.name(99).equals("spell 99"));
        check("A5 the engine's own spell classes for the four elements are in the jar (the rows above were read from them)", engineHas());

        // ---------------------------------------------------------------- B rows for the Brain
        check("B1 with a staff of fire the four old steps are spell()'s rows exactly",
                Arrays.equals(W41Magic.row(0, F), new int[]{1, 558, 1, 556, 1}) && Arrays.equals(W41Magic.row(3, F), new int[]{8, 558, 1, 556, 2})
                && Arrays.equals(W41Magic.row(7, F), new int[]{20, 562, 1, 556, 3}) && Arrays.equals(W41Magic.row(11, F), new int[]{38, 560, 1, 556, 4}));
        check("B2 wind bolt/blast are five numbers, water and earth spells seven (the element rune last)",
                Arrays.equals(W41Magic.row(4, F), new int[]{10, 562, 1, 556, 2}) && Arrays.equals(W41Magic.row(8, F), new int[]{24, 560, 1, 556, 3})
                && Arrays.equals(W41Magic.row(5, F), new int[]{14, 562, 1, 556, 2, 555, 2}) && Arrays.equals(W41Magic.row(6, F), new int[]{17, 562, 1, 556, 2, 557, 3})
                && Arrays.equals(W41Magic.row(1, F), new int[]{4, 558, 1, 556, 1, 555, 1}) && Arrays.equals(W41Magic.row(10, F), new int[]{33, 560, 1, 556, 3, 557, 4}));
        check("B3 no staff rune: fire strike asks for its fire runes; staff of air: air left out; index clamped",
                Arrays.equals(W41Magic.row(3, 0), new int[]{8, 558, 1, 556, 2, 554, 3}) && Arrays.equals(W41Magic.row(5, W41Magic.AIR), new int[]{14, 562, 1, 555, 2})
                && Arrays.equals(W41Magic.row(0, W41Magic.AIR), new int[]{1, 558, 1, 558, 1}) && W41Magic.row(-3, F)[0] == 1 && W41Magic.row(40, F)[0] == 38);
        check("B4 castCost: earth bolt 200+2*7+3*7=235, wind strike 14, air-staff wind strike 7 (the catalyst once), never 0",
                W41Magic.castCost(W41Magic.row(6, F), PRICE) == 235 && W41Magic.castCost(W41Magic.row(0, F), PRICE) == 14 && W41Magic.castCost(W41Magic.row(0, W41Magic.AIR), PRICE) == 7 && W41Magic.castCost(W41Magic.row(0, F), id -> 0) == 2);
        check("B5 castsHeld: the scarcest rune decides",
                W41Magic.castsHeld(W41Magic.row(6, F), held(562, 50, 556, 100, 557, 90)) == 30 && W41Magic.castsHeld(W41Magic.row(6, F), held(562, 50, 556, 100)) == 0 && W41Magic.castsHeld(W41Magic.row(4, F), held(562, 9, 556, 100)) == 9);

        // ---------------------------------------------------------------- C the pick
        IntUnaryOperator none = held();
        check("C1 budget pick by level: 30 -> Earth Bolt (40 x 235 = 9400 <= 9925); 9399 -> Water Bolt (40 x 228)", W41Magic.pick(30, F, none, 9925, PRICE) == 6 && W41Magic.pick(30, F, none, 9399, PRICE) == 5);
        check("C2 a small purse walks down to the strikes; nothing affordable = wind strike", W41Magic.pick(30, F, none, 2000, PRICE) == 3 && W41Magic.pick(30, F, none, 100, PRICE) == 0 && W41Magic.pick(99, F, none, 0, PRICE) == 0);
        check("C3 never above the level", W41Magic.pick(16, F, none, 1_000_000, PRICE) == 3 && W41Magic.pick(1, F, none, 1_000_000, PRICE) == 0 && W41Magic.pick(47, F, none, 1_000_000, PRICE) == 9 && W41Magic.pick(99, F, none, 1_000_000, PRICE) == 11);
        check("C4 runes held for 40 casts win over the budget (best held step first)",
                W41Magic.pick(60, F, held(558, 40, 556, 40), 1_000_000, PRICE) == 0 && W41Magic.pick(60, F, held(562, 40, 556, 80, 555, 80, 558, 40), 0, PRICE) == 5 && W41Magic.pick(60, F, held(562, 39, 556, 80, 555, 80), 0, PRICE) == 0);
        check("C5 bestCastable: the best step with one cast in hand, -1 with none, never above the level",
                W41Magic.bestCastable(60, F, held(558, 3, 556, 9, 557, 2)) == 3 && W41Magic.bestCastable(10, F, held(558, 3, 556, 9, 557, 2)) == 2 && W41Magic.bestCastable(60, F, none) == -1 && W41Magic.bestCastable(60, F, held(560, 1, 556, 4)) == 11);
        boolean c6 = true; for (int m = 1; m <= 99; m++) for (long b : new long[]{0, 500, 5_000, 50_000}) { int i = W41Magic.pick(m, F, none, b, PRICE); c6 &= i >= 0 && i <= W41Magic.top(m) && (i == 0 || 40 * W41Magic.castCost(W41Magic.row(i, F), PRICE) <= b); }
        check("C6 every level x budget: a step at or under the level, paid by the budget (or wind strike)", c6);

        // ---------------------------------------------------------------- D the batch count and the line
        int[] eb = W41Magic.row(6, F);
        check("D1 batchCasts: catalysts gone from the pack; 0 with no Magic xp; capped by the xp (a death takes runes too)",
                W41Magic.batchCasts(eb, 79, 12, 4000) == 67 && W41Magic.batchCasts(eb, 79, 12, 0) == 0 && W41Magic.batchCasts(eb, 79, 0, 195) == 10 && W41Magic.batchCasts(eb, 5, 9, 500) == 0 && W41Magic.batchCasts(new int[]{99, 1, 1, 1, 1}, 9, 0, 500) == 0);
        Pattern fire = Pattern.compile("^\\[Magic\\] ladder .+ cast [1-9]\\d* x (Wind|Water|Earth|Fire) (Strike|Bolt|Blast) \\(Magic \\d+, ");
        Pattern fresh = Pattern.compile("^\\[Magic\\] ladder .+ cast [1-9]\\d* x ((Water|Earth) (Strike|Bolt|Blast)|Wind (Bolt|Blast)) \\(");
        String l1 = W41Magic.batchLine("Re Rauzo", eb, 30, 67, "4000 xp, Out of runes."), l0 = W41Magic.batchLine("Bob7", eb, 30, 0, "0 xp, Died."), lf = W41Magic.batchLine("Bob7", W41Magic.row(3, F), 30, 5, "90 xp, x");
        check("D2 the batch line and the two fire regexes (a name with a space; a 0-cast batch does not count; an old step is not 'new')",
                l1.equals("[Magic] ladder Re Rauzo cast 67 x Earth Bolt (Magic 30, 4000 xp, Out of runes.)") && fire.matcher(l1).find() && fresh.matcher(l1).find() && !fire.matcher(l0).find() && fire.matcher(lf).find() && !fresh.matcher(lf).find());
        check("D3 oldStep: only train-5's four", W41Magic.oldStep(1) && W41Magic.oldStep(8) && W41Magic.oldStep(20) && W41Magic.oldStep(38) && !W41Magic.oldStep(4) && !W41Magic.oldStep(10) && !W41Magic.oldStep(17) && !W41Magic.oldStep(33));
        int b0 = W41Magic.batches, c0 = W41Magic.casts, n0 = W41Magic.newCasts; W41Magic.booked(17, 67); W41Magic.booked(8, 5);
        check("D4 counters and the hourly line", W41Magic.batches == b0 + 2 && W41Magic.casts == c0 + 72 && W41Magic.newCasts == n0 + 67 && W41Magic.BY_STEP[6] >= 67
                && Pattern.compile("^\\[W41\\] on=\\[(ladder)?\\] trips=\\d+ batches=\\d+ casts=\\d+ newTrips=\\d+ newCasts=\\d+ fallbacks=\\d+ capped=\\d+ planned=\\d+ hourGp=\\d+/\\d+ steps=(\\d+,){11}\\d+$").matcher(W41Magic.line()).find());

        // ---------------------------------------------------------------- E the fleet hour (the refused path)
        check("E1 hourRoom: up to the cap, not over, never a negative cost", W41Magic.hourRoom(0, 100, 100) && !W41Magic.hourRoom(1, 100, 100) && !W41Magic.hourRoom(0, -1, 100) && W41Magic.hourRoom(0, 0, 0));
        long cap = W41Magic.HOUR_CAP, t0 = 10_000_000L; int capped0 = W41Magic.capped; long pl0 = W41Magic.planned;
        boolean over = W41Magic.spend(t0, cap + 1);
        check("E2 spend: a buy over the hour (" + cap + " gp) is refused and counted, nothing booked", !over && W41Magic.capped == capped0 + 1 && W41Magic.planned == pl0 && W41Magic.hourGp == 0);
        boolean first = cap <= 0 || W41Magic.spend(t0 + 1, cap), second = W41Magic.spend(t0 + 2, 1), later = W41Magic.spend(t0 + 3_600_002L + 1, Math.min(cap, 1));
        check("E3 spend: the hour fills to the cap, then refuses; it opens again an hour after its first buy", first && !second && later && W41Magic.hourGp == Math.min(cap, 1));
        String rl = W41Magic.refusedLine("Re Rauzo", eb, 9400);
        check("E4 the refused line", Pattern.compile("^\\[Magic\\] ladder .+ refused: \\d+ gp of runes for Earth Bolt is over the fleet hour \\(\\d+/\\d+ gp\\)$").matcher(rl).find() && !fire.matcher(rl).find());
        check("E5 default cap 18,000 gp (w54 F16) an hour unless -Dbots.magic.ladder.perHour says otherwise", cap == Math.max(0, Long.getLong("bots.magic.ladder.perHour", 18_000L)));

        // ---------------------------------------------------------------- F the wiring, read from the source
        String sa = read(dir, "SmartAdventurers.java"), afk = read(dir, "AfkTasks.java"), w41 = read(dir, "W41Magic.java"), sf = read(dir, "SeedFire.java");
        check("F1 pickTripSpell: the ladder only behind the flag and a worn staff of fire, after the basic-staff rule",
                all(sa, "if (W41Magic.ON && w41Staff()) return w41Pick();") && sa.indexOf("if (W41Magic.ON && w41Staff()) return w41Pick();") > sa.indexOf("int[] pickTripSpell() {")
                && sa.indexOf("if (W41Magic.ON && w41Staff()) return w41Pick();") - sa.indexOf("int[] pickTripSpell() {") < 400 && sa.indexOf("if (W41Magic.ON && w41Staff()) return w41Pick();") < sa.indexOf("int top = 0, lvl = spell()[0];"));
        check("F2 supplyNeeds, equipSupplies, the restock, the shop fallback and the trip reset are each behind W41Magic.ON",
                all(sa, "if (W41Magic.ON && w41Staff()) w41Needs(s, casts, out);", "if (W41Magic.ON && style5() && w41Staff()) { s = w41Castable(s); tripSpell = s; }", "if (W41Magic.ON) w41Armed(castTrip && style5() && w41Staff() ? s : null);",
                        "int[] ts = W41Magic.ON && w41Staff() ? spell() : pickTripSpell();", "if (W41Magic.ON && !W41Magic.spend(System.currentTimeMillis(), cost)) continue;", "|| W41Magic.ON && W41Magic.isRune(b[0]);", "if (W41Magic.ON) w41Booked = false;"));
        check("F3 the third rune is read only from a seven-number row (which only W41Magic.row makes): runesCheck, castCost, the pack move, ready",
                all(sa, "|| s.length > 6 && bot.getInventory().getAmount(s[5]) < s[6])", "+ (s.length > 6 ? (long) Math.max(1, MarketBrain.value(s[5])) * s[6] : 0))", "for (int r : s.length > 6 ? new int[]{s[1], s[3], s[5]} : new int[]{s[1], s[3]})", "&& (s.length <= 6 || bot.getInventory().getAmount(s[5]) >= s[6]);")
                && !sa.contains("new int[7]") && count(sa, "W41Magic.row(") == 2);
        boolean f4 = true; int hooks = 0;
        int blockA = sa.indexOf("// ---- w41-magic"), blockB = sa.indexOf("/** W6 Magic: wears the basic staff (1379). */");
        String outside = sa.substring(0, blockA) + sa.substring(blockB);
        for (String ln : outside.split("\n")) { if (!ln.contains("w41") && !ln.contains("W41Magic")) continue; if (ln.contains("String w40j")) continue; hooks++; if (!ln.contains("W41Magic.ON") && !ln.contains("s.length > 6") && !ln.contains("static void w41TripEnd(")) { f4 = false; System.out.println("[TestW41Magic]   unguarded: " + ln.trim().substring(0, Math.min(120, ln.trim().length()))); } }
        check("F4 every w41 line outside the w41 block tests the flag or the row length (" + hooks + " lines)", f4 && blockA > 0 && blockB > blockA && hooks >= 9);
        check("F5 AfkTasks: the batch line is behind the flag, at the [StyleTrip] line", all(afk, "if (W41Magic.ON && p.isArtificial() && task.kind == Kind.FIGHT) try { SmartAdventurers.w41TripEnd(p, (int) (p.getSkills().getExperience(Skills.MAGIC) - startXp[Skills.MAGIC]), why); }") && count(afk, "W41Magic") == 1);
        String block = sa.substring(blockA, blockB);
        check("F6 no random draw anywhere in the ladder (W41Magic and the w41 block), nothing made: no rune is added there", !w41.contains("RNG") && !w41.contains("Random") && !block.contains("RNG") && !block.contains("Random") && !block.contains(".add(new Item") && !w41.contains("Item"));
        check("F7 the hourly line's timer starts only with the flag on", all(w41, "if (ON) try {", "new java.util.Timer(\"w41-magic\", true)"));
        check("F8 SPELL_TIERS and spell() are train-81's", all(sa, "static final int[][] SPELL_TIERS = {{38, 560, 1, 556, 4}, {20, 562, 1, 556, 3}, {8, 558, 1, 556, 2}, {1, 558, 1, 556, 1}};", "if (m >= 59) return new int[]{38, 560, 1, 556, 4};"));

        // ---------------------------------------------------------------- G the seed (-Dsmartbots.seed.fire=magic.ladder)
        SeedFire.Recipe r = SeedFire.find("magic.ladder");
        check("G1 the recipe exists under both names, once", r != null && r == SeedFire.find("bots.magic.ladder") && count(sf, "new Recipe(\"bots.magic.ladder\"") == 1);
        Fake t = new Fake(); t.coins = 120; String got = r == null ? "" : SeedFire.give(t, r);
        check("G2 give: Magic 30, a staff of fire in the bank, 40,000 coins, no runes (" + got.trim() + ")", t.level(Skills.MAGIC) == 30 && t.bank(1387) == 1 && t.coins == 40_000 && t.bk.size() == 1);
        Fake hi = new Fake(); hi.lv.put(Skills.MAGIC, 70); hi.coins = 90_000; hi.bk.put(1387, 2); if (r != null) SeedFire.give(hi, r);
        check("G3 give never lowers: Magic 70, 90,000 coins and two staves stay", hi.level(Skills.MAGIC) == 70 && hi.coins == 90_000 && hi.bank(1387) == 2);
        check("G4 the seeded state reaches a NEW step: Magic 30, budget (40,000-300)/4, chaos even at 200 gp -> Earth Bolt, 42 casts planned",
                W41Magic.pick(30, F, none, (40_000 - 300) / 4, PRICE) == 6 && !W41Magic.oldStep(W41Magic.LADDER[6][0]) && Math.max(40, Math.min(150, ((40_000 - 300) / 4) / 235)) == 42);
        check("G5 mageName is styleFor's MAGIC rule (source text) and picks by name, no share, no draw",
                all(sa, "int h = Math.floorMod(name.toLowerCase(Locale.ROOT).hashCode() * 31 + 7, 100);", "return h < 18 ? RANGED : h < 35 ? MAGIC : MELEE;")
                && all(sf, "int h = Math.floorMod(bot.toLowerCase(Locale.ROOT).hashCode() * 31 + 7, 100); return h >= 18 && h < 35;"));
        int mages = 0, bots = 2000; boolean g6 = r != null;
        for (int i = 0; i < bots && r != null; i++) { String n = "Bot" + i; boolean m = SeedFire.mageName(n); if (m) mages++; g6 &= SeedFire.chosen(n, r, 20) == m && SeedFire.chosen(n, r, 100) == m && !SeedFire.chosen(n, r, 0) && SeedFire.chosen(n.toUpperCase(), r, 20) == m; }
        check("G6 chosen: every mage name and only those (" + mages + " of " + bots + " names, about 17%), any case; share 0 = nobody; null safe", g6 && mages > bots * 12 / 100 && mages < bots * 22 / 100 && r != null && !SeedFire.chosen(null, r, 20));
        SeedFire.Recipe other = SeedFire.find("magic.anyStaff"); boolean g7 = other != null;
        for (int i = 0; i < 500 && other != null; i++) g7 &= SeedFire.chosen("Bot" + i, other, 20) == SeedFire.picked("Bot" + i, other.name, 20);
        check("G7 every other recipe is picked as before (anyStaff, 500 names)", g7 && all(sf, "if (!chosen(name, r, SHARE)) continue;"));
        String rawSeed = System.getProperty("smartbots.seed.fire");
        boolean asked = rawSeed != null && rawSeed.toLowerCase().contains("magic.ladder");
        boolean act = false; for (SeedFire.Recipe a : SeedFire.ACTIVE) if (a == r) act = true;
        check("G8 seed.fire=" + rawSeed + " allowed=" + Seed.ALLOWED + ": the recipe is active only when asked for on a farm world (active=" + act + ", unknown=" + SeedFire.UNKNOWN + ")",
                act == (asked && Seed.ALLOWED) && SeedFire.UNKNOWN.isEmpty() && (!asked || Seed.ALLOWED || !SeedFire.ON));

        System.out.println("[TestW41Magic] DONE " + pass + " pass, " + fail + " fail (ladder=" + W41Magic.ON + ", cap=" + W41Magic.HOUR_CAP + ", seed.fire=" + rawSeed + ", farm=" + Seed.ALLOWED + ")");
        if (fail > 0) System.exit(1);
    }

    static boolean engineHas() {
        try {
            for (String c : new String[]{"AirSpell", "WaterSpell", "EarthSpell", "FireSpell"}) Class.forName("content.global.skill.magic.modern." + c, false, TestW41Magic.class.getClassLoader());
            return true;
        } catch (Throwable t) { System.out.println("[TestW41Magic]   " + t); return false; }
    }
}
