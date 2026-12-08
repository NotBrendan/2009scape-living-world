package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * w101 A4 u-bow root (the design notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW101Ubow <addons-src>/content/custom
 * Run bare (flags off) and with -Dartisans.ubow=true -Dartisans.sinewString=true. The recipe list is rebuilt from
 * artisan-recipes.json with TestW86SinewString.load (loadRecipes' own rule; Artisans cannot class-init outside a world).
 */
public final class TestW101Ubow {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW101Ubow] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String s, String part) { int n = 0, i = 0; while ((i = s.indexOf(part, i)) >= 0) { n++; i += part.length(); } return n; }

    /** Design table (pristine price_index): value per id; 9436/9438 throw so a read of a mid-chain price fails the test. */
    static int designValue(int id) {
        switch (id) {
            case 9436: case 9438: throw new IllegalStateException("value(" + id + ") read");
            case 2132: return 5;
            case 9440: return 12; case 9444: return 32; case 9446: return 46; case 9448: return 60; case 9450: return 80; case 9452: return 100;
            case 9420: return 12; case 9423: return 42; case 9425: return 150; case 9427: return 390; case 9429: return 960; case 9431: return 9600;
            case 9454: return 24; case 9457: return 74; case 9459: return 196; case 9461: return 450; case 9463: return 1040; case 9465: return 9700;
            case 9174: return 44; case 9177: return 94; case 9179: return 216; case 9181: return 470; case 9183: return 1060; case 9185: return 9720;
            default: return 1;
        }
    }

    static void reset() { W86Sinew.guardOk = null; W86Sinew.offWhy = null; W101Ubow.tierLive = null; W101Ubow.offWhy = null; W101Ubow.guardLine = null; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String ar = read(dir, "Artisans.java"), ws = read(dir, "W86Sinew.java"), wu = read(dir, "W101Ubow.java"), rec = read(dir, "artisan-recipes.json");
        String pt = read(dir, "PlayerTrades.java"), co = read(dir, "Companions.java");
        final boolean ub = Boolean.getBoolean("artisans.ubow"), sw = Boolean.getBoolean("artisans.sinewString");

        // F: flag and knobs
        check("F flag follows -Dartisans.ubow (" + ub + "), BOTH = ubow && sinewString (" + W86Sinew.BOTH + "), tiers '" + W101Ubow.TIERS + "' shelf " + W101Ubow.SHELF + " capHour " + W101Ubow.CAP_HOUR,
                W101Ubow.ON == ub && W86Sinew.BOTH == (ub && sw) && W101Ubow.SHELF == Math.max(0, Integer.getInteger("artisans.ubow.shelf", 10))
                        && W101Ubow.CAP_HOUR == Math.max(0, Integer.getInteger("artisans.ubow.capHour", 30)) && W101Ubow.TIERS.equals(System.getProperty("artisans.ubow.tiers", "bronze,iron")));

        // F2: flag off = train: json byte-identical (pinned da30e37 sha), 472 rows, no u-bow product; Artisans' new code all behind A4S
        // (W101Ubow is reached only through W86Sinew) except one raw flag read on the else of the addRows line, which only prints.
        String sha = hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Paths.get(dir, "artisan-recipes.json"))));
        Map<Integer, int[]> cook = new HashMap<>();
        List<Artisans.Recipe> base = TestW86SinewString.load(rec, cook);
        boolean noU = true; for (Artisans.Recipe r : base) if (W101Ubow.tierOfU(r.product) >= 0 || r.product == 9456) noU = false;
        int offAdded = W86Sinew.addRows(false, base);
        String elseLine = "else if (Boolean.getBoolean(\"artisans.ubow\")) System.out.println(\"[A4S] flags: sinewString=false ubow=true rows off: needs both artisans.ubow and artisans.sinewString\");";
        int addAt = ar.indexOf("if (A4S) W86Sinew.addRows(W86Sinew.BOTH, RECIPES);");
        check("F2 flag off: json sha " + sha.substring(0, 12) + " = da30e37, " + base.size() + " rows, no u product " + noU + ", addRows(off) adds " + offAdded + "; W101Ubow not in Artisans/PlayerTrades/Companions; one-flag line only prints",
                sha.equals("3c548709e2ad052aa24146b95b063fed240da46674bd4d57da9d6fcdc9a893ec") && base.size() == 472 && noU && offAdded == 0
                        && !ar.contains("W101Ubow") && !pt.contains("W101Ubow") && !co.contains("W101Ubow") && addAt > 0 && ar.indexOf(elseLine) > addAt
                        && count(ar, "artisans.ubow") == 3 && W86Sinew.shelfCap(false, 9454, 200) == 200 && W86Sinew.shelfCap(false, 9174, 200) == 200
                        && !wu.contains("Wallet") && !wu.contains("Ledger.") && !wu.contains("MarketBrain") && !wu.contains("Timer"));

        // 1: on: six u rows, ids and Fletching levels = server.jar UnfinishedCrossbowCraftInfo (oak/blurite excluded), never blurite
        List<Artisans.Recipe> on = TestW86SinewString.load(rec, new HashMap<>());
        int added = W86Sinew.addRows(true, on);
        StringBuilder jar = new StringBuilder(); int matched = 0; boolean jarOk = true;
        try {
            Class<?> k = Class.forName("content.global.skill.fletching.crossbow.UnfinishedCrossbowCraftInfo");
            for (Object e : (Object[]) k.getMethod("values").invoke(null)) {
                int st = (Integer) k.getMethod("getStockItemId").invoke(e), li = (Integer) k.getMethod("getLimbItemId").invoke(e);
                int u = (Integer) k.getMethod("getUnstrungCrossbowItemId").invoke(e), lv = (Integer) k.getMethod("getLevel").invoke(e);
                int t = W101Ubow.tierOfU(u);
                if (t < 0) { if (u != 9176) jarOk = false; continue; } // upstream oak line maps to the finished blurite bow: not copied
                Artisans.Recipe r = W101Ubow.ROWS[t];
                boolean ok = r != null && r.product == u && r.level == lv && r.inIds[0] == st && r.inIds[1] == li && r.inAmts[0] == 1 && r.inAmts[1] == 1 && r.amount == 1 && "FLETCHING".equals(r.trade);
                if (ok) matched++; else { jarOk = false; jar.append(" bad ").append(u); }
            }
        } catch (Throwable t) { jarOk = false; jar.append(" jar: ").append(t); }
        boolean blurite = true; for (Artisans.Recipe r : on) if (r.product == 9456 || r.inIds[0] == 9442) blurite = false;
        check("1 on: addRows adds " + added + " (" + on.size() + "); 6 u rows match server.jar (" + matched + "/6)" + jar + "; blurite never listed " + blurite,
                added == 8 && on.size() == 480 && matched == 6 && jarOk && blurite);

        // 2: pure tier rule (design cases)
        boolean c2 = W101Ubow.tierWhy(true, 44, 24, 12, 12, 5, true, true, true) == null              // equal U margin (24 = 12 + 12) -> on
                && W101Ubow.tierWhy(true, 28, 24, 12, 12, 5, true, true, true) != null               // value(X) 28 < inputs 29 -> off
                && W101Ubow.tierWhy(true, 29, 24, 12, 12, 5, true, true, true) == null               // X = inputs exactly -> on (>=)
                && W101Ubow.tierWhy(true, 44, 23, 12, 12, 5, true, true, true) != null               // U below stock + limbs -> off
                && W101Ubow.tierWhy(true, 44, 24, 12, 12, 5, true, true, false) != null              // no maker -> off
                && W101Ubow.tierWhy(true, 44, 24, 12, 12, 5, false, true, true) != null              // a floor good / no price row -> off
                && W101Ubow.tierWhy(true, 44, 24, 12, 12, 5, true, false, true) != null              // 9436/9438 untradeable -> off
                && W101Ubow.tierWhy(false, 44, 24, 12, 12, 5, true, true, true) != null;             // not picked -> off
        reset();
        boolean oneFlag = W101Ubow.check(false, TestW101Ubow::designValue, id -> true, on);
        String why1 = W101Ubow.offWhy;
        reset();
        List<Artisans.Recipe> noTeak = new ArrayList<>(); for (Artisans.Recipe r : on) if (r.product != 9440) noTeak.add(r); // no wooden-stock maker
        boolean[] pAll = W101Ubow.picked("all");
        boolean noMakerBronze = W101Ubow.check(true, TestW101Ubow::designValue, id -> true, noTeak) && !W101Ubow.live(0) == W101Ubow.PICKED[0];
        reset();
        boolean dflt = W101Ubow.check(true, TestW101Ubow::designValue, id -> true, on);
        String live = W101Ubow.tiersLive(), gline = W101Ubow.guardLine;
        reset();
        boolean loss = W101Ubow.check(true, id -> id == 9174 || id == 9177 ? 20 : designValue(id), id -> true, on); // X below inputs
        String whyLoss = W101Ubow.offWhy;
        reset();
        check("2 guard: pure cases " + c2 + "; one flag -> off (" + why1 + "); no maker -> tier off; design prices -> live " + live + " (picked " + W101Ubow.TIERS + "); losing X -> " + whyLoss + "; 'all' parses " + java.util.Arrays.toString(pAll),
                c2 && !oneFlag && why1 != null && why1.startsWith("needs both") && noMakerBronze
                        && dflt == (W101Ubow.PICKED[0] || W101Ubow.PICKED[1] || W101Ubow.PICKED[2] || W101Ubow.PICKED[3] || W101Ubow.PICKED[4] || W101Ubow.PICKED[5])
                        && (!W101Ubow.TIERS.equals("bronze,iron") || (live.equals("bronze,iron") && gline != null && gline.startsWith("[A4S] guard: bronze=live(X9174=44 in=29 U=24 sl=24)")
                                && gline.contains("iron=live(X9177=94 in=79 U=74 sl=74)") && gline.contains("steel=unpicked")))
                        && (!W101Ubow.TIERS.equals("bronze,iron") || (!loss && whyLoss != null && whyLoss.startsWith("no live crossbow tier (best X=") && whyLoss.contains("rhs=")))
                        && pAll[0] && pAll[5] && W101Ubow.picked("rune,adamantite")[5] && W101Ubow.picked("rune,adamantite")[4] && !W101Ubow.picked("blurite,oak")[0]);

        // 3: the margin guard never lets a loss row run: W86Sinew.skip on u rows / stringing rows of off tiers (and blurite) is true
        Artisans.Recipe xBronze = null, xBlurite = null, xIron = null;
        for (Artisans.Recipe r : on) { if (r.product == 9174) xBronze = r; if (r.product == 9176) xBlurite = r; if (r.product == 9177) xIron = r; }
        reset(); W86Sinew.guardOk = Boolean.TRUE; W101Ubow.tierLive = new boolean[]{true, false, false, false, false, false};
        boolean s3 = !W86Sinew.skip(W101Ubow.ROWS[0], id -> 1, id -> true) && W86Sinew.skip(W101Ubow.ROWS[1], id -> 1, id -> true)
                && !W86Sinew.skip(xBronze, id -> 1, id -> true) && W86Sinew.skip(xIron, id -> 1, id -> true) && W86Sinew.skip(xBlurite, id -> 1, id -> true)
                && !W86Sinew.skip(W86Sinew.stringRow, id -> 1, id -> true) && !W86Sinew.skip(on.get(0), id -> 1, id -> true)
                && W86Sinew.hidden(true, W101Ubow.ROWS[1]) && !W86Sinew.hidden(true, W101Ubow.ROWS[0]);
        W86Sinew.guardOk = Boolean.FALSE;
        boolean s3off = W86Sinew.skip(W101Ubow.ROWS[0], id -> 1, id -> true) && W86Sinew.skip(xBronze, id -> 1, id -> true) && W86Sinew.skip(W86Sinew.sinewRow, id -> 1, id -> true);
        reset();
        check("3 loss rows never run: live tier rows planned, off tier u + stringing rows and blurite skipped; guard failed -> all skipped; choose() wired",
                s3 && s3off && ar.contains("if (A4S && W86Sinew.skip(r, Artisans::value, Artisans::tradeable)) continue;"));

        // 4: shelf and hour cap
        boolean shelf = true;
        for (int t : new int[]{1, 10, 50, 300}) {
            for (int i = 0; i < 6; i++) if (W101Ubow.shelfCap(W101Ubow.U[i], t) != Math.min(t, W101Ubow.SHELF) || W101Ubow.shelfCap(W101Ubow.XBOW[i], t) != Math.min(t, W101Ubow.SHELF)) shelf = false;
            if (W101Ubow.shelfCap(9440, t) != t || W101Ubow.shelfCap(9420, t) != t) shelf = false;
        }
        long h0 = 901_000L * 3_600_000L; int cap = W101Ubow.CAP_HOUR, sk0 = W101Ubow.capSkips; Artisans.Recipe u0 = W101Ubow.ROWS[0];
        int booked = 0; boolean capOk = W86Sinew.capTimes(u0, h0, 28) == Math.min(28, cap);
        while (booked < cap) { int t = Math.min(28, cap - booked); capOk &= W86Sinew.fits(u0, h0 + 1, t); W86Sinew.bought(u0, h0 + 1, t); booked += t; }
        int after = W86Sinew.capTimes(u0, h0 + 2, 5); boolean refused = !W86Sinew.fits(u0, h0 + 2, 1); int next = W86Sinew.capTimes(u0, h0 + 3_600_000L, 5);
        check("4 shelf U/X <= " + W101Ubow.SHELF + " (stocks, limbs untouched) " + shelf + "; hour cap " + cap + ": full -> " + after + ", refused " + refused + ", capSkips +" + (W101Ubow.capSkips - sk0) + ", next hour " + next,
                shelf && (cap == 0 ? after == 0 && refused : capOk && after == 0 && refused && W101Ubow.capSkips - sk0 == 2 && next == Math.min(5, cap)));

        // 5: counters and the hour tail; PlayerTrades.want for a u row is the u shelf less bank
        int um = W101Ubow.ubowMade, xm = W86Sinew.xbowMade;
        W86Sinew.made(u0, 3); W86Sinew.made(xBronze, 2);
        W86Sinew.guardOk = Boolean.TRUE; W101Ubow.tierLive = new boolean[]{true, true, false, false, false, false};
        int w0 = W86Sinew.want(true, u0, 9440, 0), w4 = W86Sinew.want(true, u0, 9420, 4), wOther = W86Sinew.want(true, u0, 1511, 0);
        String tail = W101Ubow.tail(id -> 7);
        reset();
        check("5 counters: ubowMade +" + (W101Ubow.ubowMade - um) + " xbowMade +" + (W86Sinew.xbowMade - xm) + "; want stock " + w0 + " limbs(bank 4) " + w4 + " other " + wOther + ";" + tail,
                W101Ubow.ubowMade - um == 3 && W86Sinew.xbowMade - xm == 2 && w0 == W101Ubow.SHELF && w4 == Math.max(0, W101Ubow.SHELF - 4) && wOther == -1
                        && tail.matches(" ubowMade=\\d+ ucapSkips=\\d+ tiersLive=\\S+ shelfU=\\S+ shelfX=\\S+") && tail.contains("tiersLive=bronze,iron")
                        && ws.contains("hourLine(stockNow(SINEW), stockNow(STRING)) + (BOTH ? W101Ubow.tail(W86Sinew::stockNow) : \"\")"));

        System.out.println("[TestW101Ubow] SUMMARY " + pass + " pass, " + fail + " fail");
        System.exit(fail == 0 ? 0 : 1);
    }

    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
}
