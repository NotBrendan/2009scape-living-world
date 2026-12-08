package content.custom;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * item track w148 price-base boot repair (-Dprices.baseRepair, knob -Dprices.baseGuardPct; both default off/0;
 * the test notes). Plain java (no world, no GEDB: the guide store is a map):
 *   java -cp "<build>;server.jar" content.custom.TestW148BaseRepair <addons-src>/content/custom
 * Run bare (flags off) and with -Dprices.baseRepair=true -Dprices.baseGuardPct=50.
 */
public final class TestW148BaseRepair {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW148BaseRepair] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }

    static final int[] BONES = {526, 530, 532, 534, 536, 2859, 3125, 4812};
    static final int[][] SET1 = {{199, 50}, {201, 250}, {203, 115}, {205, 115}, {207, 1214}, {209, 860}, {211, 453}, {213, 334}, {215, 232},
            {217, 86}, {2485, 115}, {1739, 250}, {1741, 255}, {1743, 260}, {1793, 15}, {2347, 13}, {4287, 58}, {4289, 60}, {9377, 2}};

    /** In-memory price_index. */
    static final class MapGuides implements PriceDrift.Guides {
        final Map<Integer, Integer> rows = new TreeMap<>(); int writes;
        public Map<Integer, Integer> read(Set<Integer> ids) { Map<Integer, Integer> m = new HashMap<>(); for (int id : ids) if (rows.containsKey(id)) m.put(id, rows.get(id)); return m; }
        public int write(Map<Integer, Integer> u) { writes++; int n = 0; for (Map.Entry<Integer, Integer> e : u.entrySet()) if (rows.containsKey(e.getKey())) { rows.put(e.getKey(), e.getValue()); n++; } return n; }
        public int lowSells(Map<Integer, Integer> floor) { return 0; }
    }

    static Map<Integer, Integer> readJson(File f) throws Exception {
        Map<Integer, Integer> m = new TreeMap<>();
        org.json.simple.JSONObject j = (org.json.simple.JSONObject) new org.json.simple.parser.JSONParser().parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        for (Object k : j.keySet()) m.put(Integer.parseInt(String.valueOf(k)), ((Number) j.get(k)).intValue());
        return m;
    }
    @SuppressWarnings("unchecked")
    static void writeJson(File f, Map<Integer, Integer> m) throws Exception {
        org.json.simple.JSONObject j = new org.json.simple.JSONObject(); for (Map.Entry<Integer, Integer> e : m.entrySet()) j.put(String.valueOf(e.getKey()), e.getValue());
        Files.write(f.toPath(), j.toJSONString().getBytes(StandardCharsets.UTF_8));
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean on = Boolean.getBoolean("prices.baseRepair"); int pct = Integer.getInteger("prices.baseGuardPct", 0);
        System.out.println("[TestW148BaseRepair] flags: baseRepair=" + on + " baseGuardPct=" + pct);
        check("F1 PriceDrift.REPAIR / GUARD_PCT follow their properties (defaults off / 0)", PriceDrift.REPAIR == on && PriceDrift.GUARD_PCT == pct);

        // F2 wiring (source): repair only behind the flag, after load; both adoption sites go through guardBase
        String pd = new String(Files.readAllBytes(Paths.get(dir, "PriceDrift.java")), StandardCharsets.UTF_8);
        String mb = new String(Files.readAllBytes(Paths.get(dir, "MarketBrain.java")), StandardCharsets.UTF_8);
        int ld = pd.indexOf("        load();"), rp = pd.indexOf("if (REPAIR) repair();"), tm = pd.indexOf("@Override public void run() { try { drift();");
        check("F2 startup: load(), then 'if (REPAIR) repair();', then the drift timer", ld > 0 && rp > ld && tm > rp);
        check("F3 drift() adopts a new base through guardBase", pd.contains("if (base == null) { base = guardBase(id, cur); BASE.put(id, base); newBase = true; }"));
        check("F4 MarketBrain.botRef adopts a new base through guardBase", mb.contains("if (base == null) { v = PriceDrift.guardBase(id, v); PriceDrift.BASE.put(id, v); PriceDrift.saveSoon(); return v; }"));

        // R1 the shipped repair file: Set 1, 19 ids, the 8 bone ids held back
        File tmp = Files.createTempDirectory("w148").toFile();
        File empty = new File(tmp, "empty"); empty.mkdirs();
        Map<Integer, Integer> rep = PriceDrift.repairFile(empty);
        boolean same = rep.size() == SET1.length; for (int[] s : SET1) same &= Integer.valueOf(s[1]).equals(rep.get(s[0]));
        boolean noBone = true; for (int b : BONES) noBone &= !rep.containsKey(b);
        check("R1 shipped price-base-repair.json = Set 1 (" + rep.size() + " ids, values as the design)", same);
        check("R2 no bone id in the repair file (set 2 held back)", noBone);

        // G guard floor (flag-independent helper) and the flag gate
        check("G1 guardWith: 1 under 50% of 1214 -> 1214", PriceDrift.guardWith(1, 1214, 50) == 1214);
        check("G2 guardWith: 606 (49.9%) -> 1214, 607 (50.0%) kept, 900 kept", PriceDrift.guardWith(606, 1214, 50) == 1214 && PriceDrift.guardWith(607, 1214, 50) == 607 && PriceDrift.guardWith(900, 1214, 50) == 900);
        check("G3 guardWith: pct 0, unknown id, or a true value <= 2 -> unchanged", PriceDrift.guardWith(1, 1214, 0) == 1 && PriceDrift.guardWith(1, null, 50) == 1 && PriceDrift.guardWith(1, 2, 50) == 1);

        // C the repair core on a temp eco dir
        File eco = new File(tmp, "eco"); eco.mkdirs();
        PriceDrift.BASE.clear();
        for (int[] s : SET1) PriceDrift.BASE.put(s[0], 1);
        PriceDrift.BASE.put(199, 50);      // already right: untouched
        PriceDrift.BASE.remove(1739);      // no base: the repair skips it (the guard covers its adoption)
        for (int b : BONES) PriceDrift.BASE.put(b, 1);
        PriceDrift.BASE.put(401, 2); PriceDrift.BASE.put(995, 1);
        Map<Integer, Integer> before = new TreeMap<>(PriceDrift.BASE);
        File pf = new File(eco, "price-base.json"); writeJson(pf, before);
        String pfBefore = new String(Files.readAllBytes(pf.toPath()), StandardCharsets.UTF_8);
        MapGuides g = new MapGuides();
        for (int[] s : SET1) g.rows.put(s[0], 1);
        g.rows.remove(211);                // no guide row (not Exchange-tradeable): no row added, base left alone
        g.rows.put(213, 400);              // guide already over 0.70 x 334: kept
        for (int b : BONES) g.rows.put(b, 1);
        Map<Integer, Integer> guidesBefore = new TreeMap<>(g.rows);
        Runnable saver = () -> { try { writeJson(pf, new TreeMap<>(PriceDrift.BASE)); } catch (Exception e) { throw new RuntimeException(e); } };

        boolean loaded = PriceDrift.LOADED;
        PriceDrift.LOADED = false;
        Set<Integer> none = PriceDrift.repairWith(eco, rep, g, saver);
        check("C0 base file not read (LOADED false): nothing repaired, no guide written", none.isEmpty() && g.writes == 0 && PriceDrift.BASE.equals(before));
        PriceDrift.LOADED = true;

        Set<Integer> done = PriceDrift.repairWith(eco, rep, g, saver);
        int expect = 0; for (int[] s : SET1) if (s[1] > 2 && s[0] != 199 && s[0] != 1739 && s[0] != 211) expect++;
        check("C1 repaired " + done.size() + " ids (expect " + expect + ": Set 1 minus 199 already right, 1739 no base, 211 no guide row, 9377 true value 2)", done.size() == expect && !done.contains(211));
        boolean onlySet1 = true; for (Map.Entry<Integer, Integer> e : PriceDrift.BASE.entrySet()) if (!done.contains(e.getKey()) && !e.getValue().equals(before.get(e.getKey()))) onlySet1 = false;
        boolean bonesKept = true; for (int b : BONES) bonesKept &= PriceDrift.BASE.get(b) == 1 && g.rows.get(b) == 1;
        check("C2 only the repaired ids changed base (bones, 401, 995, 199, 211, 9377 untouched; 1739 still absent)", onlySet1 && bonesKept && PriceDrift.BASE.get(9377) == 1 && PriceDrift.BASE.get(211) == 1 && !PriceDrift.BASE.containsKey(1739) && PriceDrift.BASE.get(199) == 50);
        boolean basesOk = true; for (int id : done) basesOk &= PriceDrift.BASE.get(id).equals(rep.get(id));
        check("C3 each repaired base = its repair-file value", basesOk);
        boolean guidesOk = true; for (int id : done) if (id != 213) guidesOk &= g.rows.get(id).equals(rep.get(id));
        check("C4 guides moved with the bases, 213 guide 400 kept (>= floor 234), no row added for 211", guidesOk && g.rows.get(213) == 400 && !g.rows.containsKey(211) && g.writes == 1);
        check("C5 price-base.json saved with the repaired bases", readJson(pf).equals(new TreeMap<>(PriceDrift.BASE)));
        File bak = new File(eco, "price-base.json.bak-repair"), ib = new File(eco, "price-index-before-repair.json");
        check("C6 backups written: price-base.json.bak-repair = the file before, price-index-before-repair.json present",
                bak.exists() && pfBefore.equals(new String(Files.readAllBytes(bak.toPath()), StandardCharsets.UTF_8)) && ib.exists());
        Map<Integer, Integer> rb = readJson(ib);
        boolean rbOk = rb.keySet().equals(done); for (int id : done) rbOk &= rb.get(id).equals(guidesBefore.get(id));
        check("C7 rollback file holds the old guide of every repaired id, and only those", rbOk);

        // I idempotent on a second boot
        Map<Integer, Integer> base1 = new TreeMap<>(PriceDrift.BASE), rows1 = new TreeMap<>(g.rows); int w1 = g.writes;
        long bakT = bak.lastModified(); String ibS = new String(Files.readAllBytes(ib.toPath()), StandardCharsets.UTF_8);
        Set<Integer> again = PriceDrift.repairWith(eco, rep, g, saver);
        check("I1 second boot: nothing repaired, no guide written, bases and guides unchanged", again.isEmpty() && g.writes == w1 && PriceDrift.BASE.equals(base1) && g.rows.equals(rows1));
        check("I2 second boot: backups not overwritten", bak.lastModified() == bakT && ibS.equals(new String(Files.readAllBytes(ib.toPath()), StandardCharsets.UTF_8)));

        // B rollback (design section 5): bak over price-base.json, guide rows from the before file
        Files.copy(bak.toPath(), pf.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        for (Map.Entry<Integer, Integer> e : rb.entrySet()) if (e.getValue() < 0) g.rows.remove(e.getKey()); else g.rows.put(e.getKey(), e.getValue());
        check("B1 rollback restores price-base.json and price_index exactly", readJson(pf).equals(before) && g.rows.equals(guidesBefore));

        // O flag gate: with the flag off guardBase is the identity even with REPAIR_TO filled (repairWith filled it above)
        if (!on) {
            boolean id = true; for (int[] s : SET1) id &= PriceDrift.guardBase(s[0], 1) == 1;
            check("O1 flag off: guardBase(id, v) == v for every Set 1 id (adoption identical to today)", id);
        } else {
            int want = pct > 0 ? 1214 : 1;
            check("O2 flag on (pct " + pct + "): guardBase(207, 1) = " + PriceDrift.guardBase(207, 1) + " (expect " + want + "); guardBase(536, 1) = 1 (bones not in set 1)",
                    PriceDrift.guardBase(207, 1) == want && PriceDrift.guardBase(536, 1) == 1);
        }
        PriceDrift.LOADED = loaded; PriceDrift.BASE.clear();
        System.out.println("[TestW148BaseRepair] TOTAL pass " + pass + " fail " + fail);
        if (fail > 0) System.exit(1);
    }
}
