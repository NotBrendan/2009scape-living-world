package content.custom;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w194 (-Dbots.craft.w62low.far, default off, needs -Dbots.craft.w62low + -Dbots.craft.amulets; the test notes). Plain java:
 *   java -cp "<build>;server.jar" content.custom.TestW194CraftFar <addons-src>/content/custom
 * Run bare (off) and with amulets + w62low (+ w62low.buy) + w62low.far (on). Off pins the low suffix byte for byte; the pure rules
 * (route table, legs, gate rule, far hour cap, leg stepping, by= counts) are called; the W95CraftLow wiring is read from the source.
 * Units 1-7 of design section 3.7.
 */
public final class TestW194CraftFar {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW194CraftFar] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static void reset() {
        W194CraftFar.runs = 0; W194CraftFar.made = 0; W194CraftFar.gaveUp = 0; W194CraftFar.skipCap = 0; W194CraftFar.noRoute = 0;
        java.util.Arrays.fill(W194CraftFar.BY, 0); W194CraftFar.hourStart = 0; W194CraftFar.hourRuns = 0; W194CraftFar.FAR.clear();
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        boolean amulets = Boolean.getBoolean("bots.craft.amulets"), low = Boolean.getBoolean("bots.craft.w62low"), asked = Boolean.getBoolean("bots.craft.w62low.far");
        boolean on = amulets && low && asked;
        PrintStream out0 = System.out; ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true, "UTF-8"));
        boolean wOn;
        try { wOn = W194CraftFar.ON; } finally { System.setOut(out0); }
        String init = buf.toString("UTF-8");
        System.out.println("[TestW194CraftFar] flags: amulets=" + amulets + " w62low=" + low + " w62low.buy=" + Boolean.getBoolean("bots.craft.w62low.buy") + " w62low.far=" + asked);

        // ---------------------------------------------------------------- flag, init, hourly line (unit 5)
        check("F1 ON = amulets && w62low && w62low.far (default off)", wOn == on);
        check("F2 class init: silent unless far is asked without the w95 lever (one why line)", asked && !(amulets && low) ? count(init, "[W194] w62low.far asked") == 1 : !init.contains("[W194]"));
        String pinned = " low=runs:" + W95CraftLow.runs + ",made:" + W95CraftLow.made + ",supplied:" + W95CraftLow.supplied + ",spent:" + W95CraftLow.spent
                + ",valueIn:" + W95CraftLow.valueIn + ",valueOut:" + W95CraftLow.valueOut + ",gaveUp:" + W95CraftLow.gaveUps
                + ",skip:far:" + W95CraftLow.skipFar + ",none:" + W95CraftLow.skipNone + ",poor:" + W95CraftLow.skipPoor + ",cap:" + W95CraftLow.skipCap + ",kit:" + W95CraftLow.skipKit
                + (W112CraftBuy.ON ? W112CraftBuy.tail() : "");
        String tl = W95CraftLow.tail();
        String farTail = " far=runs:0,made:0,gaveUp:0,skip:cap:0,noRoute:0 by=Draynor:0,VarrockW:0,GE:0,other:0";
        check("F3 off: the low suffix (w95 + w112) is byte-identical; on: exactly the far text appended last", on ? tl.equals(pinned + farTail) : tl.equals(pinned) && !tl.contains(" far="));
        check("F4 W62 hour line: far= only when ON, flags= stays last", W62Amulets.hourLine().contains(" far=runs:") == on && W62Amulets.hourLine().endsWith(amulets ? "flags=A" : "flags=-"));
        check("F5 default farPerHour 3 (knob bots.craft.w62low.farPerHour)", Integer.getInteger("bots.craft.w62low.farPerHour") != null || W194CraftFar.PER_HOUR == 3);
        String sl0 = W95CraftLow.startLine("Bot1", 9, 1, null, 6, 0, 0, 0);
        check("F6 startLine unchanged; far suffix = ' far from Draynor 135' (design 3.4 form)", sl0.equals("[W62] low Bot1 -> 9 x gold necklace at the furnace null, Crafting 6 (own)")
                && W194CraftFar.startSuffix(W194CraftFar.ROWS[0], 3092, 3245).equals(" far from Draynor 135"));

        // ---------------------------------------------------------------- unit 1: route table
        int[][] routed = {{3092, 3245}, {3185, 3438}, {3165, 3487}};
        boolean r1 = true;
        for (int i = 0; i < 3; i++) { W194CraftFar.Row r = W194CraftFar.route(routed[i][0], routed[i][1], 0); r1 &= r == W194CraftFar.ROWS[i]; }
        r1 &= W194CraftFar.ROWS[0].furnace == 0 && W194CraftFar.ROWS[1].furnace == 2 && W194CraftFar.ROWS[2].furnace == 2;
        check("U1a route: Draynor -> Lumbridge (0), Varrock west -> Edgeville (2), GE -> Edgeville (2)", r1);
        int[][] none = {{3270, 3167}, {3094, 3492}, {2946, 3370}, {3012, 3356}, {3253, 3421}, {2809, 3441}};
        boolean r2 = W194CraftFar.route(3092, 3245, 1) == null;
        for (int[] t : none) r2 &= W194CraftFar.route(t[0], t[1], 0) == null;
        check("U1b route: Al Kharid, Edgeville, Falador W+E, Varrock east, Catherby and any upper plane -> null", r2);

        // ---------------------------------------------------------------- unit 2: legs + gate rule; furnace table
        int[][] ft = W62Amulets.furnaceTiles();
        boolean l1 = true, g1 = true; double worst = 0;
        for (W194CraftFar.Row r : W194CraftFar.ROWS) {
            l1 &= ft[r.furnace][0] == r.fx && ft[r.furnace][1] == r.fy && r.furnace != 3;
            int px = r.bx, py = r.by;
            for (int[] w : r.via) { double d = Math.hypot(w[0] - px, w[1] - py); worst = Math.max(worst, d); l1 &= d <= 40; g1 &= !(w[0] > 3268 && w[1] < 3330); px = w[0]; py = w[1]; }
            double d = Math.hypot(r.fx - px, r.fy - py); worst = Math.max(worst, d); l1 &= d <= 40;
        }
        check("U2a every leg (bank -> waypoints -> furnace) <= 40 tiles, furnace index matches AfkTasks, never Al Kharid; worst " + Math.round(worst), l1);
        check("U2b gate rule: no waypoint east of x 3268 south of y 3330", g1);
        check("U2c Draynor and Varrock west really are far (no furnace within FURNACE_MAX)",
                W62Amulets.nearest(3092, 3245, 0, ft, W62Amulets.FURNACE_MAX) < 0 && W62Amulets.nearest(3185, 3438, 0, ft, W62Amulets.FURNACE_MAX) < 0);

        W194CraftFar.Row geRow = W194CraftFar.ROWS[2]; double geWorst = 0; int geTiles = 0;
        for (int x = 3165 - 30; x <= 3165 + 30; x++) for (int y = 3487 - 30; y <= 3487 + 30; y++) {
            if (Math.hypot(x - 3165, y - 3487) > 30 || Math.hypot(x - 3108, y - 3500) <= 60) continue; // admitted GE disc: atBank (30) and no furnace in reach
            if (W194CraftFar.route(x, y, 0) != geRow) { geWorst = 999; continue; }
            geTiles++; geWorst = Math.max(geWorst, Math.hypot(x - geRow.via[0][0], y - geRow.via[0][1]));
        }
        check("U2d GE first leg (review fix 1): every admitted GE tile (within 30, over 60 from Edgeville; " + geTiles + ") is <= 40 from via[0]; worst " + Math.round(geWorst)
                + "; east 3195,3487 and north-east 3186,3508 included", geTiles > 0 && geWorst <= 40
                && Math.hypot(3195 - geRow.via[0][0], 3487 - geRow.via[0][1]) <= 40 && Math.hypot(3186 - geRow.via[0][0], 3508 - geRow.via[0][1]) <= 40);

        // ---------------------------------------------------------------- unit 3: GE inside 60 never reaches route()
        boolean ge = true;
        for (int dx = -30; dx <= 30; dx += 3) for (int dy = -30; dy <= 30; dy += 3) {
            int x = 3165 + dx, y = 3487 + dy;
            if (Math.hypot(x - 3108, y - 3500) <= 60) ge &= W62Amulets.nearest(x, y, 0, ft, W62Amulets.FURNACE_MAX) == 2;
        }
        check("U3 GE: every tile within 60 of the Edgeville furnace has fi = 2 first (route() not asked)", ge);

        // ---------------------------------------------------------------- unit 4: far hour cap
        reset();
        boolean c = true;
        for (int i = 0; i < 3; i++) { c &= W194CraftFar.capOk(10_000_000L + i, 3); W194CraftFar.capUse(); }
        boolean c4 = W194CraftFar.capOk(10_000_010L, 3), c5 = W194CraftFar.capOk(10_000_000L + 3_599_999L, 3), c6 = W194CraftFar.capOk(13_600_000L, 3);
        reset();
        check("U4 farPerHour: 3 allowed, the 4th refused, still refused at 3 599 999 ms, window resets at 3 600 000 ms", c && !c4 && !c5 && c6);

        // ---------------------------------------------------------------- unit 7 (+ admit): by= counter, noRoute, skip:cap
        W194CraftFar.Row a1 = W194CraftFar.admit(3094, 3247, 0, 20_000_000L);
        W194CraftFar.Row a2 = W194CraftFar.admit(3253, 3421, 0, 20_000_001L);
        W194CraftFar.Row a3 = W194CraftFar.admit(3170, 3480, 0, 20_000_002L);
        for (int i = 0; i < W194CraftFar.PER_HOUR; i++) W194CraftFar.capUse(); // fill the hour at the knob (bots.craft.w62low.farPerHour; the flags-on list sets 6), not a fixed 3
        W194CraftFar.Row a4 = W194CraftFar.admit(3185, 3438, 0, 20_000_003L);
        String t7 = W194CraftFar.tail();
        reset();
        check("U7 by=: Draynor counts Draynor, Varrock east counts other (noRoute), GE counts GE, over the cap counts skip:cap: " + t7,
                a1 == W194CraftFar.ROWS[0] && a2 == null && a3 == W194CraftFar.ROWS[2] && a4 == null
                && t7.equals(" far=runs:0,made:0,gaveUp:0,skip:cap:1,noRoute:1 by=Draynor:1,VarrockW:1,GE:1,other:1"));

        // ---------------------------------------------------------------- unit 6: leg stepping, end
        W37Craft.Run run = new W37Craft.Run();
        W194CraftFar.Far f = W194CraftFar.start(run, W194CraftFar.ROWS[0]);
        int s0 = W194CraftFar.step(f, 3092, 3245), l0 = f.leg;
        int s1 = W194CraftFar.step(f, 3124 + 7, 3251), s2 = W194CraftFar.step(f, 3124 + 6, 3251), l2 = f.leg;
        int s3 = W194CraftFar.step(f, 3156, 3255); W194CraftFar.step(f, 3188, 3257); W194CraftFar.step(f, 3220, 3257);
        int s4 = W194CraftFar.step(f, 3220, 3257), s5 = W194CraftFar.step(null, 3220, 3257);
        boolean had = W194CraftFar.of(run) == f && W194CraftFar.runs == 1 && W194CraftFar.hourRuns == 1;
        W194CraftFar.end(run, 9, true); boolean gone = W194CraftFar.of(run) == null && W194CraftFar.made == 9 && W194CraftFar.gaveUp == 1;
        W194CraftFar.end(run, 5, false); boolean twice = W194CraftFar.made == 9;
        W194CraftFar.end(new W37Craft.Run(), 4, true); boolean other = W194CraftFar.made == 9 && W194CraftFar.gaveUp == 1;
        reset();
        check("U6a leg stepping: walk (0) until <= 6 tiles, then leg++ (1); after the last waypoint -1 (furnace walk); no state -1",
                s0 == 0 && l0 == 0 && s1 == 0 && s2 == 1 && l2 == 1 && s3 == 1 && s4 == -1 && s5 == -1 && f.leg == 4);
        check("U6b start keeps state + uses the cap; end drops it once, counts made/gaveUp; a near run's end counts nothing", had && gone && twice && other);

        // ---------------------------------------------------------------- wiring (source): off byte-identical, S_BACK, clicks reset
        String src = read(dir, "W95CraftLow.java"), fs = read(dir, "W194CraftFar.java"), fc = fs.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\r\\n]*", "");
        check("W1 plan: far only behind W194CraftFar.ON, else skipFar++ and return null as before",
                src.contains("if (fi < 0) { far = W194CraftFar.ON ? W194CraftFar.admit(at.getX(), at.getY(), at.getZ(), now) : null; if (far == null) { skipFar++; return null; } fi = far.furnace; }")
                && src.contains("if (far != null) W194CraftFar.start(r, far);")
                && src.contains("+ (far != null ? W194CraftFar.startSuffix(far, at.getX(), at.getY()) : \"\"));")
                && src.contains("(W112CraftBuy.ON ? W112CraftBuy.tail() : \"\") + (W194CraftFar.ON ? W194CraftFar.tail() : \"\")"));
        check("W2 tick: waypoint walk behind ON, clicks reset on a leg, give-up names the far waypoint; S_BACK ends at once for a far run",
                src.contains("if (W194CraftFar.ON) { // w194") && src.contains("if (st == 1) { x.clicks = 0; return; }")
                && src.contains("end(b, true, \"could not reach the far waypoint \" + to)")
                && src.contains("if (W194CraftFar.ON && W194CraftFar.of(r) != null) { end(b, false, \"\"); return; }")
                && src.contains("if (W194CraftFar.ON) W194CraftFar.end(r, made1, gaveUp);"));
        check("W3 every W194CraftFar use in W95CraftLow is behind ON or far != null (15 refs, 5 ON reads)", count(src, "W194CraftFar.") == 15 && count(src, "W194CraftFar.ON") == 5);
        check("M1 money: no pay, consume, supply, take, shop or mint in W194CraftFar; W95CraftLow's money sites unchanged", count(fc, "Ledger") == 0 && count(fc, "Wallet") == 0
                && count(fc, "take(") == 0 && count(fc, "shop") == 0 && count(src, "W37Craft.take(") == 2 && count(src, "W62Amulets.sell(") == 1 && count(src, "Ledger.consume(") == 0);
        check("M2 no engine import, no RNG, CRLF", !fs.contains("import core.") && !fs.contains("Random") && !fs.contains("nextInt(")
                && fs.contains("\r\n") && !fs.replace("\r\n", "").contains("\n") && !src.replace("\r\n", "").contains("\n"));

        System.out.println("[TestW194CraftFar] RESULT " + (fail == 0 ? "PASS" : "FAIL") + " pass=" + pass + " fail=" + fail + " flags=" + (on ? "on" : "off"));
        if (fail > 0) System.exit(1);
    }
}
