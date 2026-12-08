package content.custom;

import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.node.item.Item;
import java.util.Locale;

/**
 * w61-trees-fire (-Dbots.farming.trees2fire.fix1, W61Trees): the engine glue of the tree-run fixes. Every call site is behind
 * W61Trees.FIX; nothing here draws RNG or moves coins. A nest seed is moved between bot banks (never bot stock).
 */
final class W61Hooks {
    private W61Hooks() { }

    /** Set by fits() during one traced planTreeRun: a sourced row did not fit the shift. Game thread only (the brains' tick). */
    private static boolean fitMissed;

    /** Owns a tree or fruit-tree seed or sapling (bank or pack): a nest finder or taker. */
    static boolean finder(Player p) {
        if (p == null) return false;
        try {
            for (int id : W9Trees.seeds()) if (owned(p, id) > 0) return true;
            for (int id : W9Trees.saplings()) if (owned(p, id) > 0) return true;
        } catch (Throwable ignored) { }
        return false;
    }
    static int owned(Player p, int id) { return p.getInventory().getAmount(id) + p.getBank().getAmount(id); }

    /** planFarmRun's tree step with each link logged for a finder (once per bot per hour). */
    static boolean traced(SmartAdventurers.Brain b, long now) {
        final boolean fnd = finder(b.bot);
        final long[] s0 = W9Trees.SKIPS.clone();
        fitMissed = false;
        final boolean r = b.planTreeRun(now);
        if (!fnd) return r;
        int reason = -1;
        for (int i = 0; i < s0.length; i++) if (W9Trees.SKIPS[i] > s0[i]) { reason = i; break; }
        if (!r && reason < 0) return r; // not tried this trip end (not at a bank, the refusal gap)
        if (!r && reason == W9Trees.R_SAPLING && fitMissed) W61Trees.fitMiss++;
        W61Trees.report(b.bot.getUsername(), r ? -1 : W61Trees.linkOf(reason, fitMissed), r ? "" : W9Trees.REASONS[reason], now);
        return r;
    }

    /** The planting radius: PLANT_R2 for a finder, else W9Trees.PLANT_R. */
    static int plantR(SmartAdventurers.Brain b) { return finder(b.bot) ? W61Trees.PLANT_R2 : W9Trees.PLANT_R; }

    /** A seat above the fleet cap for a finder's tree run (freed by the run's own Farming.free). */
    static boolean extraSeat(SmartAdventurers.Brain b, String name) {
        if (!W61Trees.extraSeat(Farming.ACTIVE.size(), Farming.MAX, W61Trees.EXTRA_SEATS, finder(b.bot))) return false;
        Farming.ACTIVE.add(name.toLowerCase(Locale.ROOT));
        W61Trees.extraSeats++;
        return true;
    }

    /** Review fix: each brain's shift end before any stretch (a Brain is one session: shiftStart is final). Game thread only. */
    private static final java.util.Map<SmartAdventurers.Brain, Long> ORIG_END = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    static long stretchLeft(SmartAdventurers.Brain b) { return W61Trees.allowMs(ORIG_END.computeIfAbsent(b, k -> k.shiftEnd), b.shiftEnd, W61Trees.STRETCH_MIN * 60_000L); }

    /** treePick's extra test: the row's check fits the shift (with the save off, a stretch of at most STRETCH_MIN counts). */
    static boolean fits(SmartAdventurers.Brain b, int[][] rows, int seed, long now) {
        final int r = W9Trees.rowOfSeed(rows, seed);
        if (r < 0) return false;
        final boolean ok = FarmSave.ON ? W9Trees.plantOk(true, now, W8Polish.checkDue(now, rows[r][3]), b.shiftEnd)
                : W61Trees.stretchTo(now, W36Silent.checkDue(true, false, now, rows[r][3]), b.shiftEnd, stretchLeft(b)) >= 0;
        if (!ok) fitMissed = true;
        return ok;
    }

    /** Stretch the shift so the picked row's in-shift check is kept; the old shift end (to put back), 0 when unchanged. */
    static long stretch(SmartAdventurers.Brain b, int[] row, long now) {
        if (FarmSave.ON) return 0;
        final long to = W61Trees.stretchTo(now, W36Silent.checkDue(true, false, now, row[3]), b.shiftEnd, stretchLeft(b)); // review fix: the shift's stretch left, not a fresh STRETCH_MIN per plant
        if (to <= b.shiftEnd) return 0;
        final long old = b.shiftEnd;
        b.shiftEnd = to;
        W61Trees.stretches++;
        System.out.println("[W61] trees " + b.bot.getUsername() + " fit stretch +" + (to - old) / 60_000L + " min (check due in " + (to - W61Trees.CHECK_SLACK_MS - now) / 60_000L + " min)");
        return old;
    }

    /** After AfkTasks' w36Nest: a nest made on this haul goes to whoever can plant it (W61Trees.wantSeed / pickTaker). */
    static void nestAfter(Player finder) {
        try {
            if (!W36Silent.TREES2 || !W9Trees.RUN || !W61Trees.nestNew(W36Silent.nests)) return;
            final int seed0 = W36Silent.nestSeed(true, W36Silent.logHauls, W36Silent.NEST_EVERY);
            if (seed0 <= 0 || finder.getBank().getAmount(seed0) <= 0) return;
            W61Trees.nestsSeen++;
            final int want = W61Trees.wantSeed(FarmSave.ON, seed0), need = W61Trees.needLevel(want);
            final java.util.List<Player> ps = new java.util.ArrayList<>();
            ps.add(finder);
            for (SmartAdventurers.Brain b : SmartAdventurers.BRAINS.values()) {
                Player o = b.bot;
                if (o != null && o != finder && o.isArtificial() && o.isActive()) ps.add(o);
            }
            final int n = ps.size();
            final int[] lv = new int[n], own = new int[n];
            final boolean[] near = new boolean[n];
            for (int i = 0; i < n; i++) {
                Player o = ps.get(i);
                lv[i] = o.getSkills().getStaticLevel(Skills.FARMING);
                own[i] = owned(o, want) - (i == 0 && want == seed0 ? 1 : 0); // the finder's count without this nest's seed
                near[i] = W9Trees.chooseSite(o.getLocation().getX(), o.getLocation().getY(), o.getLocation().getZ(), true, true, W61Trees.PLANT_R2) >= 0;
            }
            final int t = W61Trees.pickTaker(lv, own, near, need, W36Silent.NEST_OWN_CAP);
            final String fn = finder.getUsername();
            if (t < 0) { W61Trees.noTaker++; System.out.println("[W61] nest " + fn + " keeps " + W36Silent.seedName(seed0) + ": no taker (finder farming " + lv[0] + ", needs " + need + ")"); return; }
            if (t == 0 && want == seed0) { W61Trees.kept++; System.out.println("[W61] nest " + fn + " keeps " + W36Silent.seedName(seed0) + " (farming " + lv[0] + ")"); return; }
            final Player to = ps.get(t);
            if (!finder.getBank().remove(new Item(seed0, 1))) return;
            if (!to.getBank().add(new Item(want, 1))) { finder.getBank().add(new Item(seed0, 1)); return; }
            if (t == 0) W61Trees.swapped++; else W61Trees.routed++;
            System.out.println("[W61] nest " + fn + " -> " + to.getUsername() + " " + W36Silent.seedName(want) + " (was " + W36Silent.seedName(seed0)
                    + ", finder farming " + lv[0] + ", taker farming " + lv[t] + (near[t] ? ", near a tree site" : "") + ")");
        } catch (Throwable e) { System.out.println("[W61] nest route: " + e); }
    }
}
