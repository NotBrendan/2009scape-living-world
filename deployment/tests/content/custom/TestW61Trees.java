package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w61-trees-fire (the test notes): -Dbots.farming.trees2fire.fix1 (with -Dbots.farming.trees2fire), default off.
 *   java -cp "<build>;server.jar" content.custom.TestW61Trees <addons-src>/content/custom
 * Run it bare (flags off) and with -Dbots.farming.trees2fire=true -Dbots.farming.trees2fire.fix1=true. The pure rules (W61Trees)
 * are executed; the wiring (SmartAdventurers / AfkTasks cannot class-init outside a world) is read from the source.
 */
public final class TestW61Trees {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW61Trees] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static final long MIN = 60_000L, H = 60 * MIN;

    /** Every line naming W61 starts behind W61Trees.FIX (or is a comment). */
    static boolean gated(String src, String... okStarts) {
        for (String line : src.split("\n")) {
            String t = line.trim();
            if (!(t.contains("W61Trees.") || t.contains("W61Hooks.") || t.contains("w61End")) || t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue;
            boolean ok = false;
            for (String s : okStarts) if (t.startsWith(s)) ok = true;
            if (!ok) { System.out.println("[TestW61Trees] ungated: " + t.substring(0, Math.min(140, t.length()))); return false; }
        }
        return true;
    }

    /** Share of trip ends (shift 2-5 h uniform, trip end uniform in the shift) at which an oak's in-shift check fits, with a stretch. */
    static double oakFitShare(long stretchMs) {
        long grow = W36Silent.checkDue(true, false, 0, W8Polish.TREE_ROWS[0][3]);
        int ok = 0, all = 0;
        for (int l = 0; l <= 300; l++) {
            long len = 2 * H + l * 36_000L; // 2 h .. 5 h
            for (int k = 0; k < 100; k++) {
                long now = len * k / 100, end = len;
                all++;
                if (W61Trees.stretchTo(now, now + grow, end, stretchMs) >= 0) ok++;
            }
        }
        return ok / (double) all;
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sa = read(dir, "SmartAdventurers.java"), at = read(dir, "AfkTasks.java");
        boolean t2 = Boolean.getBoolean("bots.farming.trees2fire"), f1 = Boolean.getBoolean("bots.farming.trees2fire.fix1");
        System.out.println("[TestW61Trees] flags: trees2fire=" + t2 + " fix1=" + f1);

        // ---------------------------------------------------------------- flag
        check("F1 FIX needs trees2fire AND fix1 (default off)", W61Trees.FIX == (t2 && f1));
        check("F2 defaults: radius 180, 2 extra seats, stretch 120 min",
                W61Trees.PLANT_R2 == Integer.getInteger("bots.farming.trees2fire.fix1.radius", 180) && W61Trees.EXTRA_SEATS == Integer.getInteger("bots.farming.trees2fire.fix1.seats", 2)
                        && W61Trees.STRETCH_MIN == Integer.getInteger("bots.farming.trees2fire.fix1.stretchMin", 120));

        // ---------------------------------------------------------------- nest: the seed and who keeps it
        check("N1 with the save off a nest holds an acorn (willow/apple never fit a shift), with the save on its own seed",
                W61Trees.wantSeed(false, W36Silent.WILLOW_SEED) == W36Silent.ACORN && W61Trees.wantSeed(false, W36Silent.APPLE_SEED) == W36Silent.ACORN
                        && W61Trees.wantSeed(false, W36Silent.ACORN) == W36Silent.ACORN && W61Trees.wantSeed(true, W36Silent.WILLOW_SEED) == W36Silent.WILLOW_SEED
                        && W61Trees.wantSeed(false, 0) == 0);
        check("N2 row levels: oak 15, willow 30, apple 27, unknown 0",
                W61Trees.needLevel(5312) == 15 && W61Trees.needLevel(5313) == 30 && W61Trees.needLevel(5283) == 27 && W61Trees.needLevel(1511) == 0);
        long willowDue = W36Silent.checkDue(true, false, 0, W8Polish.TREE_ROWS[1][3]) , appleDue = W36Silent.checkDue(true, false, 0, W8Polish.FRUIT_ROWS[0][3]);
        check("N3 why: a willow check (310 min) misses a 5-h shift unstretched, an apple even stretched",
                willowDue > 5 * H && appleDue > 7 * H && W61Trees.stretchTo(0, willowDue, 5 * H, 0) == -1 && W61Trees.stretchTo(0, appleDue, 5 * H, 120 * MIN) == -1);
        boolean[] near = {false, false, true, false};
        check("N4 the finder keeps it when it can plant it", W61Trees.pickTaker(new int[]{20, 40, 16, 1}, new int[]{0, 0, 0, 0}, near, 15, 3) == 0);
        check("N5 a finder under 15: the taker near a site first, though another has more Farming", W61Trees.pickTaker(new int[]{10, 40, 16, 1}, new int[]{0, 0, 0, 0}, near, 15, 3) == 2);
        check("N6 no taker near: the highest Farming", W61Trees.pickTaker(new int[]{10, 40, 16, 30}, new int[]{0, 0, 0, 0}, new boolean[4], 15, 3) == 1);
        check("N7 the own cap counts (a full finder / a full taker is skipped)", W61Trees.pickTaker(new int[]{20, 40, 16, 1}, new int[]{3, 3, 0, 0}, near, 15, 3) == 2
                && W61Trees.pickTaker(new int[]{20, 10}, new int[]{3, 0}, new boolean[2], 15, 3) == -1);
        check("N8 nobody can plant it: -1 (the finder keeps the seed)", W61Trees.pickTaker(new int[]{5, 14, 1}, new int[3], new boolean[3], 15, 3) == -1
                && W61Trees.pickTaker(new int[0], new int[0], new boolean[0], 15, 3) == -1 && W61Trees.pickTaker(new int[]{50}, new int[1], new boolean[1], 0, 3) == -1);
        int base = 1000;
        check("N9 one new nest is routed once", W61Trees.nestNew(base + 1) && !W61Trees.nestNew(base + 1) && W61Trees.nestNew(base + 2) && !W61Trees.nestNew(base));

        // ---------------------------------------------------------------- coin conservation of the nest move (no buy path is added)
        // banks {finder, taker}: the nest's seed (made by W36Silent, a designed source) leaves the finder and an acorn reaches the taker;
        // wallets, the OFFLINE queue and bot stock are not touched by the route (no Ledger / Wallet call in W61Hooks).
        long[] wallets = {12_345, 6_789}; long offline = 0, stock = 0; long before = wallets[0] + wallets[1] + offline + stock;
        int[] seeds = {1, 0}; // the finder's bank after w36Nest
        int t = W61Trees.pickTaker(new int[]{10, 25}, new int[]{0, 0}, new boolean[]{false, true}, 15, 3);
        if (W61Trees.FIX && t > 0) { seeds[0]--; seeds[t]++; }
        long after = wallets[0] + wallets[1] + offline + stock;
        check("C1 coins conserved across the route (flags " + (W61Trees.FIX ? "on: moved" : "off: kept") + "), one seed in, one seed out",
                before == after && seeds[0] + seeds[1] == 1 && (W61Trees.FIX ? seeds[1] == 1 : seeds[0] == 1));
        String hooks = read(dir, "W61Hooks.java") + read(dir, "W61Trees.java");
        check("C2 the fix code never moves coins or touches bot stock", !hooks.contains("Ledger.") && !hooks.contains("Wallet") && !hooks.contains("MarketBrain.") && !hooks.contains("RNG."));

        // ---------------------------------------------------------------- seat and fit
        check("S1 an extra seat only for a seed owner, at most EXTRA above the cap",
                W61Trees.extraSeat(8, 8, 2, true) && W61Trees.extraSeat(9, 8, 2, true) && !W61Trees.extraSeat(10, 8, 2, true) && !W61Trees.extraSeat(3, 8, 2, false) && !W61Trees.extraSeat(8, 8, 0, true));
        long now = 10 * H, oakDue = W36Silent.checkDue(true, false, now, W8Polish.TREE_ROWS[0][3]);
        check("S2 the oak's in-shift check is 230 min", oakDue - now == 230 * MIN);
        check("S3 fits already: the shift end is kept", W61Trees.stretchTo(now, oakDue, now + 4 * H, 120 * MIN) == now + 4 * H);
        long to = W61Trees.stretchTo(now, oakDue, now + 3 * H, 120 * MIN);
        check("S4 short by 50 min: stretched to the check + 30 min slack, and the pinned plantOk then passes",
                to == oakDue + W61Trees.CHECK_SLACK_MS && W9Trees.plantOk(false, now, oakDue, to) && !W9Trees.plantOk(false, now, oakDue, now + 3 * H));
        check("S5 too short (needs over the stretch), a stretch of 0, or a due in the past: no plant",
                W61Trees.stretchTo(now, oakDue, now + 60 * MIN, 120 * MIN) == -1 && W61Trees.stretchTo(now, oakDue, now + 3 * H, 0) == -1 && W61Trees.stretchTo(now, now, now + 5 * H, 120 * MIN) == -1);
        double fit0 = oakFitShare(0), fit2 = oakFitShare(120 * MIN);
        long e0 = now + 3 * H, e1 = W61Trees.stretchTo(now, oakDue, e0, W61Trees.allowMs(e0, e0, 120 * MIN));
        long later = now + 100 * MIN, due2 = later + (oakDue - now);
        check("S7 review fix: a second staggered plant may not chain a fresh stretch (allowance spent from the shift's own end)",
                e1 > e0 && W61Trees.stretchTo(later, due2, e1, 120 * MIN) > e1 && W61Trees.stretchTo(later, due2, e1, W61Trees.allowMs(e0, e1, 120 * MIN)) == -1
                        && W61Trees.allowMs(e0, e0 + 150 * MIN, 120 * MIN) == 0 && W61Trees.allowMs(e0, e0 - MIN, 120 * MIN) == 121 * MIN);
        System.out.println("[TestW61Trees] oak fit share of trip ends: no stretch " + Math.round(fit0 * 1000) / 10.0 + "%, 120-min stretch " + Math.round(fit2 * 1000) / 10.0 + "%");
        check("S6 the stretch widens the oak's window (live today: under 10% of trip ends fit)", fit0 < 0.10 && fit2 > 0.25);

        // ---------------------------------------------------------------- link lines
        check("L1 skip reasons map to their links", W61Trees.linkOf(W9Trees.R_LEVEL, false) == W61Trees.L_LEVEL && W61Trees.linkOf(W9Trees.R_FAR, false) == W61Trees.L_SITE
                && W61Trees.linkOf(W9Trees.R_NO_SITE, false) == W61Trees.L_SITE && W61Trees.linkOf(W9Trees.R_SLOTS, false) == W61Trees.L_SLOTS
                && W61Trees.linkOf(W9Trees.R_CAP, false) == W61Trees.L_SEAT && W61Trees.linkOf(W9Trees.R_SPADE, false) == W61Trees.L_TOOLS
                && W61Trees.linkOf(W9Trees.R_SAPLING, false) == W61Trees.L_SOURCED && W61Trees.linkOf(W9Trees.R_SAPLING, true) == W61Trees.L_FIT
                && W61Trees.linkOf(W9Trees.R_FIT, false) == W61Trees.L_FIT && W61Trees.linkOf(99, false) == -1);
        java.util.List<String> ls = W61Trees.lines("Bot1", W61Trees.L_SEAT, "fleetCap"), run = W61Trees.lines("Bot1", -1, "");
        Pattern tag = Pattern.compile("\\[W61\\] trees \\S+ (level|site|slots|seat|tools|sourced|fit|run) (ok|blocked \\S+)");
        boolean tagged = true; for (String l : ls) tagged &= tag.matcher(l).matches(); for (String l : run) tagged &= tag.matcher(l).matches();
        check("L2 a stop at the seat: level/site/slots ok, seat blocked; a run: all 8 links ok", ls.size() == 4 && ls.get(3).equals("[W61] trees Bot1 seat blocked fleetCap")
                && ls.get(0).equals("[W61] trees Bot1 level ok") && run.size() == 8 && run.get(7).equals("[W61] trees Bot1 run ok") && tagged);
        check("L3 a line at most once per bot per hour", W61Trees.once("k|x", 0) && !W61Trees.once("k|x", H - 1) && W61Trees.once("k|x", H) && W61Trees.once("k|y", 1));
        long t0 = W61Trees.traced, b0 = W61Trees.BLOCKED[W61Trees.L_SEAT], r0 = W61Trees.runs;
        W61Trees.report("BotZ", W61Trees.L_SEAT, "fleetCap", 5 * H); W61Trees.report("BotZ", -1, "", 5 * H);
        check("L4 report counts each attempt (traced, blocked per link, runs)", W61Trees.traced == t0 + 2 && W61Trees.BLOCKED[W61Trees.L_SEAT] == b0 + 1 && W61Trees.runs == r0 + 1);
        String hl = W61Trees.hourLine();
        check("L5 the hour line", hl.startsWith("[W61] hour: traced=") && hl.contains(" blocked=[level:") && hl.contains(",fit:") && !hl.contains("run:")
                && hl.endsWith("flags=" + (W61Trees.FIX ? "trees2fire.fix1" : "")));

        // ---------------------------------------------------------------- wiring (source)
        int pf = sa.indexOf("boolean planFarmRun(long now) {");
        int w61 = sa.indexOf("if (W61Trees.FIX && W9Trees.RUN && !(farmDue != 0 && now >= farmDue)) { if (W61Hooks.traced(this, now)) return true; } else", pf);
        int old = sa.indexOf("if (W9Trees.RUN && !(farmDue != 0 && now >= farmDue) && planTreeRun(now)) return true;", pf);
        check("W1 planFarmRun: the traced tree step behind FIX, else the train-86 line (unchanged) as the else branch",
                pf > 0 && w61 > pf && old > w61 && sa.substring(w61, old).trim().endsWith("seed owner") && count(sa, "W61Hooks.traced(") == 1);
        check("W2 planTreeRun hooks: radius, extra seat, the fit pick, the stretch and its undo, each once behind FIX",
                count(sa, "W61Trees.FIX ? W61Hooks.plantR(this) : W9Trees.PLANT_R)") == 1
                        && count(sa, "&& !check && !(W61Trees.FIX && W61Hooks.extraSeat(this, name))) return W9Trees.skip(W9Trees.R_CAP);") == 1
                        && count(sa, "W61Trees.FIX ? seed -> treeSourced(rows, seed, left[0]) && W61Hooks.fits(this, rows, seed, now) : seed -> treeSourced(rows, seed, left[0])) : -1;") == 1
                        && count(sa, "final long w61End = W61Trees.FIX && row >= 0 ? W61Hooks.stretch(this, rows[row], now) : 0;") == 1
                        && count(sa, "if (W61Trees.FIX && w61End != 0 && sapling <= 0) shiftEnd = w61End;") == 1
                        && sa.indexOf("final long w61End") < sa.indexOf("!W9Trees.plantOk(FarmSave.ON, now, W8Polish.checkDue(now, rows[row][3]), shiftEnd)")
                        && sa.indexOf("if (W61Trees.FIX && w61End != 0") > sa.indexOf("if (row >= 0) sapling = treeSaplingGet(rows[row], left, took);"));
        check("W3 the train-86 / w36 tree lines are kept (fit test, short due)", count(sa, "!W9Trees.plantOk(FarmSave.ON, now, W8Polish.checkDue(now, rows[row][3]), shiftEnd) && !(W36Silent.TREES2 && !FarmSave.ON && W9Trees.plantOk(false, now, W36Silent.checkDue(true, false, now, rows[row][3]), shiftEnd))) { why = W9Trees.R_FIT; row = -1; }") == 1
                && count(sa, "if (W36Silent.TREES2 && !FarmSave.ON) W36Silent.shortDue++;") == 1);
        check("W4 AfkTasks: the nest route right after w36Nest, behind FIX, before the broke sale",
                count(at, "if (W61Trees.FIX && p.isArtificial() && task != null && task.kind == Kind.TREE && !haulById.isEmpty()) W61Hooks.nestAfter(p);") == 1
                        && at.indexOf("W61Hooks.nestAfter(p);") > at.indexOf("w36Nest(p); //") && at.indexOf("W61Hooks.nestAfter(p);") < at.indexOf("brokeShopSale(p, haulById, priceById) > 0) haulById.clear()"));
        check("W5 every W61 use in SmartAdventurers / AfkTasks sits behind FIX",
                gated(sa, "if (W61Trees.FIX", "site = W9Trees.chooseSite(me.getX(), me.getY(), me.getZ(), treeLvl, fruitLvl, W61Trees.FIX ?", "if (!Farming.seat(name,", "row = rake ? W8Polish.treePick(rows, lvl, W61Trees.FIX ?", "final long w61End = W61Trees.FIX &&")
                        && gated(at, "if (W61Trees.FIX && "));

        System.out.println("[TestW61Trees] " + pass + " passed, " + fail + " failed");
        if (fail > 0) { System.out.println("FAIL"); System.exit(1); }
    }
}
