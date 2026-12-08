package content.custom;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * w58-moments-a (the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW58Moments <addons-src>/content/custom
 * Executes the pure rules of W58Moments (option, pick, graveDue, petKind); the world scan cannot run headless
 * (GraveController/SmartAdventurers need a world), so its wiring is read from the source.
 */
public final class TestW58Moments {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW58Moments] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static W58Moments.Cand c(String n, int x, int y, int z, int pr, double pts, boolean busy) { return new W58Moments.Cand(n, x, y, z, pr, pts, busy); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        boolean flag = Boolean.getBoolean("bots.moments.blessHuman");

        PrintStream old = System.out; ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true, "UTF-8"));
        boolean any = W58Moments.ANY; String hour = W58Moments.hourLine();
        System.setOut(old);
        if (!flag) {
            check("flags off: W58Moments.ANY false", !any && !W58Moments.BLESS_HUMAN);
            check("flags off: class init printed nothing", !buf.toString("UTF-8").contains("[W58]"));
            check("flags off: counters zero", W58Moments.blessScan == 0 && W58Moments.blessed == 0 && W58Moments.blessSkip == 0 && W58Moments.blessGo == 0 && W58Moments.pets == 0);
            check("flags off: hour line shows flags=-", hour.endsWith("flags=-"));
        } else {
            check("flag on: BLESS_HUMAN read", W58Moments.BLESS_HUMAN && W58Moments.ANY);
            check("flag on: hour line format", hour.matches("\\[W58\\] hour: blessScan=0 blessed=0 blessSkip=0 blessGo=0 pets=0 flags=B"));
        }

        // option(): the engine's bless (70, points > 10) / repair; this lane asks Prayer 10
        check("option: prayer 9 -> null", W58Moments.option(9, 50, false, false) == null);
        check("option: prayer 10 -> repair", "repair".equals(W58Moments.option(10, 5, false, false)));
        check("option: prayer 69 -> repair", "repair".equals(W58Moments.option(69, 60, false, false)));
        check("option: prayer 70, 11 pts -> bless", "bless".equals(W58Moments.option(70, 11, false, false)));
        check("option: prayer 70, 10 pts -> repair", "repair".equals(W58Moments.option(70, 10, false, false)));
        check("option: under 1 point -> null", W58Moments.option(40, 0.5, false, false) == null);
        check("option: already blessed -> null", W58Moments.option(99, 99, true, false) == null);
        check("option: repaired, 70 -> bless", "bless".equals(W58Moments.option(70, 50, false, true)));
        check("option: repaired, 40 -> null", W58Moments.option(40, 50, false, true) == null);

        // pick(): nearest eligible bot within 15 tiles on the plane
        long now = 1_000_000L; Map<String, Long> cd = new HashMap<>();
        List<W58Moments.Cand> l = new ArrayList<>();
        l.add(c("Far", 3220, 3240, 0, 80, 50, false));     // 28 tiles
        l.add(c("Near", 3205, 3220, 0, 80, 50, false));    // 5 tiles
        l.add(c("Nearer", 3202, 3220, 0, 20, 50, false));  // 2 tiles, repair only
        check("pick: nearest eligible (Nearer)", W58Moments.pick(l, 3200, 3220, 0, false, false, cd, now) == 2);
        l.set(2, c("Nearer", 3202, 3220, 0, 20, 50, true));
        check("pick: busy skipped -> Near", W58Moments.pick(l, 3200, 3220, 0, false, false, cd, now) == 1);
        l.set(2, c("Nearer", 3202, 3220, 1, 20, 50, false));
        check("pick: other plane skipped -> Near", W58Moments.pick(l, 3200, 3220, 0, false, false, cd, now) == 1);
        l.set(2, c("Nearer", 3202, 3220, 0, 9, 50, false));
        check("pick: Prayer 9 skipped -> Near", W58Moments.pick(l, 3200, 3220, 0, false, false, cd, now) == 1);
        cd.put("near", now + 1);
        check("pick: cooldown skips Near, Far out of range -> -1", W58Moments.pick(l, 3200, 3220, 0, false, false, cd, now) == -1);
        check("pick: cooldown over -> Near", W58Moments.pick(l, 3200, 3220, 0, false, false, cd, now + 1) == 1);
        cd.clear();
        check("pick: 15 tiles exactly in range", W58Moments.pick(java.util.Arrays.asList(c("Edge", 3215, 3220, 0, 50, 50, false)), 3200, 3220, 0, false, false, cd, now) == 0);
        check("pick: 15.03 tiles out of range", W58Moments.pick(java.util.Arrays.asList(c("Edge", 3215, 3221, 0, 50, 50, false)), 3200, 3220, 0, false, false, cd, now) == -1);
        check("pick: already blessed -> -1", W58Moments.pick(l, 3200, 3220, 0, true, false, cd, now) == -1);
        List<W58Moments.Cand> r = new ArrayList<>(); r.add(c("Low", 3201, 3220, 0, 40, 50, false)); r.add(c("High", 3204, 3220, 0, 75, 50, false));
        check("pick: repaired stone -> only a 70+ bot (High)", W58Moments.pick(r, 3200, 3220, 0, false, true, cd, now) == 1);
        check("pick: empty -> -1", W58Moments.pick(new ArrayList<>(), 3200, 3220, 0, false, false, cd, now) == -1);

        // graveDue(): real players only, once per grave
        check("graveDue: real, new, unblessed", W58Moments.graveDue(false, false, false));
        check("graveDue: bot owner skipped", !W58Moments.graveDue(true, false, false));
        check("graveDue: handled skipped", !W58Moments.graveDue(false, true, false));
        check("graveDue: blessed skipped", !W58Moments.graveDue(false, false, true));

        // outcome(): follow-up - a stone flagged before the bot's own click is skipped, not claimed
        check("outcome: unflagged -> keep going", W58Moments.outcome(false, false, 3) == null && W58Moments.outcome(false, true, 3) == null);
        check("outcome: someone else blessed before our click -> skip", "skip".equals(W58Moments.outcome(true, false, 0)) && "skip".equals(W58Moments.outcome(true, false, 5)));
        check("outcome: flagged after our click -> claim", "claim".equals(W58Moments.outcome(true, true, 4)));
        check("outcome: never claims on the first pulse", W58Moments.outcome(true, true, 0) == null);
        { // the arrival sequence: the bot walks 3 pulses (no click), a player blesses at pulse 2 -> skip, blessed++ not reached
            String got = null; boolean clicked = false;
            for (int n = 0; n < 6 && got == null; n++) { boolean fl = n >= 2; if (n == 4) clicked = true; got = W58Moments.outcome(fl, clicked, n); }
            check("outcome: outside bless during the walk is a skip (" + got + ")", "skip".equals(got));
            got = null; clicked = false;
            for (int n = 0; n < 6 && got == null; n++) { if (n == 2) clicked = true; boolean fl = n >= 3; got = W58Moments.outcome(fl, clicked, n); }
            check("outcome: own bless after own click is a claim (" + got + ")", "claim".equals(got));
        }

        // petKind(): 5-15% of 200 names, stable, case-insensitive (not wired)
        int pets = 0, cats = 0; boolean stable = true;
        for (int i = 0; i < 200; i++) {
            String n = "Bot" + (i * 7919 % 10007) + "x" + i;
            String k = W58Moments.petKind(n);
            if (k != null) { pets++; if (k.equals("cat")) cats++; else if (!k.equals("dog")) stable = false; }
            if (!java.util.Objects.equals(k, W58Moments.petKind(n)) || !java.util.Objects.equals(k, W58Moments.petKind(n.toUpperCase()))) stable = false;
        }
        check("petKind: share " + pets + "/200 in 5-15%", pets >= 10 && pets <= 30);
        check("petKind: stable per name, case-insensitive, cat|dog", stable);
        check("petKind: both kinds appear (" + cats + " cats)", cats > 0 && cats < pets);

        // wiring (source shape)
        String ann = read(dir, "Announcer.java"), w = read(dir, "W58Moments.java");
        check("hook: pulse decides via outcome(), skip logs and counts blessSkip", w.contains("String oc = outcome(g.getAttribute(flag, false), clicked, n);") && w.contains("blessSkip++; System.out.println(\"[W58] blessHuman \" + b.getUsername() + \" skip \""));
        check("hook: both option calls set clicked first", w.contains("clicked = true; h.invoke(b, g);") && w.contains("clicked = true; core.game.interaction.InteractionListeners.run("));
        check("hook: Announcer.startup starts the scan only with the flag", ann.contains("if (W58Moments.BLESS_HUMAN) W58Moments.start();"));
        check("hook: one W58 start call in Announcer", ann.split("W58Moments\\.start\\(\\)", -1).length == 2);
        check("class: flag read once via Boolean.getBoolean", w.contains("static final boolean BLESS_HUMAN = Boolean.getBoolean(\"bots.moments.blessHuman\");"));
        check("class: engine option as the crew path", w.contains("InteractionListeners.run(g.getId(), core.game.interaction.IntType.NPC, opt, b, g)"));
        check("class: log tag", w.contains("\"[W58] blessHuman \" + b.getUsername() + \" \" + flag + \" \" + owner + \"'s grave at \" + at"));
        check("class: hour timer only when a flag is on", w.contains("if (ANY) {"));

        System.out.println("[TestW58Moments] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
