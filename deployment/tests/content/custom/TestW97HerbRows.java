package content.custom;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * w97 (-Dbots.herb.moreRows, default off; the test notes). Plain java (no world):
 *   java -cp "<build>;server.jar" content.custom.TestW97HerbRows <addons-src>/content/custom
 * Run bare (flag off) and with -Dbots.herb.moreRows=true. Off: POT_ROWS, the names, the resume rule and the hourly line are
 * the t99 ones. On: restore 22, energy 26, defence 30 appended; pickPotion picks them by level and skips a row without its
 * secondary; the W37Craft wiring is read from the source.
 */
public final class TestW97HerbRows {
    static int pass, fail;
    static void check(String what, boolean ok) { System.out.println("[TestW97HerbRows] " + (ok ? "PASS " : "FAIL ") + what); if (ok) pass++; else fail++; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    static int count(String src, String what) { return src.split(Pattern.quote(what), -1).length - 1; }
    static int[] only(int n, int row, int v) { int[] a = new int[n]; a[row] = v; return a; }
    static int[] all(int n, int v) { int[] a = new int[n]; java.util.Arrays.fill(a, v); return a; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        String w = read(dir, "W37Craft.java").replace("\r\n", "\n");
        boolean on = Boolean.getBoolean("bots.herb.moreRows");
        System.out.println("[TestW97HerbRows] flag: moreRows=" + on);
        int n = W37Craft.POT_ROWS.length;

        // ---------------------------------------------------------------- flag, table, hourly line
        check("F1 ON follows its property (default off)", W97HerbRows.ON == on);
        check("F2 POT_ROWS: 5 rows off, 8 on; rows 0-4 keep their ids and indices",
                n == (on ? 8 : 5) && W37Craft.POT_ROWS[0][6] == 121 && W37Craft.POT_ROWS[1][6] == 115 && W37Craft.POT_ROWS[2][6] == 139
                && W37Craft.POT_ROWS[3][6] == 145 && W37Craft.POT_ROWS[4][6] == 157 && W37Craft.UNF_NAMES.length == n && W37Craft.FIN_NAMES.length == n
                && "KWUARM".equals(W37Craft.UNF_NAMES[4]) && "SUPER_STRENGTH".equals(W37Craft.FIN_NAMES[4]));
        int[][] base = {{1}, {2}};
        String[] nb = {"A"};
        check("F3 rows()/names() off return the same object; on append after the base",
                W97HerbRows.rows(false, base) == base && W97HerbRows.names(false, nb, W97HerbRows.FIN) == nb
                && W97HerbRows.rows(true, base).length == 5 && W97HerbRows.rows(true, base)[1] == base[1] && W97HerbRows.rows(true, base)[2] == W97HerbRows.ROWS[0]
                && W97HerbRows.names(true, nb, W97HerbRows.FIN).length == 4 && "DEFENCE_POTION".equals(W97HerbRows.names(true, nb, W97HerbRows.FIN)[3]));
        String line = W37Craft.line();
        int g = line.indexOf(" potGaveUp="), s = line.indexOf(" skip=busy:");
        String mid = g < 0 || s < 0 ? "?" : line.substring(g, s);
        check("F4 hourly line: off = t99 (' potGaveUp=N skip=busy:'), on = the potRows suffix right after potGaveUp",
                on ? mid.equals(" potGaveUp=" + W37Craft.potGaveUp + W97HerbRows.tail(W37Craft.FIN_NAMES)) && !line.endsWith(W97HerbRows.tail(W37Craft.FIN_NAMES))
                   : mid.equals(" potGaveUp=" + W37Craft.potGaveUp) && !line.contains(" potRows="));
        check("F5 tail names every row: " + W97HerbRows.tail(W37Craft.FIN_NAMES), W97HerbRows.tail(W37Craft.FIN_NAMES).startsWith(" potRows=attack_potion:")
                && W97HerbRows.tail(W37Craft.FIN_NAMES).split(",").length == n && W97HerbRows.tail(W37Craft.FIN_NAMES).contains("restore_potion:") == on);
        int r0 = W97HerbRows.RUNS[5]; W97HerbRows.used(5); W97HerbRows.used(-1); W97HerbRows.used(99);
        check("F6 used(row) counts per row, ignores bad rows", W97HerbRows.RUNS[5] == r0 + 1 && (!on || W97HerbRows.tail(W37Craft.FIN_NAMES).contains("restore_potion:" + (r0 + 1))));
        W97HerbRows.RUNS[5] = r0;

        // ---------------------------------------------------------------- the three rows
        int[][] t = W97HerbRows.ROWS;
        check("T1 restore 22 / energy 26 / defence 30: harralander 205->255 (clean 20, unf 97), ranarr 207->257 (clean 25, unf 99)",
                t.length == 3 && t[0][0] == 205 && t[0][1] == 255 && t[0][2] == 20 && t[0][3] == 97 && t[0][5] == 22 && t[0][6] == 127
                && t[1][0] == 205 && t[1][3] == 97 && t[1][5] == 26 && t[1][6] == 3010 && t[2][0] == 207 && t[2][1] == 257 && t[2][2] == 25 && t[2][3] == 99 && t[2][5] == 30 && t[2][6] == 133);
        check("T2 secondaries: eggs 223 and berries 239 bank/stock only (shop 0); chocolate dust 1975 shop 1 (shops.json 68, 223)",
                t[0][4] == 223 && t[0][7] == 0 && t[1][4] == 1975 && t[1][7] == 1 && t[2][4] == 239 && t[2][7] == 0);
        check("T3 no new row lies outside the 12..38 gap", t[0][5] > 12 && t[2][5] < 38 && t[0][5] < t[1][5] && t[1][5] < t[2][5]);

        // ---------------------------------------------------------------- pickPotion with the real table
        int rest = on ? 5 : 1;
        check("P1 Herblore 22 with restore inputs picks restore (off: strength, the new rows do not exist)",
                W37Craft.pickPotion(22, all(n, 9), all(n, 9), 3) == rest && (!on || W37Craft.pickPotion(22, only(n, 5, 9), only(n, 5, 9), 3) == 5));
        check("P2 Herblore 12 picks strength as before", W37Craft.pickPotion(12, all(n, 9), all(n, 9), 3) == 1 && W37Craft.pickPotion(11, all(n, 9), all(n, 9), 3) == 0);
        int[] noEggs = all(n, 9); if (on) noEggs[5] = 0;
        check("P3 missing secondary -> row skipped (Herblore 22, no eggs: strength)", W37Craft.pickPotion(22, all(n, 9), noEggs, 3) == 1);
        int[] noBerries = all(n, 9); if (on) noBerries[7] = 0;
        check("P4 Herblore 30: defence; no berries -> energy (on)", W37Craft.pickPotion(30, all(n, 9), all(n, 9), 3) == (on ? 7 : 1)
                && W37Craft.pickPotion(30, all(n, 9), noBerries, 3) == (on ? 6 : 1));
        check("P5 Herblore 38+: prayer still wins over defence; 99 = super strength", W37Craft.pickPotion(38, all(n, 9), all(n, 9), 3) == 2 && W37Craft.pickPotion(99, all(n, 9), all(n, 9), 3) == 4);
        check("P6 a shorter array (a t99 caller) = those rows have none", W37Craft.pickPotion(99, new int[]{9, 9, 9, 9, 9}, new int[]{9, 9, 9, 9, 9}, 3) == 4
                && W37Craft.pickPotion(30, new int[]{9, 9, 9, 9, 9}, new int[]{9, 9, 9, 9, 9}, 3) == 1);

        // ---------------------------------------------------------------- resume rule
        int[][] pr = W37Craft.POT_ROWS;
        check("R1 off: last row with leftovers wins (t99), always", W97HerbRows.resumeWins(false, pr, 2, 1) && W97HerbRows.resumeWins(false, pr, 4, 0));
        check("R2 on: the highest potion level wins (prayer over defence, energy over restore)", !on
                || W97HerbRows.resumeWins(true, pr, -1, 7) && !W97HerbRows.resumeWins(true, pr, 2, 7) && W97HerbRows.resumeWins(true, pr, 5, 6) && !W97HerbRows.resumeWins(true, pr, 6, 5));

        // ---------------------------------------------------------------- wiring (source)
        check("W1 table and names go through W97HerbRows behind its flag", count(w, "static final int[][] POT_ROWS = W97HerbRows.rows(W97HerbRows.ON, new int[][]{") == 1
                && count(w, "W97HerbRows.names(W97HerbRows.ON, new String[]{") == 2);
        check("W2 resume hook: resumeWins on the existing condition, resume = i kept", count(w, "if (left && w[5] <= level && secs[i] > 0 && W97HerbRows.resumeWins(W97HerbRows.ON, POT_ROWS, resume, i)) resume = i;") == 1);
        check("W3 counter only when ON, after potRuns++; hourly tail behind the flag", count(w, "potRuns++; herbsBought += r.bought; if (W97HerbRows.ON) W97HerbRows.used(row);") == 1
                && count(w, "(W97HerbRows.ON ? W97HerbRows.tail(FIN_NAMES) : \"\")") == 1 && count(w, "W97HerbRows.") == 14);
        check("W4 no new pay site: take( calls and Wallet.pay unchanged in count", count(w, "take(p, ") - count(w, "take(p, W93Leather.") - count(w, "take(p, lea, ") == 8 /* train-100: w93 leather 3 kit/leather takes, pinned by TestW93Leather */ && count(w, "Ledger.Wallet.pay(") == 1 && count(w, "Ledger.consume(") == 1);

        // ---------------------------------------------------------------- the engine enums (server.jar), when they load
        try {
            Class<?> herbs = Class.forName("content.global.skill.herblore.Herbs");
            Class<?> unf = Class.forName("content.global.skill.herblore.UnfinishedPotion"), fin = Class.forName("content.global.skill.herblore.FinishedPotion");
            int ok = 0;
            for (int i = 0; i < t.length; i++) {
                int[] r = t[i];
                boolean hb = false;
                for (Object h : herbs.getEnumConstants()) {
                    Object herb = herbs.getMethod("getHerb").invoke(h), prod = herbs.getMethod("getProduct").invoke(h);
                    if (id(herb) == r[0] && id(prod) == r[1] && (Integer) herbs.getMethod("getLevel").invoke(h) == r[2]) hb = true;
                }
                Object u = enumOf(unf, W97HerbRows.UNF[i]), f = enumOf(fin, W97HerbRows.FIN[i]);
                boolean ub = id(unf.getMethod("getIngredient").invoke(u)) == r[1] && id(unf.getMethod("getPotion").invoke(u)) == r[3] && (Integer) unf.getMethod("getLevel").invoke(u) <= r[5];
                boolean fb = id(fin.getMethod("getIngredient").invoke(f)) == r[4] && id(fin.getMethod("getPotion").invoke(f)) == r[6] && (Integer) fin.getMethod("getLevel").invoke(f) == r[5]
                        && fin.getMethod("getUnfinished").invoke(f) == u;
                if (hb && ub && fb) ok++;
            }
            check("E1 the 3 rows match the engine's Herbs, UnfinishedPotion and FinishedPotion: " + ok + "/3", ok == 3);
        } catch (Throwable e) {
            System.out.println("[TestW97HerbRows] SKIP E1 engine enums did not load outside a world: " + e);
        }

        System.out.println("[TestW97HerbRows] DONE " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
    static int id(Object item) throws Exception { return (Integer) item.getClass().getMethod("getId").invoke(item); }
    @SuppressWarnings({"unchecked", "rawtypes"})
    static Object enumOf(Class<?> c, String name) { return Enum.valueOf((Class) c, name); }
}
