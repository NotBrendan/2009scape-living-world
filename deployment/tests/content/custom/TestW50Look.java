package content.custom;

import core.game.world.map.Location;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * w50-realism-look (the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW50Look <addons-src>/content/custom
 * Calls the pure rules of W50Look (look, perCast/Alch, levelFloor, staggerOk, cooled) and reads the wiring from the source
 * (SmartAdventurers cannot class-init outside a world): every hook line names its own flag.
 */
public final class TestW50Look {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW50Look] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "deployment/addons-src/content/custom";
        boolean anyFlag = Boolean.getBoolean("bots.stableLook") || Boolean.getBoolean("bots.realTeleAnim") || Boolean.getBoolean("bots.magic.alchPace")
                || Boolean.getBoolean("bots.watchdog.spotCooldown") || Boolean.getBoolean("bots.logoutStagger") || Boolean.getBoolean("bots.jobLevelFloor");

        // ---- flags off: nothing on, the guarded rules are identity and print nothing
        PrintStream out = System.out; ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true, "UTF-8"));
        boolean anyOn = W50Look.ANY;
        double f0 = W50Look.levelFloor(5, 90, false, false); // the hook's wrapper: reads LEVEL_FLOOR
        W50Look.floorDone(null, 90, "x");
        boolean st0 = W50Look.staggerOk("NeverWaited1", 1000L);
        System.setOut(out);
        if (!anyFlag) {
            check("flags off: W50Look.ANY is false", !anyOn);
            check("flags off: level floor wrapper is x1.0", f0 == 1.0);
            check("flags off: no [W50] line printed", !buf.toString("UTF-8").contains("[W50]"));
            check("flags off: a bot that never waited takes a free slot at once", st0);
            check("flags off: no counters moved", W50Look.floored == 0 && W50Look.staggers == 0 && W50Look.looks == 0 && W50Look.teleCasts == 0 && W50Look.alchCasts == 0);
        } else System.out.println("[TestW50Look] (a lane flag is on: flags-off block skipped)");

        // ---- wiring: every hook line outside W50Look names one of the six flags
        String[] files = {"SmartAdventurers.java", "Spectacle.java", "Watchdog.java", "ServiceBots.java", "Ledger.java"};
        Pattern guard = Pattern.compile("W50Look\\.(STABLE|REAL_TELE|ALCH_PACE|SPOT_COOLDOWN|STAGGER|LEVEL_FLOOR)\\b");
        int hooks = 0, bad = 0;
        for (String f : files) for (String line : read(dir, f).split("\n")) if (line.contains("W50Look.")) { hooks++; if (!guard.matcher(line).find()) { bad++; System.out.println("  unguarded: " + f + ": " + line.trim()); } }
        check("wiring: 16 hook lines, each behind its flag (" + hooks + " found, " + bad + " unguarded)", hooks == 16 && bad == 0);
        String sa = read(dir, "SmartAdventurers.java");
        check("wiring: old alch pulse kept on the flags-off path", sa.contains("else GameWorld.getPulser().submit(new core.game.system.task.Pulse(2) { int i;"));
        check("wiring: old one-off give kept on the flags-off path", sa.contains("if (!W50Look.ALCH_PACE) Ledger.Wallet.give(bot, (long) alch * n);"));
        check("wiring: logout gate short-circuits with the flag off", sa.contains("OFFLINE.size() < COUNT * 2 / 5 && (!W50Look.STAGGER || W50Look.staggerOk("));
        check("wiring: realTeleAnim never on the shutdown path", read(dir, "Spectacle.java").contains("W50Look.REAL_TELE && !Ledger.Wallet.SHUTTING_DOWN"));

        // ---- R-07 stableLook
        int[] a1 = W50Look.look("Onemannoob258"), a2 = W50Look.look("Onemannoob258"), a3 = W50Look.look("ONEMANNOOB258");
        check("stableLook: same name, same look twice", java.util.Arrays.equals(a1, a2));
        check("stableLook: case-insensitive", java.util.Arrays.equals(a1, a3));
        Set<Integer> torso = new HashSet<>(), legs = new HashSet<>(), arms = new HashSet<>(), hands = new HashSet<>();
        int fem = 0; boolean valid = true;
        for (int i = 0; i < 100; i++) {
            int[] l = W50Look.look("Bot" + i * 7919 + "x" + i);
            fem += l[0];
            torso.add(l[3]); legs.add(l[6]); arms.add(l[4]); hands.add(l[5]);
            int[][] t = l[0] == 1 ? W50Look.FEMALE_LOOK : W50Look.MALE_LOOK;
            for (int s = 0; s < 7; s++) valid &= contains(t[s], l[1 + s]);
            valid &= contains(W50Look.HAIR_COLORS, l[8]) && contains(W50Look.TORSO_COLORS, l[9]) && contains(W50Look.LEG_COLORS, l[10]) && contains(W50Look.FEET_COLORS, l[11]) && contains(W50Look.SKIN_COLORS, l[12]);
        }
        int tAll = W50Look.MALE_LOOK[2].length + W50Look.FEMALE_LOOK[2].length, lAll = W50Look.MALE_LOOK[5].length + W50Look.FEMALE_LOOK[5].length;
        check("stableLook: every pick is from the gender's own table", valid);
        check("stableLook: torso styles covered " + torso.size() + "/" + tAll + " > 80%", torso.size() > 0.8 * tAll);
        check("stableLook: leg styles covered " + legs.size() + "/" + lAll + " > 80%", legs.size() > 0.8 * lAll);
        check("stableLook: more than the engine's 2 styles for arms/hands (" + arms.size() + ", " + hands.size() + ")", arms.size() > 4 && hands.size() > 4);
        check("stableLook: female share " + fem + "/100 near 30%", fem >= 15 && fem <= 45);

        // ---- R-10c alchPace: the per-cast amounts add up to today's one-off give
        boolean sums = true;
        for (long alch : new long[]{1, 768, 1_536, 9_000}) for (int n : new int[]{1, 3, 10}) { long s = 0; for (long c : W50Look.perCast(alch, n)) s += c; sums &= s == alch * n; }
        check("alchPace: per-cast coins sum to alch x n", sums);
        W50Look.Alch al = new W50Look.Alch(10, 768, 65.0);
        int casts = 0; for (int i = 0; i < 4; i++) casts += al.take(1);
        int flushed = al.take(Integer.MAX_VALUE); int after = al.take(1);
        check("alchPace: 4 casts then a flush pays the other 6, then nothing (" + casts + "+" + flushed + "+" + after + ")", casts == 4 && flushed == 6 && after == 0);
        check("alchPace: cadence is 5 ticks", W50Look.ALCH_TICKS == 5);
        // follow-up (merge review B): the bot logs out mid-batch; casts already paid went to its bank, the rest to the OFFLINE
        // queue (saved by Ledger.save), never to the bank of a logged-out Player whose profile was already written.
        { String nm = "W50TestAlcher"; String key = nm.toLowerCase(java.util.Locale.ROOT); Ledger.Wallet.OFFLINE.remove(key);
          long given0 = Ledger.GIVEN, credits0 = Ledger.GIVEN_CREDITS; long[] bank = {0};
          W50Look.Alch aOff = new W50Look.Alch(10, 768, 65.0); long q = 0;
          for (int i = 0; i < 4; i++) q += W50Look.payTo(nm, true, aOff, aOff.take(1), c -> bank[0] += c);
          q += W50Look.payTo(nm, false, aOff, aOff.take(Integer.MAX_VALUE), c -> bank[0] += c); // gone: the flush
          q += W50Look.payTo(nm, false, aOff, aOff.take(Integer.MAX_VALUE), c -> bank[0] += c); // a second flush pays nothing
          long off = Ledger.Wallet.OFFLINE.getOrDefault(key, 0L);
          check("alchPace offline: bank " + bank[0] + " + offline " + off + " == 768 x 10, none twice", bank[0] == 3072 && off == 4608 && q == 4608 && bank[0] + off == 7680);
          check("alchPace offline: queued coins counted as a mint (GIVEN, not GIVEN_CREDITS)", Ledger.GIVEN - given0 == 4608 && Ledger.GIVEN_CREDITS == credits0);
          check("alchPace offline: a zero take queues nothing", W50Look.payTo(nm, false, aOff, 0, c -> bank[0] += c) == 0 && Ledger.Wallet.OFFLINE.get(key) == 4608);
          Ledger.Wallet.OFFLINE.remove(key); }
        check("wiring: pay routes through payTo with isActive", read(dir, "W50Look.java").contains("payTo(b.getUsername(), b.isActive(), a, k, c -> Ledger.Wallet.give(b, c));"));

        // ---- R-04b jobLevelFloor
        check("levelFloor: cb 70 on a level-3 hunt x0.15", W50Look.levelFloor(true, 3, 70, false, false) == 0.15);
        check("levelFloor: cb 60 on level 14 x0.15", W50Look.levelFloor(true, 14, 60, false, false) == 0.15);
        check("levelFloor: level 15 untouched", W50Look.levelFloor(true, 15, 90, false, false) == 1.0);
        check("levelFloor: cb 59 untouched", W50Look.levelFloor(true, 3, 59, false, false) == 1.0);
        check("levelFloor: broke untouched", W50Look.levelFloor(true, 3, 90, true, false) == 1.0);
        check("levelFloor: errand/crew untouched", W50Look.levelFloor(true, 3, 90, false, true) == 1.0);
        check("levelFloor: off untouched", W50Look.levelFloor(false, 3, 90, false, false) == 1.0);

        // ---- R-08a stagger
        Random r = new Random(7);
        long t0 = 1_000_000L;
        boolean okFull = true; long min = Long.MAX_VALUE, max = 0;
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true, "UTF-8"));
        for (int i = 0; i < 200; i++) {
            String n = "Tired" + i; W50Look.staggerWait(n);
            okFull &= !W50Look.staggerOk(n, t0, r); // first free sighting: draws, waits
            long due = W50Look.WAIT.get(n.toLowerCase());
            okFull &= due >= t0 && due < t0 + W50Look.STAGGER_MS;
            okFull &= !W50Look.staggerOk(n, due - 1, r) && W50Look.staggerOk(n, due, r) && !W50Look.WAIT.containsKey(n.toLowerCase());
            min = Math.min(min, due - t0); max = Math.max(max, due - t0);
        }
        System.setOut(out);
        check("stagger: each waiting bot logs out at its own 0-15 min mark, not before", okFull);
        check("stagger: spread " + min / 1000 + "-" + max / 1000 + " s covers most of 15 min", max - min > 10 * 60_000L);
        check("stagger: a bot that never waited is not delayed", W50Look.staggerOk("Fresh1", t0, r));

        // ---- R-11b spot cooldown
        long now = 5_000_000L;
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true, "UTF-8"));
        W50Look.spotGaveUp("Onemannoob258", Location.create(2977, 3240, 0), Location.create(3100, 3240, 0), now);
        System.setOut(out);
        check("spotCooldown: same spot skipped", W50Look.cooled("onemannoob258", 2980, 3235, 0, now + 60_000));
        check("spotCooldown: the goal it was walking to skipped too", W50Look.cooled("Onemannoob258", 3100, 3240, 0, now));
        check("spotCooldown: 20 tiles off is fine", !W50Look.cooled("Onemannoob258", 2997, 3240, 0, now));
        check("spotCooldown: other floor is fine", !W50Look.cooled("Onemannoob258", 2977, 3240, 1, now));
        check("spotCooldown: other bot is fine", !W50Look.cooled("Someone1", 2977, 3240, 0, now));
        check("spotCooldown: back after 30 min", !W50Look.cooled("Onemannoob258", 2977, 3240, 0, now + 30 * 60_000L));

        System.out.println("[TestW50Look] " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static boolean contains(int[] a, int v) { for (int x : a) if (x == v) return true; return false; }
}
