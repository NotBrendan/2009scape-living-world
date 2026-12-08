package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w119 (-Dbots.magic.offTrip, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW119OffTrip <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.magic.offTrip=true. Pure rules (W119OffTrip) are called; the SmartAdventurers wiring
 * is read from the source (start() needs a world).
 * w119f: R4-R7 and R11 pin the w119 rule and run only with no knob set (defaults); K1-K7 follow whatever knob values the JVM
 * has (statics can't be re-read in one JVM), and K8 pins the ab119f ON set (-Dbots.magic.offTrip.every=1 .levelGap=30
 * .minCasts=20) when that set is given. H1 pins the off-bot name hash (Java int wrap; design finding A).
 */
public final class TestW119OffTrip {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW119OffTrip] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String a = read(dir, "SmartAdventurers.java").replace("\r\n", "\n"), w = read(dir, "W119OffTrip.java").replace("\r\n", "\n");
        boolean on = Boolean.getBoolean("bots.magic.offTrip");
        System.out.println("[TestW119OffTrip] flag: offTrip=" + on);

        check("F1 ON follows its property (default off)", W119OffTrip.ON == on);
        check("F2 counters start at 0", W119OffTrip.TRIPS.get() == 0 && W119OffTrip.BACKS.get() == 0 && W119OffTrip.CAPPED.get() == 0 && W119OffTrip.BOOKED_GP.get() == 0);
        check("F3 cap default 6,000 gp/h", W119OffTrip.PER_HOUR == Long.getLong("bots.magic.offTrip.perHour", 6_000L));

        // ---------------------------------------------------------------- pure rules
        int mine = 0, both = 0, n = 2000; String pick = null;
        for (int i = 0; i < n; i++) { String nm = "Bot" + i; boolean o = W119OffTrip.offBot(nm); if (o) { mine++; if (pick == null) pick = nm; } if (o && W8Polish.rangedMelee(nm)) both++; }
        check("R1 about 1 bot in 5 (" + mine + "/" + n + ")", mine > n / 5 - 120 && mine < n / 5 + 120);
        check("R2 never a bots.ranged.melee bot (other residue): overlap " + both, both == 0);
        check("R3 name case does not matter", W119OffTrip.offBot(pick.toUpperCase()) && !W119OffTrip.offBot(null));
        boolean dflt = W119OffTrip.EVERY == 3 && W119OffTrip.PURSE == 1_000 && W119OffTrip.LEVEL_GAP == 15 && W119OffTrip.MIN_CASTS == 40;
        if (dflt) {
        check("R4 off-trip: 3rd fight trip, 1,000 gp, npc <= Magic + 15", W119OffTrip.offTrip(true, pick, 3, 1, 16, 1_000));
        check("R5 not the 1st/2nd/4th trip, 6th yes", !W119OffTrip.offTrip(true, pick, 1, 1, 5, 5_000) && !W119OffTrip.offTrip(true, pick, 2, 1, 5, 5_000) && !W119OffTrip.offTrip(true, pick, 4, 1, 5, 5_000) && W119OffTrip.offTrip(true, pick, 6, 1, 5, 5_000));
        check("R6 purse 999: no", !W119OffTrip.offTrip(true, pick, 3, 1, 5, 999));
        check("R7 npc over Magic + 15: no", !W119OffTrip.offTrip(true, pick, 3, 1, 17, 5_000));
        } else System.out.println("[TestW119OffTrip] R4-R7, R11: knobs set, w119 default pins skipped");
        int ev = W119OffTrip.EVERY;
        check("R8 off (on=false) or trip 0: no", !W119OffTrip.offTrip(false, pick, ev, 1, 5, 5_000) && !W119OffTrip.offTrip(true, pick, 0, 1, 5, 5_000));
        String other = null; for (int i = 0; other == null; i++) if (!W119OffTrip.offBot("Bot" + i)) other = "Bot" + i;
        check("R9 a bot outside the 1 in 5: no", !W119OffTrip.offTrip(true, other, ev, 1, 5, 5_000));
        long[] plan = W6Magic.basicPlan(3_000, false, 15, 3, 0);
        check("R10 basicPlan with 3,000 gp, no staff: staff 15 + 100 casts; cost 315", plan != null && plan[0] == 15 && plan[1] == 100 && W119OffTrip.planCost(plan, 3) == 315);
        if (dflt) check("R11 enough casts: 0 held + 100 yes; 25 held + 0 bought no; 45 held yes; null no", W119OffTrip.enoughCasts(plan, 0) && !W119OffTrip.enoughCasts(new long[]{0, 0}, 25) && W119OffTrip.enoughCasts(new long[]{0, 0}, 45) && !W119OffTrip.enoughCasts(null, 99));

        // ---------------------------------------------------------------- w119f knobs (the test notes)
        int gap = W119OffTrip.LEVEL_GAP, mc = W119OffTrip.MIN_CASTS; long pu = W119OffTrip.PURSE;
        check("K1 knobs follow their properties, w119 defaults (every " + ev + ", purse " + pu + ", levelGap " + gap + ", minCasts " + mc + ")",
                ev == Math.max(1, Integer.getInteger("bots.magic.offTrip.every", 3)) && pu == Math.max(0, Integer.getInteger("bots.magic.offTrip.purse", 1_000))
                && gap == Math.max(0, Integer.getInteger("bots.magic.offTrip.levelGap", 15)) && mc == Math.max(1, Integer.getInteger("bots.magic.offTrip.minCasts", 40)));
        check("K2 source reads the four knobs with the w119 defaults 3 / 1000 / 15 / 40",
                w.contains("static final int EVERY = Math.max(1, Integer.getInteger(\"bots.magic.offTrip.every\", 3));")
                && w.contains("static final int PURSE = Math.max(0, Integer.getInteger(\"bots.magic.offTrip.purse\", 1_000));")
                && w.contains("static final int LEVEL_GAP = Math.max(0, Integer.getInteger(\"bots.magic.offTrip.levelGap\", 15));")
                && w.contains("static final int MIN_CASTS = Math.max(1, Integer.getInteger(\"bots.magic.offTrip.minCasts\", 40));")
                && w.contains("static final int MOD = 5, RESIDUE = 3;"));
        check("K3 every: trip EVERY and 2 x EVERY yes, trip EVERY+1 no unless EVERY is 1",
                W119OffTrip.offTrip(true, pick, ev, 1, 1, 5_000) && W119OffTrip.offTrip(true, pick, 2 * ev, 1, 1, 5_000)
                && W119OffTrip.offTrip(true, pick, ev + 1, 1, 1, 5_000) == (ev == 1));
        check("K4 levelGap: npc Magic + gap yes, Magic + gap + 1 no (Magic 1 and 10)",
                W119OffTrip.offTrip(true, pick, ev, 1, 1 + gap, 5_000) && !W119OffTrip.offTrip(true, pick, ev, 1, 2 + gap, 5_000)
                && W119OffTrip.offTrip(true, pick, ev, 10, 10 + gap, 5_000) && !W119OffTrip.offTrip(true, pick, ev, 10, 11 + gap, 5_000));
        check("K5 purse: PURSE yes, PURSE - 1 no", W119OffTrip.offTrip(true, pick, ev, 1, 1, pu) && (pu == 0 || !W119OffTrip.offTrip(true, pick, ev, 1, 1, pu - 1)));
        check("K6 minCasts: MIN held yes, MIN - 1 no, split held + bought yes, null no",
                W119OffTrip.enoughCasts(new long[]{0, 0}, mc) && (mc == 1 || !W119OffTrip.enoughCasts(new long[]{0, 0}, mc - 1))
                && W119OffTrip.enoughCasts(new long[]{0, mc / 2}, mc - mc / 2) && !W119OffTrip.enoughCasts(null, 99));
        check("K7 knob below its floor is clamped (every >= 1, minCasts >= 1, gap/purse >= 0)", ev >= 1 && mc >= 1 && gap >= 0 && pu >= 0);
        if (ev == 1 && gap == 30 && mc == 20 && pu == 1_000) {
            check("K8 ab119f set: every trip t=1,2,3 yes, t=0 no", W119OffTrip.offTrip(true, pick, 1, 1, 2, 1_000) && W119OffTrip.offTrip(true, pick, 2, 1, 2, 1_000)
                    && W119OffTrip.offTrip(true, pick, 3, 1, 2, 1_000) && !W119OffTrip.offTrip(true, pick, 0, 1, 2, 1_000));
            check("K8 ab119f set: Magic 1 npc 31 yes, npc 32 no; Magic 10 npc 40 yes; 999 gp no", W119OffTrip.offTrip(true, pick, 1, 1, 31, 1_000)
                    && !W119OffTrip.offTrip(true, pick, 1, 1, 32, 1_000) && W119OffTrip.offTrip(true, pick, 1, 10, 40, 1_000) && !W119OffTrip.offTrip(true, pick, 1, 1, 2, 999));
            check("K8 ab119f set: enoughCasts {0,0}/20 yes, /19 no, {0,5}/15 yes, null no", W119OffTrip.enoughCasts(new long[]{0, 0}, 20)
                    && !W119OffTrip.enoughCasts(new long[]{0, 0}, 19) && W119OffTrip.enoughCasts(new long[]{0, 5}, 15) && !W119OffTrip.enoughCasts(null, 20));
        } else System.out.println("[TestW119OffTrip] K8: not the ab119f knob set, skipped");
        check("H1 off-bot hash (int wrap): Critiode709, Scr0tum16 yes; Immef, Humble no",
                W119OffTrip.offBot("Critiode709") && W119OffTrip.offBot("Scr0tum16") && !W119OffTrip.offBot("Immef") && !W119OffTrip.offBot("Humble"));
        System.out.println("[TestW119OffTrip] fact: offBot Sea Turtles=" + W119OffTrip.offBot("Sea Turtles") + " Sea_Turtles=" + W119OffTrip.offBot("Sea_Turtles")
                + " (the hook hashes bot.getUsername(); the pair helper prints both forms)");

        long t0 = 7L * 3_600_000L + 10;
        long cap = W119OffTrip.PER_HOUR;
        check("R12 hour book: cap-1 then 1 fit, then 1 more refused and counted", W119OffTrip.book(t0, cap - 1) && W119OffTrip.book(t0 + 5, 1) && !W119OffTrip.book(t0 + 9, 1) && W119OffTrip.CAPPED.get() == 1 && W119OffTrip.hourUsed(t0) == cap);
        check("R13 next clock hour: the book resets", W119OffTrip.book(t0 + 3_600_000L, 1) && W119OffTrip.hourUsed(t0 + 3_600_000L) == 1 && W119OffTrip.BOOKED_GP.get() == cap + 1);
        check("R14 back line carries mag= and the weapon", W119OffTrip.backLine("Bot1", 1333, "Rune scimitar", true, 312, 3, 9).equals("[OffTrip] back Bot1 wears Rune scimitar (1333, own) mag=312 Magic 3->9"));
        check("R15 trip line", W119OffTrip.tripLine("Bot1", 3, 15, 100, 0, 12, "Goblins", 2_685, 315).startsWith("[OffTrip] Bot1 takes a basic staff (bought 15 gp) and 100 wind strikes (bought 100, planned 315 gp) to Goblins"));

        // ---------------------------------------------------------------- wiring (source)
        String back = "if (W119OffTrip.ON && w119On && trips != w119Trip) try { w119Back(); }";
        String trip = "if (W119OffTrip.ON && job.hunt != null && styleOf(bot) == MELEE && !w8RangedOn) try { w119OffTrip(job.hunt); }";
        int rb = a.indexOf("if (W8Polish.RANGED_MELEE && w8RangedOn) try { w8RangedBack(); }"), bk = a.indexOf(back), rt = a.indexOf("try { w8RangedTrip(job.hunt); }"), tk = a.indexOf(trip);
        check("W1 one back hook, ON first, right after the ranged.melee back hook", count(a, back) == 1 && bk > rb && bk - rb < 260);
        check("W2 one trip hook, ON first, right after the ranged.melee trip hook (never on a ranged trip)", count(a, trip) == 1 && tk > rt && tk - rt < 260);
        String rc = "if (W119OffTrip.ON && w119On && bot.getProperties().getAutocastSpell() != null)";
        check("W3 runesCheck: autocast off when out of runes, behind ON", count(a, rc) == 1 && a.indexOf(rc) > a.indexOf("void runesCheck() {"));
        int m = a.indexOf("void w119OffTrip(HuntMap.Hunt h) {"), me = a.indexOf("void w119Back() {");
        String body = a.substring(m, a.indexOf("\n        }\n", me));
        check("W4 buys only through w6BasicStaff (no Wallet/Ledger pay, consume, give or supply call in the w119 methods)", m > 0 && body.contains("w6BasicStaff();") && !body.contains("Wallet.pay(") && !body.contains("Ledger.consume(") && !body.contains("Wallet.give(") && !body.contains("Ledger.supply("));
        check("W5 the cap is booked before w6BasicStaff pays", body.indexOf("W119OffTrip.book(") > 0 && body.indexOf("W119OffTrip.book(") < body.indexOf("w6BasicStaff();"));
        check("W6 the melee weapon is recorded before the staff goes on and restored in w119Restore", body.indexOf("w119Weapon = ") < body.indexOf("w6BasicStaff();") && body.contains("wear(bot, w119Weapon)") && body.contains("wearMeleeWeapon();"));
        check("W7 W119OffTrip referenced only behind ON hooks or inside the w119 methods (+ review M-3 weaponByFoe skip)", count(a, "W119OffTrip.ON") == 4 && count(a, "styleOf(bot) == MELEE && !(W119OffTrip.ON && w119On)) try { w8WeaponByFoe(job.hunt); }") == 1);
        check("W8 rule class has no coin call and no engine import", !Pattern.compile("(Ledger|Wallet)\\.\\w+\\(").matcher(w).find() && !w.contains("import core"));
        check("W9 hour line timer only with the flag on", w.contains("if (ON) { // the hour line only with the flag on"));

        System.out.println("[TestW119OffTrip] " + (fail == 0 ? "ALL PASS" : "FAILURES") + " pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
