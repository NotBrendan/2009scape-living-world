package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w92 (-Dbots.magic.enchant.heldRunes, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW92EnchHeld <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.magic.enchant.heldRunes=true. The pure rules (W92EnchHeld) are called; the
 * SmartAdventurers.w8Enchant wiring is read from the source (it needs a world).
 */
public final class TestW92EnchHeld {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW92EnchHeld] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static String body(String src, String from, String to) { int a = src.indexOf(from); int b = a < 0 ? -1 : src.indexOf(to, a); return a < 0 || b < 0 ? "" : src.substring(a, b); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sa = read(dir, "SmartAdventurers.java"), w8 = read(dir, "W8Polish.java");
        boolean on = Boolean.getBoolean("bots.magic.enchant.heldRunes");
        System.out.println("[TestW92EnchHeld] flag: heldRunes=" + on);

        // ---------------------------------------------------------------- flag and hourly line
        check("F1 ON follows its property (default off)", W92EnchHeld.ON == on);
        check("F2 hourly line: no w92 counter unless ON (off = the t99 line)", on || !W8Polish.line().contains(" enchHeld="));
        check("F3 the W8 line appends the tail behind ENCHANT and the flag, once", count(w8, ".append(W92EnchHeld.ON ? W92EnchHeld.tail() : \"\")") == 1 && count(w8, "W92EnchHeld.tail()") == 1
                && w8.indexOf("W92EnchHeld.tail()") > w8.indexOf("if (ENCHANT) b.append(\" enchRuns=\")") && w8.indexOf("W92EnchHeld.tail()") < w8.indexOf("if (noRoom > 0 || unplacedN > 0)"));
        String t = W92EnchHeld.tail();
        check("F4 tail names its counters", t.startsWith(" enchHeld=") && t.contains(" enchHeldSaved=") && t.contains(" enchStaff=") && t.contains(" enchCoinSkip="));

        // ---------------------------------------------------------------- pricing (sapphire row: cosmic 564 + 1 water 555)
        int[] e = W8Polish.ENCH[3];
        long am = 900, cos = 200, wat = 5;
        long old = am + cos + wat * e[4];
        W92EnchHeld.Plan none = W92EnchHeld.plan(am, cos, wat, e[3], e[4], 0, 0, 0);
        check("U1 nothing held, no staff: unit = the old rule's, nothing free", none.unit == old && none.offUnit == old && !none.any() && !none.free(564, 564, 555) && !none.free(555, 564, 555) && none.cap(7) == 7);
        W92EnchHeld.Plan hc = W92EnchHeld.plan(am, cos, wat, e[3], e[4], 40, 0, 0);
        check("U2 held cosmic: cost excludes it, cosmic free, water still bought", hc.unit == am + wat && hc.cosHeld && hc.free(564, 564, 555) && !hc.free(555, 564, 555) && hc.savedPerCast() == cos);
        check("U3 held cosmic caps the casts at what it covers", hc.cap(10) == 10 && W92EnchHeld.plan(am, cos, wat, e[3], e[4], 3, 0, 0).cap(10) == 3);
        W92EnchHeld.Plan st = W92EnchHeld.plan(am, cos, wat, e[3], e[4], 0, 0, 555);
        check("U4 staff of water: element excluded and free, not capped", st.unit == am + cos && st.elemStaff && !st.elemHeld && st.free(555, 564, 555) && !st.free(564, 564, 555) && st.cap(10) == 10);
        W92EnchHeld.Plan fs = W92EnchHeld.plan(am, cos, wat, e[3], e[4], 0, 0, 554);
        check("U5 a staff of another element changes nothing", fs.unit == old && !fs.any());
        check("U6 W6Magic.staffRune is the staff table reused (water staff / water battlestaff)", W6Magic.staffRune(1383) == 555 && W6Magic.staffRune(1395) == 555 && W6Magic.staffRune(1379) == 0);
        W92EnchHeld.Plan both = W92EnchHeld.plan(am, cos, wat, e[3], e[4], 5, 0, 555);
        check("U7 held cosmic + water staff: only the amulet priced", both.unit == am && both.cap(10) == 5);
        int[] ru = W8Polish.ENCH[1]; // ruby: 5 fire per cast
        W92EnchHeld.Plan he = W92EnchHeld.plan(am, cos, 5, ru[3], ru[4], 0, 12, 0);
        check("U8 gonogo 4: held ELEMENT runes are never free (a combat mage's spell runes): 12 fire held, ruby priced as off", !he.elemHeld && !he.free(554, 564, 554) && he.unit == am + cos + 5L * ru[4] && he.cap(10) == 10);
        W92EnchHeld.Plan cm = W92EnchHeld.plan(am, cos, wat, e[3], e[4], 30, 500, 0);
        check("U13 gonogo 4: water-strike mage with 500 water + 30 cosmic: cosmic free, water still bought (not taken from its runes)", cm.cosHeld && !cm.elemHeld && cm.free(564, 564, 555) && !cm.free(555, 564, 555) && cm.unit == am + wat);
        check("U9 the money case: old rule n = 0 on coins, held cosmic + staff n > 0",
                W8Polish.enchQtyOld(20, 0, 300 + 4 * old - 4, old) == 0 && W8Polish.enchQtyOld(20, 0, 300 + 4 * old - 4, both.unit) > 0); // enchQtyOld: the quarter rule w92 was written against; w190 poorCast floors enchQty to 1 here (TestW190PoorCast)
        check("U10 coinLimit: true only with stock and hour room", W92EnchHeld.coinLimit(20, 0) && !W92EnchHeld.coinLimit(W8Polish.ENCH_STOCK_LEFT, 0) && !W92EnchHeld.coinLimit(20, W8Polish.ENCH_HOUR));
        long s0 = W92EnchHeld.enchHeldSaved; int h0 = W92EnchHeld.enchHeld, st0 = W92EnchHeld.enchStaff;
        W92EnchHeld.done(none, 4);
        check("U11 done(): nothing held counts nothing", W92EnchHeld.enchHeld == h0 && W92EnchHeld.enchHeldSaved == s0);
        W92EnchHeld.done(both, 3);
        check("U12 done(): casts, staff casts and the gp saved", W92EnchHeld.enchHeld == h0 + 3 && W92EnchHeld.enchStaff == st0 + 3 && W92EnchHeld.enchHeldSaved == s0 + 3 * (cos + wat));

        // ---------------------------------------------------------------- wiring (source)
        String en = body(sa, "void w8Enchant() {", "/** w92 (-Dbots.magic.enchant.heldRunes): the mage's own count");
        check("W1 one plan site, behind the flag, before enchQty", count(sa, "W92EnchHeld.plan(") == 1 && en.contains("if (W92EnchHeld.ON) {")
                && en.indexOf("W92EnchHeld.plan(") < en.indexOf("W8Polish.enchQty("));
        check("W2 the staff element comes from W6Magic.staffRune (no new table)", en.contains("W6Magic.staffRune(") && !en.contains("1383"));
        check("W3 off path untouched: every w92 branch tests hp (null when off)", count(en, "hp != null") >= 3 && count(en, "hp == null") == 1
                && en.contains("if (hp != null && hp.free(rn[0], W8Polish.COSMIC, e[3])) continue;"));
        check("W4 no new pay site: Wallet.pay / Ledger.consume counts as t99", count(en, "Ledger.Wallet.pay(") == 1 && count(en, "Ledger.consume(") == 2);
        check("W5 the old unit line is kept verbatim", en.contains("long unit = (long) MarketBrain.chargePrice(e[0]) + MarketBrain.eitherPrice(W8Polish.COSMIC) + (long) MarketBrain.eitherPrice(e[3]) * e[4];"));

        System.out.println("[TestW92EnchHeld] " + (fail == 0 ? "PASS" : "FAIL") + " " + pass + "/" + (pass + fail));
    }
}
