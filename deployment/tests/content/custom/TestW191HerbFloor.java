package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w191 (-Dbots.herb.questFloor, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW191HerbFloor <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.herb.questFloor=true. The pure rule is called; the W37Craft wiring is read from source.
 */
public final class TestW191HerbFloor {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW191HerbFloor] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String w = read(dir, "W37Craft.java"), h = read(dir, "W191HerbFloor.java");
        boolean on = Boolean.getBoolean("bots.herb.questFloor");
        System.out.println("[TestW191HerbFloor] flag: questFloor=" + on);

        check("F1 ON follows its property (default off)", W191HerbFloor.ON == on);
        String line = W37Craft.line();
        check("F2 hourly line: potFloorLifts only when ON, between potSkip cap and potGaveUp", line.contains(" potFloorLifts=") == on
                && line.contains(",cap:" + W37Craft.potSkipCap + (on ? " potFloorLifts=" + W191HerbFloor.potFloorLifts : "") + " potGaveUp="));
        check("F3 tail appended behind the flag only, once", count(w, "(W191HerbFloor.ON ? W191HerbFloor.tail() : \"\")") == 1 && count(w, "W191HerbFloor.tail()") == 1);

        // pure rule
        check("P1 flag on, quest done, Herblore 1 -> lift", W191HerbFloor.due(true, true, 1, 3, false));
        check("P2 flag off -> never", !W191HerbFloor.due(false, true, 1, 3, false));
        check("P3 quest not done -> no lift", !W191HerbFloor.due(true, false, 1, 3, false));
        check("P4 Herblore 3+ -> no lift", !W191HerbFloor.due(true, true, 3, 3, false) && !W191HerbFloor.due(true, true, 40, 3, false));
        check("P5 once per bot", !W191HerbFloor.due(true, true, 2, 3, true));
        check("P6 the quest's own 250 xp (level 3 = 174..275 xp)", W191HerbFloor.QUEST_XP == 250.0 && 174 <= 250 && 250 < 276);
        check("P7 proof line text", W191HerbFloor.proof("bob").equals("[W37] potions bob lifted to Herblore 3 (Druidic Ritual done, xp was missing)"));

        // wiring (source)
        int pp = w.indexOf("static Run planPotions("), q = w.indexOf("if (!questDone(p)) { potSkipQuest++; return null; }", pp);
        int gate = w.indexOf("if (level < POT_ROWS[0][5]) {", pp), lift = w.indexOf("W191HerbFloor.ON && W191HerbFloor.lift(p, POT_ROWS[0][5])", pp);
        int skip = w.indexOf("else { potSkipLevel++; return null; }", pp), cap = w.indexOf("if (!capOk(1, now, RUNS_HOUR))", pp);
        check("W1 lift sits inside the level gate, after the quest check, before the cap and any purse read",
                pp > 0 && q > pp && gate > q && lift > gate && skip > lift && cap > skip && w.indexOf("Ledger.Wallet.coins(p)", pp) > cap);
        check("W2 one call site, guarded by ON; lift re-checks ON", count(w, "W191HerbFloor.lift(") == 1 && h.contains("if (!due(ON, true,"));
        check("W3 xp unmodified like the engine quest reward (no playerMod), no coin move", h.contains("addExperience(Skills.HERBLORE, QUEST_XP)")
                && !h.contains("Wallet") && !h.contains("Ledger"));

        System.out.println("[TestW191HerbFloor] " + (fail == 0 ? "ALL PASS" : "FAILED") + " pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
