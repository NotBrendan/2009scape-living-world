package content.custom;

import content.global.skill.construction.BuildHotspot;
import content.global.skill.construction.Decoration;
import content.global.skill.construction.Hotspot;
import content.global.skill.construction.HouseLocation;
import content.global.skill.construction.RoomProperties;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w46-con (the test notes): -Dbots.con.ladder, default off. Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW46Con <addons-src>/content/custom
 * Run it bare (flag off), with -Dbots.con.ladder=true, with the farm markers plus -Dsmartbots.seed.fire=con.ladder (seeded),
 * and with the seed flag but no farm markers (refused). The pure rules (W46Con, SeedFire) and the engine's own furniture
 * tables (through W46Hooks.pieces) are called; the wiring is read from the source (SmartAdventurers cannot class-init
 * outside a world), including that each hook sits behind the flag.
 */
public final class TestW46Con {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW46Con] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8).replace("\r\n", "\n"); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }

    /** A fake bot for SeedFire.give. */
    static final class Fake implements SeedFire.Target {
        final int[] lv = new int[30]; final java.util.Map<Integer, Integer> bank = new java.util.HashMap<>(); long coins; int[] at;
        public int level(int s) { return lv[s]; } public void raise(int s, int l) { lv[s] = l; }
        public int bank(int id) { return bank.getOrDefault(id, 0); } public void bankAdd(int id, int n) { bank.merge(id, n, Integer::sum); }
        public long coins() { return coins; } public void setCoins(long n) { coins = n; } public void addCoins(long n) { coins += n; }
        public void quest(String q) { } public void at(int x, int y, int z) { at = new int[]{x, y, z}; }
    }

    static final int[] NS = {500, 40, 0, 0, 0, 0}, NP = {8, 3, 30, 60, 90, 200};

    /** The piece the ladder builds: the best over the given rooms (an owned-room tie rule is not needed here), as "ROOM/HOTSPOT/DECORATION". */
    static String best(int plank, int planks, int level, String... rooms) {
        String out = "none"; int bx = 0, bl = 0;
        for (String rn : rooms) {
            Hotspot[] spots = RoomProperties.valueOf(rn).getHotspots();
            int[][] ps = W46Hooks.pieces(spots, plank);
            int i = W46Con.pickPiece(W46Hooks.rows(ps), planks, level);
            if (i < 0) continue;
            if (ps[i][4] > bx || ps[i][4] == bx && ps[i][3] > bl) { bx = ps[i][4]; bl = ps[i][3]; BuildHotspot bh = spots[ps[i][0]].getHotspot(); out = rn + "/" + bh.name() + "/" + bh.getDecorations()[ps[i][1]].name(); }
        }
        return out;
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String sa = read(dir, "SmartAdventurers.java"), mb = read(dir, "MarketBrain.java"), w = read(dir, "W46Con.java"), hk = read(dir, "W46Hooks.java"), w7 = read(dir, "W7cSkills.java");
        boolean on = Boolean.getBoolean("bots.con.ladder");
        System.out.println("[TestW46Con] flags: conLadder=" + on + " seedFire=" + SeedFire.ON + " (asked " + SeedFire.ASKED + ", farm " + Seed.ALLOWED + ")");

        // ---------------------------------------------------------------- flag
        check("F1 the constant follows its property (default off)", W46Con.ON == on && "bots.con.ladder".equals(W46Con.FLAG));
        check("F2 defaults (review fix 1): every 3rd trip end, 30 min between runs, 5,000 gp reserve, a quarter of the purse, 4,000 gp a run, 10,000 gp and 3 runs a world hour, no kitchen or dining room",
                System.getProperty("bots.con.ladder.every") != null || W46Con.EVERY == 3 && W46Con.GAP_MIN == 30 && W46Con.RESERVE == (Boolean.getBoolean("bots.con.plankSupply") ? 2_500 : 5_000) && W46Con.PURSE_PCT == 25 && W46Con.RUN_CAP == 4_000
                        && W46Con.HOUR_CAP == 10_000 && W46Con.HOUR_RUNS == 3 && W46Con.ROOM_MULT == 4 && W46Con.PACK == 27 && W46Con.MIN == 10 && W46Con.ROOMS_ON == Boolean.getBoolean("bots.con.ladder.rooms")
                        && w.contains("static final boolean ROOMS_ON = Boolean.getBoolean(FLAG + \".rooms\");"));

        // ---------------------------------------------------------------- the turn
        int due = 0; for (int n = 1; n <= 30; n++) if (W46Con.turnDue(n, 3, W46Con.offset("Some Bot", 3))) due++;
        check("T1 every 3rd trip end is a turn (10 of 30), spread by name; a seeded bot (every 1) turns at each", due == 10 && W46Con.turnDue(1, 1, 0) && W46Con.turnDue(7, 1, 0) && !W46Con.turnDue(0, 3, 0)
                && W46Con.offset("a", 3) >= 0 && W46Con.offset("a", 3) < 3 && W46Con.offset(null, 3) == 0 && W46Con.offset("x", 1) == 0);

        // ---------------------------------------------------------------- the planks
        check("R1 plank by level: plain 1-18, oak 19-34, teak 35-39, mahogany 40+", W46Con.topRung(1) == 0 && W46Con.topRung(18) == 0 && W46Con.topRung(19) == 1 && W46Con.topRung(34) == 1
                && W46Con.topRung(35) == 2 && W46Con.topRung(39) == 2 && W46Con.topRung(40) == 3 && W46Con.topRung(99) == 3 && W46Con.rungOf(8778) == 1 && W46Con.rungOf(1511) == -1);
        check("R2 logs, planks and sawmill fees are the plank run's own (SmartAdventurers.MILL, W7cSkills.PLAIN_ROW)", sa.contains("static final int[][] MILL = {{1521, 8778, 250}, {6333, 8780, 500}, {6332, 8782, 1500}};")
                && w7.contains("static final int[] PLAIN_ROW = {PLAIN_LOG, PLAIN_PLANK, 100};") && w7.contains("static final int PLAIN_LOG = 1511, PLAIN_PLANK = 960;")
                && java.util.Arrays.equals(W46Con.PLANK, new int[]{960, 8778, 8780, 8782}) && java.util.Arrays.equals(W46Con.LOG, new int[]{1511, 1521, 6333, 6332}) && java.util.Arrays.equals(W46Con.FEE, new int[]{100, 250, 500, 1500}));

        // ---------------------------------------------------------------- the purse
        check("B1 budget: a quarter of the purse, the run cap, the reserve and a missing house kept, the hour's rest; never below 0",
                System.getProperty("bots.con.ladder.runCap") != null || W46Con.budget(10_000, 0, 1_000_000) == 2_500 && W46Con.budget(100_000, 0, 1_000_000) == 4_000 && W46Con.budget(7_000, 0, 1_000_000) == 1_750
                        && (W141Plank.ON // w141 (-Dbots.con.plankSupply): reserve 2,500, so the reserve-bound cases move
                            ? W46Con.budget(7_000, 2_000, 1_000_000) == 1_750 && W46Con.budget(4_000, 0, 1_000_000) == 1_000 && W46Con.budget(3_000, 0, 1_000_000) == 500 && W46Con.budget(2_000, 0, 1_000_000) == 0
                            : W46Con.budget(7_000, 2_000, 1_000_000) == 0 && W46Con.budget(4_000, 0, 1_000_000) == 0) && W46Con.budget(100_000, 0, 700) == 700 && W46Con.budget(0, 2_000, 0) == 0 && W46Con.budget(100_000, 0, -500) == 0);
        check("B2 house: 1,000 gp (the estate agent's own line) + a 1,000 gp parlour; affords keeps the reserve", W46Con.houseCost(false, false) == 2_000 && W46Con.houseCost(true, false) == 1_000 && W46Con.houseCost(true, true) == 0
                && W46Con.HOUSE_GP == 1_000 && W46Con.PARLOUR_GP == RoomProperties.PARLOUR.getCost() && HouseLocation.RIMMINGTON.getLevelRequirement() == 1
                && W46Con.affords(3_000, 1_000, 2_000) && !W46Con.affords(2_999, 1_000, 2_000) && !W46Con.affords(5_000, -1, 0));
        check("B3 a further room: its level, 4 x its price held, the reserve kept", System.getProperty("bots.con.ladder.roomMult") != null || W46Con.roomOk(9, 5, 20_000, 5_000) && !W46Con.roomOk(9, 5, 19_999, 5_000)
                && !W46Con.roomOk(4, 5, 90_000, 5_000) && !W46Con.roomOk(50, 5, 90_000, 0));
        check("B4 review fix 1: house, parlour and rooms are paid only when the purse keeps the reserve AND the world's hour has the price left", W46Con.mayPay(W46Con.RESERVE + 1_000, 1_000, 1_000) && !W46Con.mayPay(W46Con.RESERVE + 1_000, 1_000, 999)
                && !W46Con.mayPay(W46Con.RESERVE + 999, 1_000, 99_999) && !W46Con.mayPay(99_999, 0, 99_999) && !W46Con.mayPay(99_999, 5_000, 0));
        check("B5 review fix 1: kitchen and dining room are never bought unless -Dbots.con.ladder.rooms is set; the parlour always may be; every purchase asks the hour first", W46Con.roomAllowed(0, false) && !W46Con.roomAllowed(1, false) && !W46Con.roomAllowed(2, false)
                && W46Con.roomAllowed(1, true) && W46Con.roomAllowed(2, true) && !W46Con.roomAllowed(3, true) && !W46Con.roomAllowed(-1, true)
                && hk.contains("if (room == null && !(W46Con.roomAllowed(s, W46Con.ROOMS_ON) && W46Con.mayPay(coins, rp.getCost(), W46Con.hourLeft(hour)) && (s == 0 || W46Con.roomOk(con, rp.getLevel(), coins, rp.getCost())))) continue;")
                && hk.contains("if (!W46Con.mayPay(Ledger.Wallet.coins(p), W46Con.HOUSE_GP, W46Con.hourLeft(hour)) || !Ledger.Wallet.payFee(p, W46Con.HOUSE_GP, \"house\")) { W46Con.noHouse++; return 0; }")
                && hk.contains("long budget = W46Con.budget(coins, houseCost, W46Con.hourLeft(hour) - houseCost);") && count(hk, "payFee(") == 2 && count(hk, "W46Con.mayPay(") == 2
                && hk.contains("W46Con.houses++; W46Con.spend(hour, W46Con.HOUSE_GP);") && hk.contains("W46Con.rooms++; W46Con.spend(hour, rp.getCost());"));

        // ---------------------------------------------------------------- supply
        int[] s;
        s = W46Con.supply(false, 30, 0, 0, 0, 0, 0, 250, 0, 0, NS, NP, 0);
        check("S1 banked planks: a pack, nothing bought, even with no budget and away from the Exchange", s != null && s[0] == W46Con.BANK && s[1] == 27 && s[2] == 0 && s[3] == 0 && s[5] == 0 && s[6] == 0);
        s = W46Con.supply(true, 0, 100, 400, 0, 100, 60, 250, 0, 0, NS, NP, 20_000);
        check("S2 at the Exchange the cheaper a plank wins: logs 60 + fee 250 beats planks at 400 (27 sawn, 8,370 gp)", s != null && s[0] == W46Con.MILL && s[1] == 27 && s[3] == 27 && s[2] == 0 && s[6] == 27 * 310);
        s = W46Con.supply(true, 0, 100, 300, 0, 100, 60, 250, 0, 0, NS, NP, 20_000);
        check("S3 planks at 300 beat logs 60 + fee 250; a tie buys (no sawmill walk)", s != null && s[0] == W46Con.BUY && s[2] == 27 && s[6] == 8_100 && W46Con.supply(true, 0, 100, 310, 0, 100, 60, 250, 0, 0, NS, NP, 20_000)[0] == W46Con.BUY);
        check("S4 away from the Exchange nothing is bought: no run with an empty bank, banked logs go to the sawmill for the fee alone",
                W46Con.supply(false, 0, 100, 300, 0, 100, 60, 250, 0, 0, NS, NP, 20_000) == null && W46Con.supply(false, 0, 100, 300, 9, 100, 60, 250, 0, 0, NS, NP, 20_000) == null
                        && (s = W46Con.supply(false, 0, 100, 300, 15, 100, 60, 250, 0, 0, NS, NP, 20_000)) != null && s[0] == W46Con.MILL && s[1] == 15 && s[3] == 0 && s[6] == 3_750);
        s = W46Con.supply(true, 4, 100, 300, 0, 0, 0, 250, 0, 0, NS, NP, 5_000);
        check("S5 the budget shrinks the run (4 banked + 16 bought at 300 = 4,800 gp); under 10 planks there is no run", s != null && s[0] == W46Con.BUY && s[1] == 20 && s[2] == 16 && s[6] == 4_800
                && W46Con.supply(true, 0, 100, 300, 0, 0, 0, 250, 0, 0, NS, NP, 2_999) == null && W46Con.supply(true, 0, 9, 300, 0, 0, 0, 250, 0, 0, NS, NP, 99_999) == null);
        s = W46Con.supply(true, 0, 0, 0, 0, 200, 30, 100, 1, 5, NS, NP, 20_000);
        check("S6 plain planks need a nail each: 5 held, 22 bought from the cheapest shelf that covers them (bronze at 8, iron has 40 but covers 22: iron at 3)", s != null && s[0] == W46Con.MILL && s[1] == 27 && s[4] == 1 && s[5] == 22 && s[6] == 27 * 130 + 22 * 3);
        s = W46Con.supply(true, 0, 0, 0, 0, 200, 30, 100, 2, 0, NS, NP, 20_000);
        check("S7 two nails a plank: 54 wanted, only bronze covers them", s != null && s[1] == 27 && s[4] == 0 && s[5] == 54 && s[6] == 27 * 130 + 54 * 8);
        s = W46Con.supply(false, 0, 0, 0, 27, 0, 0, 100, 1, 12, NS, NP, 20_000);
        check("S8 away from the Exchange the nails held bound the run (12); with fewer than 10 nails there is none, banked planks included", s != null && s[1] == 12 && s[5] == 0 && s[6] == 1_200
                && W46Con.supply(false, 0, 0, 0, 27, 0, 0, 100, 1, 9, NS, NP, 20_000) == null && W46Con.supply(false, 27, 0, 0, 0, 0, 0, 100, 1, 9, NS, NP, 20_000) == null);
        s = W46Con.supply(true, 0, 0, 0, 0, 200, 30, 100, 1, 0, new int[]{0, 14, 0, 0, 0, 0}, NP, 20_000);
        check("S9 a short nail shelf bounds the run (14 iron nails -> 14 planks)", s != null && s[1] == 14 && s[4] == 1 && s[5] == 14);
        boolean capOk = true; int seen = 0;
        for (int bp = 0; bp <= 30; bp += 6) for (int bl = 0; bl <= 30; bl += 10) for (int ps = 0; ps <= 60; ps += 20) for (int pp = 0; pp <= 900; pp += 300) for (long bud = 0; bud <= 30_000; bud += 3_000) for (int per = 0; per <= 1; per++) for (int ge = 0; ge <= 1; ge++) {
            int[] x = W46Con.supply(ge == 1, bp, ps, pp, bl, 50, 80, 500, per, 3, NS, NP, bud);
            if (x == null) continue;
            seen++;
            if (x[6] > bud || x[1] < W46Con.MIN || x[1] > W46Con.PACK || x[2] < 0 || x[3] < 0 || x[5] < 0 || (ge == 0 && (x[2] > 0 || x[3] > 0 || x[5] > 0)) || (x[2] > 0 && x[3] > 0)
                    || x[2] > ps || x[3] > 50 || (x[0] == W46Con.BANK && x[1] > bp) || (per == 1 && x[1] > 3 + x[5]) || (x[5] > 0 && x[4] < 0)) capOk = false;
        }
        check("S10 sweep (" + seen + " plans): a plan never costs more than its budget, is 10-27 planks, buys only at the Exchange, never more than the stock, and has a nail for every plain plank", capOk && seen > 500);

        // ---------------------------------------------------------------- the piece
        int[][] rows = {{2, 1, 58}, {4, 4, 115}, {3, 8, 87}, {8, 9, 228}, {3, 14, 87}};
        check("P1 the most XP the level and the planks allow; a tie takes the higher level; none when nothing fits", W46Con.pickPiece(rows, 27, 1) == 0 && W46Con.pickPiece(rows, 27, 4) == 1 && W46Con.pickPiece(rows, 27, 9) == 3
                && W46Con.pickPiece(rows, 7, 9) == 1 && W46Con.pickPiece(rows, 3, 14) == 4 && W46Con.pickPiece(rows, 3, 8) == 2 && W46Con.pickPiece(rows, 1, 99) == -1 && W46Con.pickPiece(null, 9, 9) == -1 && W46Con.pickPiece(new int[][]{{2, 1, 0}}, 9, 9) == -1);

        // ---------------------------------------------------------------- the engine's own furniture tables
        final String P = "PARLOUR", K = "KITCHEN", D = "DINING_ROOM";
        check("E1 plain planks, parlour only: crude chair 1, wooden bookcase 4 (never the hotspot switch's CHAIRS_1)", best(960, 27, 1, P).equals("PARLOUR/CHAIRS_3/CRUDE_CHAIR") && best(960, 27, 3, P).endsWith("/CRUDE_CHAIR")
                && best(960, 27, 4, P).equals("PARLOUR/BOOKCASE/WOODEN_BOOKCASE") && best(960, 27, 18, P).equals("PARLOUR/BOOKCASE/WOODEN_BOOKCASE") && best(960, 3, 8, P).endsWith("/WOODEN_CHAIR") && best(960, 1, 99, P, K, D).equals("none"));
        check("E2 plain planks with a kitchen: wooden larder from 9 (8 planks, 228 xp)", best(960, 27, 8, P, K, D).equals("PARLOUR/BOOKCASE/WOODEN_BOOKCASE") && best(960, 27, 9, P, K, D).equals("KITCHEN/LARDER/WOODEN_LARDER") && best(960, 7, 9, P, K).equals("PARLOUR/BOOKCASE/WOODEN_BOOKCASE"));
        check("E3 oak: chair 19, dining table or bench 22, armchair 26 without a dining room, carved oak table 31, oak larder 33", best(8778, 27, 18, P, K).equals("none") && best(8778, 27, 19, P, K, D).endsWith("/OAK_CHAIR")
                && best(8778, 27, 22, P, K, D).startsWith("DINING_ROOM/") && best(8778, 27, 26, P).endsWith("/OAK_ARMCHAIR") && best(8778, 27, 31, P, K, D).equals("DINING_ROOM/DINING_TABLE/DINING_TABLE_CARVED_OAK")
                && best(8778, 27, 33, P, K, D).equals("KITCHEN/LARDER/OAK_LARDER") && best(8778, 27, 33, P).equals("PARLOUR/BOOKCASE/OAK_BOOKCASE"));
        check("E4 teak: armchair 35, table or bench 38; mahogany: bookcase 40, table 52", best(8780, 27, 34, P, K, D).equals("none") && best(8780, 27, 35, P, K, D).endsWith("/TEAK_ARMCHAIR") && best(8780, 27, 38, P, K, D).startsWith("DINING_ROOM/")
                && best(8782, 27, 39, P, K, D).equals("none") && best(8782, 27, 40, P, K, D).equals("PARLOUR/BOOKCASE/MAHOGANY_BOOKCASE") && best(8782, 27, 52, P, K, D).equals("DINING_ROOM/DINING_TABLE/DINING_TABLE_MAHOGANY"));
        boolean lv = true, nails = true, one = true; int n = 0;
        for (int r = 0; r < W46Con.PLANK.length; r++) {
            int low = 99;
            for (String rn : W46Con.ROOMS) {
                Hotspot[] spots = RoomProperties.valueOf(rn).getHotspots();
                for (int[] p : W46Hooks.pieces(spots, W46Con.PLANK[r])) {
                    Decoration d = spots[p[0]].getHotspot().getDecorations()[p[1]];
                    n++; if (rn.equals("PARLOUR")) low = Math.min(low, p[3]);
                    if (d.getItems().length != 1 || d.getItems()[0].getId() != W46Con.PLANK[r] || p[2] != d.getItems()[0].getAmount() || p[4] != d.getExperience() || p[3] != d.getLevel()) one = false;
                    if (d.getNailAmount() > (r == 0 ? p[2] * W7cSkills.NAILS_PER : 0)) nails = false; // the plank run's nail a plank covers every plain piece; oak and better take none
                    if (spots[p[0]].getHotspot().name().equals("CHAIRS_1") || !W46Hooks.usable(spots[p[0]].getHotspot())) one = false;
                }
            }
            if (low != W46Con.RUNG_LEVEL[r]) lv = false;
        }
        check("E5 every ladder piece (" + n + ") is one plank type and nothing else, with the engine's own planks, level and XP; a plank's rung level is its first piece in the parlour (the room every ladder house has); the nails taken cover each plain piece", one && lv && nails && n >= 30);
        check("E6 the rooms: parlour 1 / 1,000 gp, kitchen 5 / 5,000, dining room 10 / 5,000 (the engine's), each on its own square next to the parlour, off the garden (4,3) and W13c's chapel (5,4)",
                RoomProperties.PARLOUR.getLevel() == 1 && RoomProperties.KITCHEN.getLevel() == 5 && RoomProperties.KITCHEN.getCost() == 5_000 && RoomProperties.DINING_ROOM.getLevel() == 10 && RoomProperties.DINING_ROOM.getCost() == 5_000
                        && String.join(",", W46Con.ROOMS).equals("PARLOUR,KITCHEN,DINING_ROOM") && java.util.Arrays.equals(W46Con.ROOM_X, new int[]{4, 3, 4}) && java.util.Arrays.equals(W46Con.ROOM_Y, new int[]{4, 4, 5})
                        && read(dir, "W13c.java").contains("GARDEN_X = 4, GARDEN_Y = 3, PARLOUR_X = 4, PARLOUR_Y = 4, CHAPEL_X = 5, CHAPEL_Y = 4;"));
        // a run by rule: Construction 9 with a kitchen and 27 plain planks -> 3 wooden larders (24) + 1 crude chair or less (3 left: a wooden chair at 8)
        int left = 27, lvl = 9, xp = 0, pcs = 0;
        for (int g = 0; g < 64 && left > 0; g++) {
            int bx = -1; int[] bp = null;
            for (String rn : new String[]{P, K}) { int[][] ps = W46Hooks.pieces(RoomProperties.valueOf(rn).getHotspots(), 960); int i = W46Con.pickPiece(W46Hooks.rows(ps), left, lvl); if (i >= 0 && ps[i][4] > bx) { bx = ps[i][4]; bp = ps[i]; } }
            if (bp == null) break;
            left -= bp[2]; xp += bp[4]; pcs++;
        }
        check("E7 a pack of plain planks at Construction 9 with a kitchen: 3 wooden larders and a wooden chair, 0 left, 771 xp (the old flat rate gives 783)", pcs == 4 && left == 0 && xp == 3 * 228 + 87);

        // ---------------------------------------------------------------- the hour
        if (!on) {
            long h0 = 7_000_001L;
            boolean open0 = W46Con.hourOpen(h0);
            for (int i = 0; i < W46Con.HOUR_RUNS; i++) W46Con.started(h0, 1, W46Con.MILL, 100);
            boolean shut = !W46Con.hourOpen(h0), next = W46Con.hourOpen(h0 + 1);
            W46Con.spend(h0 + 2, W46Con.HOUR_CAP);
            check("H1 the world's hour: " + W46Con.HOUR_RUNS + " runs then shut; a new hour opens; the gp cap shuts it too and leaves no budget", open0 && shut && next && !W46Con.hourOpen(h0 + 2) && W46Con.hourLeft(h0 + 2) == 0
                    && W46Con.budget(100_000, 0, W46Con.hourLeft(h0 + 2)) == 0 && W46Con.hourLeft(h0 + 3) == W46Con.HOUR_CAP);
            check("H2 the counter line", W46Con.line().startsWith("[W46] on=[conLadder] turns=0 runs=" + W46Con.HOUR_RUNS + " capped=0 noSupply=0 trips=0 byPlank=plain:0,oak:" + W46Con.HOUR_RUNS + ",teak:0,mahogany:0 banked=0 bought=0 sawn=" + W46Con.HOUR_RUNS + " spent="));
            // review fix 1, a world hour by rule: 25 rich houseless bots at the Exchange, oak at 60 gp a log, plain logs at 30; house and parlour are paid when the hour allows
            long h1 = 7_100_001L, purse = 40_000; int ran = 0, housed = 0; long before = W46Con.spent;
            for (int b = 0; b < 25; b++) {
                if (!W46Con.hourOpen(h1)) continue;
                long bud = W46Con.budget(purse, 2_000, W46Con.hourLeft(h1) - 2_000);
                int[] p1 = W46Con.supply(true, 0, 0, 0, 0, 500, 60, 250, 0, 0, NS, NP, bud);
                if (p1 == null) p1 = W46Con.supply(true, 0, 0, 0, 0, 500, 30, 100, 1, 0, NS, NP, bud);
                if (p1 == null) continue;
                W46Con.started(h1, 1, p1[0], p1[6]); ran++;
                long rest = purse - p1[6];
                if (W46Con.mayPay(rest, W46Con.HOUSE_GP, W46Con.hourLeft(h1))) { W46Con.spend(h1, W46Con.HOUSE_GP); rest -= W46Con.HOUSE_GP; if (W46Con.mayPay(rest, W46Con.PARLOUR_GP, W46Con.hourLeft(h1))) { W46Con.spend(h1, W46Con.PARLOUR_GP); housed++; } }
            }
            long hourGp = W46Con.spent - before;
            check("H3 review fix 1, a world hour of 25 rich houseless bots: " + ran + " runs, " + housed + " houses with a parlour, " + hourGp + " gp in all: never over the hour's " + W46Con.HOUR_CAP + " gp or " + W46Con.HOUR_RUNS + " runs, house and parlour counted",
                    System.getProperty("bots.con.ladder.hourCap") != null || ran >= 1 && ran <= W46Con.HOUR_RUNS && housed >= 1 && hourGp <= W46Con.HOUR_CAP && hourGp >= 2_000 + 10 * 133 && W46Con.hourLeft(h1) == W46Con.HOUR_CAP - hourGp);
        } else { check("H1 (hour counters are exercised in the flag-off run)", true); check("H2 (as H1)", true); check("H3 (as H1)", true); }

        // ---------------------------------------------------------------- wiring (read from the source)
        boolean gated = true; int lines = 0;
        for (String line : sa.split("\n")) {
            String t = line.trim();
            if (!t.contains("W46") && !t.contains("w46")) continue;
            if (t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue;
            lines++;
            if (!(t.startsWith("if (W46Con.ON") || t.startsWith("boolean w46Pending; int w46Count; long w46Next, w46Trip;"))) { gated = false; System.out.println("[TestW46Con] ungated: " + t.substring(0, Math.min(140, t.length()))); }
        }
        check("W1 every W46 statement in SmartAdventurers starts behind W46Con.ON (3 hooks + one line of Brain instance fields)", gated && lines == 4 && count(sa, "if (W46Con.ON") == 3 && count(mb, "if (W46Con.ON) TIMER.schedule(") == 1 && count(mb, "W46") == 2);
        int plan = sa.indexOf("if (W46Con.ON && W46Hooks.plan(this, bot, now)) return;"), base = sa.indexOf("if (planPlankRun(now)) return;");
        check("W2 the turn sits at the trip end right before the plank run's own roll (no RNG draw moves with the flag off)", plan > 0 && base > plan && sa.substring(plan, base).split("\n").length == 2 && !sa.substring(plan, base).contains("RNG."));
        int nailsAt = sa.indexOf("build = W7cHooks.useNails(bot, millPlank, build);"), w13 = sa.indexOf("build -= W13c.hotspot(bot, millPlank, build, W7cSkills.PLANK_TYPES);"), fur = sa.indexOf("if (W46Con.ON) try { build -= W46Hooks.furnish(bot, millPlank, build); } catch (Throwable t)"), old = sa.indexOf("if (build > 0) { bot.getBank().remove(new Item(millPlank,");
        check("W3 the build: after the nails are taken and W13c's chair, before the old use of the rest; exceptions caught", nailsAt > 0 && nailsAt < w13 && w13 < fur && fur < old);
        int fs = sa.indexOf("void finishShop() {"), w7t = sa.indexOf("W7cHooks.atExchange(this, bot, System.currentTimeMillis())) return;"), w46t = sa.indexOf("if (W46Con.ON && w46Trip != 0 && W46Hooks.atExchange(this, bot, System.currentTimeMillis())) return;"), ex = sa.indexOf("if (exchangeTrip) { // at the Grand Exchange");
        check("W4 the walk to the Exchange ends in finishShop after the W7c walk's line and before the kit buy; only while a ladder walk is open", fs > 0 && fs < w7t && w7t < w46t && w46t < ex);
        check("W5 no static W46 state in the hot classes: SmartAdventurers and MarketBrain declare nothing static for it; W46Hooks has no field at all",
                !Pattern.compile("static[^\\n(]*[wW]46").matcher(sa).find() && !Pattern.compile("static[^\\n(]*[wW]46").matcher(mb).find() && !Pattern.compile("(?m)^    (static|private|final)[^\\n(]*;\\s*$").matcher(hk).find() && !hk.contains("static {"));
        check("W6 W46Con is world-free (no import, no engine class); neither class draws a random number", !w.contains("import ") && !w.contains("core.") && !w.contains("Random") && !w.contains("RNG.") && !hk.contains("Random") && !hk.contains("RNG.next") && !hk.contains("Math.random"));
        check("W7 coins and items only leave: no Wallet.add, no Ledger.supply, no coin item; the only adds are bought nails, planks or logs (after Ledger.consume) and each piece takes its planks from the bank first",
                !hk.contains("Wallet.add") && !hk.contains("addCoins") && !hk.contains("Ledger.supply") && !hk.contains("995") && count(hk, ".add(it)") == 2 && count(hk, "packOrBank(bot, it)") == 2 && count(hk, "Ledger.consume(bot,") == 2
                        && hk.indexOf("if (!p.getBank().remove(new Item(plank, need))) { W46Con.failed++; break; }") > 0 && hk.indexOf("if (!p.getBank().remove(new Item(plank, need)))") < hk.indexOf("hs.setDecorationIndex(pieces[pick][1]);")
                        && count(hk, "Ledger.Wallet.payFee(p,") == 2 && !hk.contains("getInventory().add"));
        check("W8 the turn: needs bots.plankTypes, refused while shopping, on a run or walking, for a broke bot or a crew; the hour cap is read before anything is bought",
                hk.contains("if (!W7cSkills.PLANK_TYPES) { W46Con.needsTypes++; return false; }") && hk.contains("if (b.shopAt != null || b.mill != 0 || b.w46Trip > now || W53BoneFix.ON && W53BoneFix.hold(b.bone, bot)) return false;") /* w53: the gate gained the bots.con.boneFix clause, last */ && hk.contains("if (b.broke() || b.crew != null) return false;")
                        && hk.indexOf("if (!W46Con.hourOpen(hour)) { W46Con.capped++; return false; }") < hk.indexOf("Ledger.consume(bot,") && hk.contains("if (!W7cSkills.PLANK_TYPES || p == null || build <= 0 || W46Con.rungOf(plank) < 0) return 0;"));
        check("W9 the turn is spent only when a run starts; every outcome sets the next look (no loop at one trip end)", count(hk, "b.w46Pending = false;") == 1 && hk.contains("b.w46Pending = false; b.w46Next = now + gap();")
                && hk.contains("W46Con.noSupply++; b.w46Next = now + gap() / 3;") && hk.contains("b.w46Trip = b.shopDeadline; b.w46Next = now + gap() / 3; W46Con.trips++;") && hk.contains("if (n < 1) { W46Con.failed++; W46Con.spend(hour, paid); b.w46Next = now + gap(); return false; }"));
        check("W10 the fire line and its regex agree", Pattern.compile("^\\[W46\\] ladder .+ built \\d+ x .+ in its house \\(\\d+ (plank|oak plank|teak plank|mahogany plank)s, \\d+ xp, Construction \\d+ -> \\d+, removed \\d+\\)")
                .matcher("[W46] ladder Some Bot built 3 x oak larder, 1 x oak armchair in its house (27 oak planks, 1620 xp, Construction 33 -> 34, removed 3)").find()
                && hk.contains("\"[W46] ladder \" + p.getUsername() + \" built \" + what + \" in its house (\" + used + \" \" + W46Con.RUNG_NAME[W46Con.rungOf(plank)] + \"s, \" + xp + \" xp, Construction \" + con0 + \" -> \" + con(p) + \", removed \" + removed + \")\""));

        // ---------------------------------------------------------------- review fix 2: a room purchase never builds the house region or sets a teleport
        boolean grid = false; String why = "";
        java.io.PrintStream err0 = System.err, out0 = System.out;
        try {
            // the harness has no cache: Room.decorate prints its own chunk-load trace and goes on (in a world the chunk loads); keep that noise out of the result rows
            java.io.PrintStream quiet = new java.io.PrintStream(new java.io.ByteArrayOutputStream()); System.setErr(quiet); System.setOut(quiet);
            content.global.skill.construction.HouseManager hm = new content.global.skill.construction.HouseManager();
            hm.createNewHouseAt(HouseLocation.RIMMINGTON);
            content.global.skill.construction.Room got0 = W46Hooks.addRoom(hm, 0);
            content.global.skill.construction.Room[][][] g = hm.getRooms();
            grid = got0 != null && g[0][4][4] == got0 && got0.getProperties() == RoomProperties.PARLOUR && g[1][4][4] != null && g[1][4][4].getProperties() == RoomProperties.valueOf(W46Con.roofOf(got0.getExits()))
                    && g[0][4][3] != null && g[0][4][3].getProperties() == RoomProperties.GARDEN && g[0][3][4] == null && hm.getHouseRegion() == null && !hm.isLoaded()
                    && got0.getHotspot(BuildHotspot.CHAIRS_2) != null && got0.getHotspot(BuildHotspot.CHAIRS_2).getDecorationIndex() == -1 && W46Hooks.pieces(got0.getHotspots(), 960).length > 0;
            W46Hooks.addRoom(hm, 1);
            grid = grid && g[0][3][4].getProperties() == RoomProperties.KITCHEN && g[1][3][4] != null && hm.getHouseRegion() == null && !hm.isLoaded();
        } catch (Throwable t) { why = " " + t; } finally { System.setErr(err0); System.setOut(out0); }
        check("N1 review fix 2, on real engine objects: addRoom writes the room and its roof into the saved grid, the hotspots are empty and usable, and no house region exists afterwards (nothing constructed, nowhere to teleport)" + why, grid);
        check("N2 the roof follows buildRoom's own rule: 4 exits, 3 exits, 2 opposite exits; anything else the 3-exit roof", W46Con.roofOf(new boolean[]{true, true, true, true}).equals("ROOF_4_EXIT") && W46Con.roofOf(new boolean[]{true, true, true, false}).equals("ROOF_3_EXIT")
                && W46Con.roofOf(new boolean[]{true, false, true, false}).equals("ROOF_2_EXIT") && W46Con.roofOf(new boolean[]{true, true, false, false}).equals("ROOF_3_EXIT") && W46Con.roofOf(null).equals("ROOF_3_EXIT"));
        StringBuilder code = new StringBuilder();
        for (String line : hk.split("\n")) { String t = line.trim(); if (t.startsWith("*") || t.startsWith("/**") || t.startsWith("//")) continue; int c = line.indexOf(" // "); code.append(c < 0 ? line : line.substring(0, c)).append('\n'); }
        String hc = code.toString();
        check("N3 W46Hooks never calls the engine paths that move a player into a house: no buildRoom, reload, enter, construct or teleport",
                !hc.contains("BuildingUtils") && !hc.contains("reload(") && !hc.contains(".enter(") && !hc.contains("construct(") && !hc.contains("setTeleportLocation") && !hc.contains("Room.create(") && count(hc, "addRoom(h, slot);") == 1 && hc.contains("h.getRooms()[0][W46Con.ROOM_X[slot]][W46Con.ROOM_Y[slot]] = nr;"));

        // ---------------------------------------------------------------- the seed (farm worlds only)
        int CON = core.game.node.entity.skill.Skills.CONSTRUCTION;
        SeedFire.Recipe r = SeedFire.find("con.ladder");
        check("X1 SeedFire knows bots.con.ladder (short name too)", r != null && r == SeedFire.find("bots.con.ladder") && r.name.equals(W46Con.FLAG));
        Fake f = new Fake(); f.coins = 37; String got = r == null ? "" : SeedFire.give(f, r);
        check("X2 the seeded state: Construction 33, 40,000 gp, no planks, logs or nails, the Grand Exchange (" + got.trim() + ")", f.lv[CON] == 33 && f.coins == 40_000 && f.bank(8778) == 0 && f.bank(1521) == 0 && f.bank(960) == 0
                && f.at != null && Math.hypot(f.at[0] - 3165, f.at[1] - 3487) <= 30);
        // By rule from that state: not broke, every trip end a turn, the hour open; oak (33). At the Exchange with 27+ oak logs in stock at up to 400 gp the pack is sawn
        // (or oak planks bought when cheaper); house 1,000 + parlour 1,000 are kept back; after the run the purse still holds 4 x a kitchen, so the piece is the oak larder.
        long bud = W46Con.budget(f.coins, W46Con.houseCost(false, false), W46Con.HOUR_CAP - W46Con.houseCost(false, false));
        int[] sp = W46Con.supply(true, 0, 0, 0, 0, 150, 60, 250, 0, 0, NS, NP, bud), dear = W46Con.supply(true, 0, 0, 0, 0, 150, 400, 250, 0, 0, NS, NP, bud);
        long after = f.coins - (sp == null ? 0 : sp[6]);
        check("X3 proven to trigger at the default caps: the seeded bot is not broke, every trip end is a turn, budget " + bud + " gp; 12 oak logs at 60 gp are sawn for " + (sp == null ? -1 : sp[6]) + " gp; house and parlour fit purse and hour; no kitchen is bought; the pieces are 4 oak bookcases",
                System.getProperty("bots.con.ladder.runCap") != null || f.coins >= 400 && W46Con.turnDue(1, 1, 0) && W46Con.topRung(33) == 1 && bud == 4_000 && sp != null && sp[0] == W46Con.MILL && sp[1] == 12 && sp[6] == 12 * 310 && dear == null
                        && W46Con.mayPay(after, W46Con.HOUSE_GP, W46Con.HOUR_CAP - sp[6]) && W46Con.mayPay(after - 1_000, W46Con.PARLOUR_GP, W46Con.HOUR_CAP - sp[6] - 1_000) && !W46Con.roomAllowed(1, false)
                        && best(8778, 12, 33, P).equals("PARLOUR/BOOKCASE/OAK_BOOKCASE") && best(8778, 3, 33, P).equals("PARLOUR/BOOKCASE/OAK_BOOKCASE"));
        int[] none = W46Con.supply(true, 0, 0, 0, 0, 0, 60, 250, 0, 0, NS, NP, bud), plain = W46Con.supply(true, 0, 0, 0, 0, 80, 30, 100, 1, 0, NS, NP, bud);
        check("X4 with no oak on the Exchange (or oak too dear for the run cap) the seeded bot steps down to a full pack of plain planks and nails (wooden bookcases), " + (plain == null ? -1 : plain[6]) + " gp",
                System.getProperty("bots.con.ladder.runCap") != null || none == null && plain != null && plain[1] == 27 && plain[5] == 27 && plain[6] == 27 * 133 && best(960, 27, 33, P).equals("PARLOUR/BOOKCASE/WOODEN_BOOKCASE"));
        int[] big = W46Con.supply(true, 0, 0, 0, 0, 150, 60, 250, 0, 0, NS, NP, Math.min(20_000, 60_000 - 2_000));
        check("X4b the pair's raised caps (run 20,000, hour 60,000 / 6 runs, in the registry row's seeds string): a full oak pack, 8,370 gp", big != null && big[1] == 27 && big[6] == 8_370);
        SeedFire.Recipe[] act = {r};
        int in = 0; for (int b = 0; b < 75; b++) if (SeedFire.hasFor("Bot" + b, W46Con.FLAG, act, 20)) in++;
        check("X5 20% of a 75-bot world is picked by name hash (" + in + "), nobody for another switch or an empty list", in >= 8 && in <= 24 && !SeedFire.hasFor("Bot1", "bots.fish.ladder", act, 100) && !SeedFire.hasFor("Bot1", W46Con.FLAG, new SeedFire.Recipe[0], 100) && SeedFire.hasFor("Bot1", W46Con.FLAG, act, 100));
        boolean asked = System.getProperty("smartbots.seed.fire") != null;
        boolean mine = false; for (SeedFire.Recipe x : SeedFire.ACTIVE) if (x.name.equals(W46Con.FLAG)) mine = true;
        check("X6 refused off the farm: has(null) false; the recipe is active only when asked for on a farm world (asked " + asked + ", farm " + Seed.ALLOWED + ", active " + mine + ")",
                !SeedFire.has(null, W46Con.FLAG) && SeedFire.ON == (asked && Seed.ALLOWED) && (!mine || SeedFire.ON) && (SeedFire.ON || SeedFire.ACTIVE.length == 0) && (!asked || !Seed.ALLOWED || mine));

        System.out.println("[TestW46Con] " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
