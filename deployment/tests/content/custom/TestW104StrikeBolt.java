package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.function.IntUnaryOperator;
import java.util.regex.Pattern;

/**
 * w104-strikebolt (-Dbots.magic.strikeBolt, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW104StrikeBolt <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.magic.strikeBolt=true. The pure rules (W104StrikeBolt over W41Magic's ladder) are
 * called with fixed prices (elemental and mind runes 17, chaos 140); the SmartAdventurers wiring is read from the source.
 */
public final class TestW104StrikeBolt {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW104StrikeBolt] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static String readQ(String dir) { try { return read(dir, "SmartAdventurers.java"); } catch (Exception e) { return ""; } }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static String body(String src, String from, String to) { int a = src.indexOf(from); int b = a < 0 ? -1 : src.indexOf(to, a + 1); return a < 0 || b < 0 ? "" : src.substring(a, b); }

    static final IntUnaryOperator PRICE = id -> id == W41Magic.CHAOS ? 140 : id == W41Magic.DEATH ? 310 : 17;
    static final IntUnaryOperator LOTS = id -> 100_000, NONE = id -> 0;

    public static void main(String[] args) throws Exception {
        boolean on = Boolean.getBoolean("bots.magic.strikeBolt");
        System.out.println("[TestW104StrikeBolt] flag: strikeBolt=" + on + " perHour=" + W104StrikeBolt.PER_HOUR + " perBot=" + W104StrikeBolt.PER_BOT);

        // ---------------------------------------------------------------- flag and tail
        check("F1 ON follows its property (default off); caps default 10,000 / 2,500", W104StrikeBolt.ON == on
                && (System.getProperty("bots.magic.strikeBolt.perHour") != null || W104StrikeBolt.PER_HOUR == 10_000L)
                && (System.getProperty("bots.magic.strikeBolt.perBot") != null || W104StrikeBolt.PER_BOT == 2_500L));
        check("F2 tail() is \"\" off, the [StrikeBolt] counters on", on ? W104StrikeBolt.tail().startsWith(" [StrikeBolt] trips=0 picks=0,0,0,0,0,0,0,0 bought=0") && W104StrikeBolt.tail().contains(" hourGp=0/" + W104StrikeBolt.PER_HOUR)
                : W104StrikeBolt.tail().isEmpty());

        String w6 = W6Magic.line(0, 1);
        check("F3 W6Magic: anyOn() and the hourly line unchanged off (ends at staffRuneRefund); on, anyOn() and the line ends with the tail",
                on ? W6Magic.anyOn() && w6.endsWith(W104StrikeBolt.tail()) && w6.contains(" staffRuneRefund=" + W6Magic.staffRuneRefund + " [StrikeBolt] trips=")
                   : W6Magic.anyOn() == (W6Magic.TELE || W6Magic.ALCH_ALL || W6Magic.ANY_STAFF) && w6.endsWith(" staffRuneRefund=" + W6Magic.staffRuneRefund) && !w6.contains("StrikeBolt"));

        // ---------------------------------------------------------------- pick by level (runes held for every step)
        int[] lv = {1, 5, 9, 13, 17, 23, 29, 35};
        for (int i = 0; i < lv.length; i++) check("P" + (i + 1) + " Magic " + lv[i] + " -> step " + i + " (" + W41Magic.NAMES[i] + ")", W104StrikeBolt.pick(lv[i], LOTS, 0, PRICE) == i && W104StrikeBolt.top(lv[i]) == i);
        check("P9 Magic 41 and 99 stay on Fire Bolt (step 7, never blast); Magic 4 / 34 a step below", W104StrikeBolt.pick(41, LOTS, 1_000_000, PRICE) == 7 && W104StrikeBolt.pick(99, LOTS, 1_000_000, PRICE) == 7
                && W104StrikeBolt.top(99) == 7 && W104StrikeBolt.pick(4, LOTS, 0, PRICE) == 0 && W104StrikeBolt.pick(34, LOTS, 0, PRICE) == 6 && W104StrikeBolt.castable(99, LOTS) == 7);
        IntUnaryOperator water40 = id -> id == W41Magic.MIND || id == W41Magic.AIR || id == W41Magic.WATER ? 40 : 0;
        check("P10 40 Water Strike casts held beat buying Fire Bolt (Magic 35, a big budget)", W104StrikeBolt.pick(35, water40, 1_000_000, PRICE) == 1);
        check("P11 nothing held, budget 2,500: Water Strike (40 x 51 = 2,040; Earth Strike 2,720 does not fit)", W104StrikeBolt.pick(35, NONE, 2_500, PRICE) == 1
                && W104StrikeBolt.pick(35, NONE, 10_360, PRICE) == 7 && W104StrikeBolt.pick(35, NONE, 10_359, PRICE) == 6);
        check("P12 budget 0 and nothing held: Wind Strike (step 0, today's spell); castable none = -1", W104StrikeBolt.pick(35, NONE, 0, PRICE) == 0 && W104StrikeBolt.castable(35, NONE) == -1
                && W104StrikeBolt.castable(35, water40) == 1);

        // ---------------------------------------------------------------- rows on a basic staff
        boolean all = true;
        for (int i = 0; i <= 7; i++) {
            int[] r = W104StrikeBolt.row(i); int[] l = W41Magic.LADDER[i];
            boolean ok = r[0] == l[0] && r[1] == l[2] && r[2] == 1 && r[3] == W41Magic.AIR && r[4] == l[5] && (l[3] == 0 ? r.length == 5 : r.length == 7 && r[5] == l[3] && r[6] == l[4]);
            all &= ok && W104StrikeBolt.step(r[0]) == i;
        }
        check("R1 row(i, 0): every rune charged (catalyst, air, element), no free staff rune; step(id) maps back; blast ids are -1", all
                && W104StrikeBolt.step(24) == -1 && W104StrikeBolt.step(38) == -1 && W104StrikeBolt.row(9)[0] == 20 && W104StrikeBolt.row(-3)[0] == 1);
        check("R2 castCost adds the third rune: Wind Strike 34, Water Strike 51, Fire Strike 102, Wind Bolt 174, Fire Bolt 259",
                W41Magic.castCost(W104StrikeBolt.row(0), PRICE) == 34 && W41Magic.castCost(W104StrikeBolt.row(1), PRICE) == 51 && W41Magic.castCost(W104StrikeBolt.row(3), PRICE) == 102
                && W41Magic.castCost(W104StrikeBolt.row(4), PRICE) == 174 && W41Magic.castCost(W104StrikeBolt.row(7), PRICE) == 259);

        // ---------------------------------------------------------------- caps
        long t0 = 10_000_000L, pb = W104StrikeBolt.PER_BOT, ph = W104StrikeBolt.PER_HOUR;
        W104StrikeBolt.reset();
        long[] b1 = {0, 0};
        int a = W104StrikeBolt.spend(t0, pb - 100, b1, null), b = W104StrikeBolt.spend(t0 + 1, 101, b1, null);
        check("C1 per-bot room: " + (pb - 100) + " books, 101 more is refused (bot hour), the refusal books nothing", a == W104StrikeBolt.OK && b == W104StrikeBolt.CAP_BOT
                && b1[1] == pb - 100 && W104StrikeBolt.hourGp == pb - 100 && W104StrikeBolt.cappedBot == 1 && W104StrikeBolt.botRoom(b1, t0 + 2) == 100 && W104StrikeBolt.botRoom(null, t0) == pb);
        W104StrikeBolt.reset();
        long each = Math.max(1, Math.min(pb, 2_000)); int n = 0, res = W104StrikeBolt.OK;
        while (n < 1_000) { res = W104StrikeBolt.spend(t0, each, new long[]{0, 0}, null); if (res != W104StrikeBolt.OK) break; n++; }
        check("C2 fleet room: " + n + " bots x " + each + " gp fit " + ph + ", the next is refused (fleet hour)", res == W104StrikeBolt.CAP_FLEET && n == (int) (ph / each)
                && W104StrikeBolt.hourGp == n * each && W104StrikeBolt.cappedFleet == 1 && W104StrikeBolt.fleetRoom(t0) == ph - n * each);
        check("C3 the hours reset 3,600,000 ms after their start (bot and fleet)", W104StrikeBolt.spend(t0 + 3_600_001L, each, b1, null) == W104StrikeBolt.OK
                && W104StrikeBolt.hourGp == each && b1[1] == each && b1[0] == t0 + 3_600_001L && W104StrikeBolt.fleetRoom(t0 + 3_600_001L + 3_600_001L) == ph);
        W104StrikeBolt.reset(); long[] b2 = {0, 0};
        check("C4 a negative or overflowing cost is refused and books nothing", W104StrikeBolt.spend(t0, -5, b2, null) == W104StrikeBolt.BAD_COST
                && W104StrikeBolt.spend(t0, Long.MAX_VALUE, b2, null) == W104StrikeBolt.CAP_BOT && !W104StrikeBolt.hourRoom(10, Long.MAX_VALUE, 100) && !W104StrikeBolt.hourRoom(0, -1, 100)
                && b2[1] == 0 && W104StrikeBolt.hourGp == 0 && W104StrikeBolt.planned == 0);
        check("C5 a cap of 0: no room, budget 0, the pick is Wind Strike (the lane buys nothing)", !W104StrikeBolt.hourRoom(0, 1, 0) && W104StrikeBolt.room(0, t0, t0, 0) == 0
                && W104StrikeBolt.budget(5_000, W104StrikeBolt.room(0, t0, t0, 0), 10_000) == 0 && W104StrikeBolt.pick(35, NONE, W104StrikeBolt.budget(5_000, 0, 10_000), PRICE) == 0);
        check("C6 budget = min(purse quarter, bot room, fleet room), never negative", W104StrikeBolt.budget(675, 2_500, 10_000) == 675 && W104StrikeBolt.budget(5_000, 2_500, 10_000) == 2_500
                && W104StrikeBolt.budget(5_000, 2_500, 900) == 900 && W104StrikeBolt.budget(-4, 2_500, 900) == 0);
        W104StrikeBolt.reset(); long[] b3 = {0, 0};
        int lr = W104StrikeBolt.spend(t0, 500, b3, c -> false), lo = W104StrikeBolt.spend(t0, 500, b3, c -> true);
        check("C7 with the ladder on, a W41Magic.spend refusal refuses the buy (nothing booked here); a pass books", lr == W104StrikeBolt.CAP_LADDER && W104StrikeBolt.cappedLadder == 1
                && lo == W104StrikeBolt.OK && b3[1] == 500 && W104StrikeBolt.hourGp == 500 && W104StrikeBolt.bought == 1 && W104StrikeBolt.planned == 500);
        W104StrikeBolt.reset();
        W104StrikeBolt.trip(3, false, true); W104StrikeBolt.trip(-1, true, true); W104StrikeBolt.trip(0, true, false); W104StrikeBolt.booked(57); W104StrikeBolt.trip(9, true, true);
        check("C8 counters: trips (first pass only), picks by armed step, fellBack on an armed pass, casts", W104StrikeBolt.trips == 3 && W104StrikeBolt.PICKS[3] == 1 && W104StrikeBolt.PICKS[0] == 1 && W104StrikeBolt.fellBack == 1
                && W104StrikeBolt.casts == 57 && (!on || W104StrikeBolt.tail().contains(" picks=1,0,0,1,0,0,0,0 ") && W104StrikeBolt.tail().contains(" casts=57 ")));
        W104StrikeBolt.reset();

        // ---------------------------------------------------------------- fix1: every supplyNeeds call after the booking (review must-fix 1)
        int[] fs = W104StrikeBolt.row(3); java.util.List<int[]> o1 = new java.util.ArrayList<>(), o2 = new java.util.ArrayList<>(), o3 = new java.util.ArrayList<>();
        int n1 = W104StrikeBolt.tripCasts(false, 0, 150, pb, W41Magic.castCost(fs, PRICE)); W104StrikeBolt.fill(fs, n1, NONE, o1);
        long c1 = 0; for (int[] o : o1) c1 += (long) PRICE.applyAsInt(o[0]) * o[1];
        check("X1 first call: Fire Strike sized to the room (" + n1 + " casts), all three runes, cost = casts x 102", n1 == Math.max(40, Math.min(150, (int) (pb / 102))) && o1.size() == 3
                && o1.get(2)[0] == W41Magic.FIRE && o1.get(2)[1] == 3 * n1 && o1.get(0)[1] == n1 && o1.get(1)[1] == 2 * n1 && c1 == 102L * n1);
        int n2 = W104StrikeBolt.tripCasts(true, n1, 150, 0, 1); W104StrikeBolt.fill(fs, n2, NONE, o2);
        check("X2 second call after booking (purse casts 150, no room left): the booked count, third rune kept, same list", n2 == n1 && o2.size() == 3 && o2.get(2)[0] == W41Magic.FIRE
                && o2.get(2)[1] == o1.get(2)[1] && o2.get(0)[1] == o1.get(0)[1]);
        IntUnaryOperator part = id -> id == W41Magic.MIND ? n1 : id == W41Magic.AIR ? 2 * n1 : 0; // the Exchange paid mind + air, fire still short
        int n3 = W104StrikeBolt.tripCasts(true, n1, 150, 0, 1); W104StrikeBolt.fill(fs, n3, part, o3);
        long c3 = 0; for (int[] o : o3) c3 += (long) PRICE.applyAsInt(o[0]) * o[1];
        check("X3 third call after a part buy: only the third rune, at the booked count; never more than the booked cost", n3 == n1 && o3.size() == 1 && o3.get(0)[0] == W41Magic.FIRE
                && o3.get(0)[1] == 3 * n1 && c3 <= c1);
        check("X4 source: the booked branch reuses w104Casts before any spend; one spend and one booking in the block (set w104Casts = n)", args.length == 0
                || readQ(args[0]).contains("if (w104Booked) { W104StrikeBolt.fill(s, W104StrikeBolt.tripCasts(true, w104Casts, casts, 0, 1), this::held, out); return; }")
                && count(readQ(args[0]), "W104StrikeBolt.spend(") == 1 && readQ(args[0]).contains("w104Booked = true; w104Row = s; w104Casts = n;")
                && readQ(args[0]).indexOf("if (w104Booked) { W104StrikeBolt.fill(") < readQ(args[0]).indexOf("W104StrikeBolt.spend(now, cost, w104Hour"));

        // ---------------------------------------------------------------- lines
        Pattern fire = Pattern.compile(W104StrikeBolt.FIRE_RE);
        String wl = W104StrikeBolt.buyLine("Bot One", W104StrikeBolt.row(1), 23, 49, 2_499, 2_499), fb = W104StrikeBolt.buyLine("x", W104StrikeBolt.row(7), 40, 40, 10_360, 10_360);
        String al = W104StrikeBolt.armedLine("Bot One", W104StrikeBolt.row(3), 23, 100);
        check("L1 a Water Strike / Fire Bolt buy line and a Fire Strike armed line match the fire regexp: " + wl + " | " + al, fire.matcher(wl).find() && fire.matcher(fb).find()
                && fire.matcher(al).find() && al.equals("[Magic] strikebolt Bot One Fire Strike (Magic 23, basic staff) armed, 100 casts held")
                && wl.equals("[Magic] strikebolt Bot One Water Strike (Magic 23, basic staff) 49 casts for 2499 gp (hour 2499/" + W104StrikeBolt.PER_HOUR + ")"));
        String ws = W104StrikeBolt.buyLine("x", W104StrikeBolt.row(0), 3, 40, 1_360, 0), rf = W104StrikeBolt.refusedLine("x", W104StrikeBolt.row(4), 6_960, W104StrikeBolt.CAP_BOT),
                ld = W41Magic.batchLine("x", W41Magic.row(4, W41Magic.FIRE), 20, 40, "540 xp, done");
        check("L2 a Wind Strike buy or armed line, a refused line and a w41 ladder line do not match it", !fire.matcher(ws).find() && !fire.matcher(rf).find() && !fire.matcher(ld).find()
                && !fire.matcher(W104StrikeBolt.armedLine("x", W104StrikeBolt.row(0), 3, 40)).find()
                && rf.contains("refused: 6960 gp of runes for Wind Bolt is over the bot hour"));

        // ---------------------------------------------------------------- source: the wiring (SmartAdventurers needs a world) and nothing made
        if (args.length > 0) {
            String sa = read(args[0], "SmartAdventurers.java"), m6 = read(args[0], "W6Magic.java"), sf = read(args[0], "SeedFire.java");
            int blockA = sa.indexOf("        // ---- w104-strikebolt"), blockB = sa.indexOf("        /** W6 Magic: wears the basic staff (1379). */");
            String block = blockA > 0 && blockB > blockA ? sa.substring(blockA, blockB) : "", outside = blockA > 0 && blockB > blockA ? sa.substring(0, blockA) + sa.substring(blockB) : sa;
            boolean f4 = true; int hooks = 0;
            for (String ln : outside.split("\n")) { if (!ln.contains("W104StrikeBolt") && !ln.contains("w104")) continue; hooks++; if (!ln.contains("W104StrikeBolt.ON")) { f4 = false; System.out.println("[TestW104StrikeBolt]   unguarded: " + ln.trim()); } }
            check("F4 every SmartAdventurers line outside the w104 block that names the lane tests W104StrikeBolt.ON (" + hooks + " lines)", f4 && hooks == 6 && block.length() > 500);
            String pk = body(sa, "int[] pickTripSpell() {", "int top = 0, lvl = spell()[0];");
            check("W1 pickTripSpell: the lane before the wind strike lock, only on a worn basic staff under anyStaff",
                    pk.indexOf("if (W104StrikeBolt.ON && W6Magic.ANY_STAFF && wornBasicStaff()) return w104Pick();") >= 0
                    && pk.indexOf("if (W104StrikeBolt.ON && W6Magic.ANY_STAFF && wornBasicStaff()) return w104Pick();") < pk.indexOf("if (W6Magic.ANY_STAFF && wornBasicStaff()) return W6Magic.WIND_STRIKE;"));
            String sn = body(sa, "List<int[]> supplyNeeds() {", "if (st == RANGED) { int a = bestArrow();");
            check("W2 supplyNeeds: w104Needs only as the else of the w41 staff-of-fire hook, after the purse test",
                    sn.indexOf("if (W41Magic.ON && w41Staff()) w41Needs(s, casts, out);") > sn.indexOf("if (40 * cc > purse) return out;") && sn.indexOf("if (40 * cc > purse) return out;") > 0 && sn.indexOf("else if (W104StrikeBolt.ON && W6Magic.ANY_STAFF && wornBasicStaff()) w104Needs(s, casts, out);") - sn.indexOf("if (W41Magic.ON && w41Staff()) w41Needs(s, casts, out);") < 160
                    && sn.indexOf("else if (W104StrikeBolt.ON && W6Magic.ANY_STAFF && wornBasicStaff()) w104Needs(s, casts, out);") > sn.indexOf("if (W41Magic.ON && w41Staff()) w41Needs(s, casts, out);"));
            String eq = body(sa, "} else if (st == MAGIC) {\n                    int[] s = spell();", "bot.getEquipment().refresh();");
            int wsl = eq.indexOf("if (W6Magic.ANY_STAFF && wornBasicStaff()) s = W6Magic.WIND_STRIKE;"), cb = eq.indexOf("{ s = w104Castable(tripSpell); tripSpell = s; }"),
                    mv = eq.indexOf("for (int r : s.length > 6"), ct = eq.indexOf("castTrip = ready &&"), ar = eq.indexOf("w104Armed(s, castTrip);");
            check("W3 equipSupplies: w104Castable after the wind strike line and before the rune move; w104Armed after castTrip", wsl > 0 && wsl < cb && cb < mv && mv < ct && ct < ar
                    && eq.contains("if (W104StrikeBolt.ON && style5() && W6Magic.ANY_STAFF && wornBasicStaff()) { s = w104Castable(tripSpell);") && eq.contains("if (W104StrikeBolt.ON && style5() && W6Magic.ANY_STAFF && wornBasicStaff()) w104Armed(s, castTrip);"));
            check("W4 runesCheck already tests the third rune of a 7-number row (design caveat: verified, no change)", sa.contains("|| s.length > 6 && bot.getInventory().getAmount(s[5]) < s[6]) { bot.getProperties().setAutocastSpell(null);"));
            check("W5 shop fallback counts strike/bolt runes only behind the flag", sa.contains("|| W104StrikeBolt.ON && W41Magic.isRune(b[0]) || W41Magic.ON && W41Magic.isRune(b[0]);"));
            check("C9 booked once per trip: w104Needs returns when booked or Wind Strike; one booking site; reset at the trip start behind the flag",
                    block.contains("if (W104StrikeBolt.step(s[0]) <= 0) return;") && count(block, "w104Booked = true;") == 1
                    && count(sa, "if (W104StrikeBolt.ON) { w104Booked = false; w104Row = null; w104Count = 0; w104Casts = 0; w104Fell = false; }") == 1 && sa.indexOf("if (W104StrikeBolt.ON) { w104Booked = false;") > sa.indexOf("if (W41Magic.ON) w41Booked = false;"));
            check("C10 the ladder gate: with W41Magic.ON a booking also passes W41Magic.spend; the pick's room includes the ladder hour",
                    block.contains("W104StrikeBolt.spend(now, cost, w104Hour, W41Magic.ON ? c -> W41Magic.spend(now, c) : null)") && block.contains("if (W41Magic.ON) fleet = Math.min(fleet, W104StrikeBolt.room(W41Magic.hourGp, W41Magic.hourAt, now, W41Magic.HOUR_CAP));"));
            check("M1 the w104 block makes nothing: no Wallet, Ledger, give, sale, xp, Item or RNG call; prints only the lane's lines", !block.contains("Wallet.") && !block.contains("Ledger.") && !block.contains(".give(")
                    && !block.contains("addExperience") && !block.contains("new Item") && !block.contains("RNG") && !block.contains("Random") && !block.contains(".remove(") && count(block, "System.out.println(") == 3
                    && count(block, "System.out.println(W104StrikeBolt.") == 3);
            check("M2 W6Magic: one tail call, anyOn adds the flag", count(m6, "W104StrikeBolt.tail()") == 1 && m6.contains("+ \" staffRuneRefund=\" + staffRuneRefund + W104StrikeBolt.tail();")
                    && m6.contains("return TELE || ALCH_ALL || ANY_STAFF || W104StrikeBolt.ON; }"));
            SeedFire.Recipe sr = SeedFire.find("magic.strikeBolt");
            check("S1 SeedFire: the strikeBolt recipe (Magic 23, basic staff, Fire Strike runes, coins untouched) is a mages-only switch", sr != null && sr == SeedFire.find("bots.magic.strikeBolt")
                    && sr.coinsMin < 0 && sr.coinsSet < 0 && sr.bank[0][0] == 1379 && count(sf, "new Recipe(\"bots.magic.strikeBolt\"") == 1 && sf.contains("MAGES = {\"bots.magic.ladder\", \"bots.magic.strikeBolt\"};"));
            String c = read(args[0], "W104StrikeBolt.java");
            check("M0 W104StrikeBolt: no engine import, no coin, item, xp or RNG call", !c.contains("import core.") && !c.contains("Wallet.") && !c.contains("Ledger.") && !c.contains("addExperience")
                    && !c.contains("new Item") && !c.contains("Random") && !c.contains("RNG."));
        }

        System.out.println("[TestW104StrikeBolt] " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
