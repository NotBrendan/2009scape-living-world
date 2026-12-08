package content.custom;

/**
 * w181 (-Dbots.stance.defCatch, default off): the melee Defence catch-up rule at a smaller gap.
 *
 * Live 24 h (the design notes section 1): the defence stance fires only when Defence is 10+ under
 * Attack (15+ for the strength build); the fleet gap is 9, so Defence got 17% of melee trip starts (80 of 482) and has the
 * largest skill gap of the four (20). A 2009 main trained the three melee skills near level with each other (controlled, or
 * rotating stances), so a balanced account puts about a third of its melee XP into Defence; pures and strength-first accounts
 * put far less in. With the fleet's builds (balanced 50%, tank 20%, strength 30%) that gives a target near 28-30% Defence.
 *
 * Rule (called from W5bSkills.stance only with the flag on, after the unchanged W5b result):
 *   - balanced build, or buildBias off: "defence" when Defence is more than GAP under Attack (-Dbots.stance.defCatch.gap,
 *     default 5, clamped 2..10), else the W5b result. Once Defence is within GAP of Attack the old plan resumes.
 *   - tank build: unchanged (it already trains Defence up to Attack).
 *   - strength build: unchanged (Defence only at 15+ behind: a strength-first build keeps a low Defence on purpose).
 *   - W8 lowDef builds stay exempt: W8Polish.lowDefStance runs after this at the call site, unchanged.
 * Rangers are not touched: bots.style.defShare / defShare2 (Longrange) run only for RANGED bots; this rule only for MELEE.
 *
 * Lines: "[W181] defCatch <build>#<n> -> defensive (att a, def d)" when the rule changes a stance (the call site passes no bot
 * name, so the bot slot is the build plus a running number); "[W181] hourly ..." with the stance shares, once an hour.
 * No random draw, no coins.
 */
final class W181DefCatch {
    private W181DefCatch() { }

    static final int GAP = Math.max(2, Math.min(10, Integer.getInteger("bots.stance.defCatch.gap", 5)));
    static final long HOUR_MS = 3_600_000L;
    static final int[] seen = new int[3]; // attack, strength, defence stances decided with the flag on (after this rule)
    static int caught;                    // stances this rule changed to defence
    static long lastHourly;

    /** The new rule, pure: the stance for a bot whose W5b stance is st. */
    static String rule(String st, boolean bias, int build, int att, int def) {
        if ("defence".equals(st)) return st;
        if (bias && build != W5bSkills.BUILD_BALANCED) return st; // tank and strength builds keep their own rules
        return def < att - GAP ? "defence" : st;
    }

    /** W5bSkills.stance hook: apply the rule, count, print the change line and (once an hour) the counters. */
    static String apply(String st, boolean bias, int build, int att, int def) {
        String out = rule(st, bias, build, att, def);
        String chg = null, hourly = null;
        synchronized (seen) {
            int i = "attack".equals(out) ? 0 : "strength".equals(out) ? 1 : "defence".equals(out) ? 2 : -1;
            if (i >= 0) seen[i]++;
            if (!out.equals(st)) { caught++; chg = "[W181] defCatch " + W5bSkills.BUILD_NAMES[W5bSkills.clamp(build, 0, 2)] + "#" + caught + " -> defensive (att " + att + ", def " + def + ")"; }
            long now = System.currentTimeMillis();
            if (lastHourly == 0) lastHourly = now;
            else if (now - lastHourly >= HOUR_MS) { lastHourly = now; hourly = line(); }
        }
        if (chg != null) System.out.println(chg);
        if (hourly != null) System.out.println(hourly);
        return out;
    }

    /** Defence share of the melee stances decided with the flag on, in percent (0 when none). */
    static int defSharePct(int a, int s, int d) { int t = a + s + d; return t == 0 ? 0 : Math.round(100f * d / t); }

    static String line() {
        int a, s, d, c; synchronized (seen) { a = seen[0]; s = seen[1]; d = seen[2]; c = caught; }
        return "[W181] hourly defCatch=" + c + " gap=" + GAP + " stanceAtt=" + a + " stanceStr=" + s + " stanceDef=" + d + " defShare=" + defSharePct(a, s, d) + "%";
    }
}
