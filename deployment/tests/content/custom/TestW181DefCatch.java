package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * w181 (-Dbots.stance.defCatch): the melee Defence catch-up rule at a gap of 5 (balanced builds; tank, strength and W8 lowDef
 * builds unchanged). Pure checks on W181DefCatch.rule, the W5bSkills.stance hook (flag state as given to the JVM), and the
 * source wiring (flag-off path identical, no call-site edit, no RNG). args[0] = the addons custom dir.
 */
public final class TestW181DefCatch {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW181DefCatch] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String src(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        boolean on = Boolean.getBoolean("bots.stance.defCatch");
        int B = W5bSkills.BUILD_BALANCED, S = W5bSkills.BUILD_STRENGTH, T = W5bSkills.BUILD_TANK;

        check("knob: gap default 5 (or the -D value clamped 2..10) = " + W181DefCatch.GAP,
                Integer.getInteger("bots.stance.defCatch.gap") != null ? W181DefCatch.GAP >= 2 && W181DefCatch.GAP <= 10 : W181DefCatch.GAP == 5);
        int g = W181DefCatch.GAP;
        check("rule: balanced, Defence gap 9 (the fleet's) -> defence",
                W181DefCatch.rule("strength", true, B, 55, 46).equals("defence") && W181DefCatch.rule("attack", true, B, 55, 46).equals("defence"));
        check("rule: balanced, gap exactly GAP -> W5b result kept; GAP+1 -> defence",
                W181DefCatch.rule("strength", true, B, 50, 50 - g).equals("strength") && W181DefCatch.rule("strength", true, B, 50, 49 - g).equals("defence"));
        check("rule: bias off (every bot balanced) behaves as balanced",
                W181DefCatch.rule("attack", false, S, 60, 50).equals("defence") && W181DefCatch.rule("attack", false, T, 60, 58).equals("attack"));
        check("rule: strength and tank builds unchanged",
                W181DefCatch.rule("strength", true, S, 60, 48).equals("strength") && W181DefCatch.rule("attack", true, T, 60, 60).equals("attack"));
        check("rule: an existing defence stance stays defence; Defence above Attack untouched",
                W181DefCatch.rule("defence", true, B, 60, 30).equals("defence") && W181DefCatch.rule("strength", true, B, 40, 45).equals("strength"));
        check("share: defSharePct 80 of 482 = 17, 0 of 0 = 0",
                W181DefCatch.defSharePct(138, 264, 80) == 17 && W181DefCatch.defSharePct(0, 0, 0) == 0);

        // the hook, under the JVM's flag state
        boolean same = true, any = false;
        for (int a = 1; a <= 99; a += 7) for (int s = 1; s <= 99; s += 7) for (int d = 1; d <= 99; d += 7) for (int c = 0; c < 2; c++)
            for (int b = 0; b < 3; b++) for (int pb = 0; pb < 4; pb++) {
                boolean plan = (pb & 1) != 0, bias = (pb & 2) != 0;
                String base = W5bSkills.stance0(plan, bias, b, a, s, d, c == 1), got = W5bSkills.stance(plan, bias, b, a, s, d, c == 1);
                String want = on && (plan || bias) ? W181DefCatch.rule(base, bias, b, a, d) : base;
                if (!got.equals(want)) same = false;
                if (!got.equals(base)) any = true;
            }
        check("hook: flag " + (on ? "ON: stance = rule(stance0) whenever plan or bias" : "OFF: stance = stance0 for every input") + ", changed any " + any,
                same && any == on);
        check("hook: both W5b flags off never changes (the call site does not call stance then)",
                W5bSkills.stance(false, false, B, 60, 60, 50, true).equals(W5bSkills.stance0(false, false, B, 60, 60, 50, true)));
        if (on) {
            int before = W181DefCatch.caught;
            W5bSkills.stance(true, true, B, 61, 61, 52, false);
            check("counter: a change counts defCatch +1 and the hourly line carries it", W181DefCatch.caught == before + 1 && W181DefCatch.line().contains("defCatch=" + (before + 1)));
        }

        // wiring
        String w5 = src(dir, "W5bSkills.java"), sa = src(dir, "SmartAdventurers.java"), w181 = src(dir, "W181DefCatch.java");
        check("wiring: one guarded hook in W5bSkills.stance, flag read in W5bSkills (W181DefCatch loaded only with the flag on)",
                w5.contains("return DEF_CATCH && (plan || bias) ? W181DefCatch.apply(st, bias, build, att, def) : st;")
                        && w5.contains("static final boolean DEF_CATCH = flag(\"bots.stance.defCatch\");")
                        && w5.split("W181DefCatch\\.", -1).length == 2);
        check("wiring: the SmartAdventurers call site is train-101's (no edit), the W8 lowDef exemption runs after it",
                sa.contains("st = W5bSkills.stance(W5bSkills.STANCE_PLAN, W5bSkills.BUILD_BIAS, build, att, str, def, RNG.nextBoolean());")
                        && sa.indexOf("W5bSkills.stance(W5bSkills.STANCE_PLAN") < sa.indexOf("W8Polish.lowDefStance(true")
                        && !sa.contains("W181"));
        check("wiring: no RNG, no coins in W181DefCatch; line form", !w181.contains("RNG") && !w181.contains("Random") && !w181.contains("Wallet")
                && w181.contains("\"[W181] defCatch \"") && w181.contains("\" -> defensive (att \""));
        System.out.println("[TestW181DefCatch] done pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
