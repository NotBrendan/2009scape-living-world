package content.custom;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * w56-followups (train-87 lane draft, the test notes): four follow-ups from the live reads of 11-26/27, each behind
 * its own default-off switch. Static init only reads system properties; the hour line's daemon timer starts only with a
 * w56 flag on. With every flag off no hook body runs: no line, no counter, no RNG draw (none of the four draws RNG on).
 *
 *   bots.con.hotspotCap   the house, parlour and chapel W13c (bots.con.hotspot) buys are booked against the con ladder's world
 *                         hour cap (W46Con.HOUR_CAP, bots.con.ladder), and refused when the hour has less left, as the ladder's
 *                         own house and parlour are (W46Hooks). Only while bots.con.ladder is on (no cap exists without it).
 *   bots.craft.spinAtTarget  a flax trip (bots.craft.spinJob) that reaches its trip target while still picking spins at the
 *                         wheel before the bank (the trip-target check sent it to the bank with raw flax, the gap smeltFix2
 *                         closed for ore); and one "spun N" line per wheel stop.
 *   bots.fight.poisonGate a poisonous hunt (SmartAdventurers.Brain.poisonous) is skipped unless the bot holds an antipoison,
 *                         bot stock has one to buy (potionBuys takes it before the trip), or its Hitpoints level is at least
 *                         bots.fight.poisonGate.hp (default 99).
 *   bots.smith.madeLine   log only: "[W56] smith made N x <item> <bot>" from the pack count after the anvil step (bots.smith.own).
 */
final class W56Follow {
    private W56Follow() { }

    static final boolean HOTSPOT_CAP = Boolean.getBoolean("bots.con.hotspotCap");
    static final boolean SPIN_AT_TARGET = Boolean.getBoolean("bots.craft.spinAtTarget");
    static final boolean POISON_GATE = Boolean.getBoolean("bots.fight.poisonGate");
    static final boolean SMITH_MADE = Boolean.getBoolean("bots.smith.madeLine");
    static final boolean ANY = HOTSPOT_CAP || SPIN_AT_TARGET || POISON_GATE || SMITH_MADE;

    /** Hitpoints margin for a poisonous hunt without antipoison. Default 99: the 24 h of deaths (phaseB-diag-B section 5) were combat 75-83 and one 113, so no level short of max was a safe margin against poison 55 with a pack of food. */
    static final int POISON_HP = Math.max(1, Integer.getInteger("bots.fight.poisonGate.hp", 99));
    /** A skip line once per bot and hunt in this many ms (the filter runs on every job choice). */
    static final long POISON_QUIET_MS = 30 * 60_000L;
    static final int BOW_STRING = 1777;

    static volatile int hotspotBooked, hotspotRefused, spinTargets, spun, spunItems, poisonSkip, poisonLines, made, madeItems;
    static volatile long hotspotGp;

    static {
        if (ANY) { // the hour line only with a lane flag on (own daemon timer, as W50Look)
            long ms = Long.getLong("w56.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w56-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String flags() { return (HOTSPOT_CAP ? "H" : "-") + (SPIN_AT_TARGET ? "S" : "-") + (POISON_GATE ? "P" : "-") + (SMITH_MADE ? "M" : "-"); }
    static String hourLine() {
        return "[W56] hour: hotspotBooked=" + hotspotBooked + " hotspotGp=" + hotspotGp + " hotspotRefused=" + hotspotRefused + " spinTarget=" + spinTargets
                + " spun=" + spun + " spunItems=" + spunItems + " poisonSkip=" + poisonSkip + " made=" + made + " madeItems=" + madeItems + " flags=" + flags();
    }

    // ------------------------------------------------------------------ 1 bots.con.hotspotCap

    /** Pure: may a hotspot purchase of gp be paid within the hour (the ladder's mayPay rule without the purse part, which W13c checks). */
    static boolean hourFits(long hourLeft, long gp) { return gp <= 0 || hourLeft >= gp; }

    /** Books gp against the ladder's world hour if it fits; false = refused (nothing booked). Pure on W46Con's hour counters. */
    static boolean book(long hour, long gp) {
        synchronized (W46Con.class) {
            if (!hourFits(W46Con.hourLeft(hour), gp)) return false;
            W46Con.spend(hour, gp);
            return true;
        }
    }

    /** W13c's house / parlour / chapel fee (flag on): under the ladder's hour cap when bots.con.ladder is on, else the plain fee. */
    static boolean hotspotPay(core.game.node.entity.player.Player p, long gp, String what) {
        if (!W46Con.ON) return Ledger.Wallet.payFee(p, gp, what);
        long hour = System.currentTimeMillis() / 3_600_000L;
        synchronized (W46Con.class) {
            if (!hourFits(W46Con.hourLeft(hour), gp)) {
                hotspotRefused++;
                System.out.println("[W56] hotspotCap refused " + gp + " gp " + what + " " + p.getUsername() + " (hour " + W46Con.hourSpent + "/" + W46Con.HOUR_CAP + ")");
                return false;
            }
            if (!Ledger.Wallet.payFee(p, gp, what)) return false;
            W46Con.spend(hour, gp);
            hotspotBooked++; hotspotGp += gp;
            System.out.println("[W56] hotspotCap booked " + gp + " gp " + what + " " + p.getUsername() + " (hour " + W46Con.hourSpent + "/" + W46Con.HOUR_CAP + ")");
            return true;
        }
    }

    // ------------------------------------------------------------------ 2 bots.craft.spinAtTarget

    /** Pure: at the trip target, spin first? (a bot, a SPIN chain, a banking trip, still picking, a wheel known). */
    static boolean spinFirst(boolean on, boolean artificial, boolean spinChain, boolean bank, boolean working, boolean wheel) {
        return on && artificial && spinChain && bank && working && wheel;
    }
    static String targetLine(String bot, int collected, int target) { return "[W56] spinAtTarget " + bot + " takes " + collected + " flax to the wheel before the bank (trip target " + target + ")"; }
    static void spinTarget(String bot, int collected, int target) { spinTargets++; System.out.println(targetLine(bot, collected, target)); }

    static String spunLine(int n, String bot, Object wheel) { return "[W56] spun " + n + " flax " + bot + " at " + wheel; }
    /** AfkTasks.Runner.afterProcess of a bot's SPIN step: the bow strings in the pack (the trip banks them every stop). */
    static void spun(String bot, int bowStrings, Object at) {
        if (bowStrings <= 0) return;
        spun++; spunItems += bowStrings;
        System.out.println(spunLine(bowStrings, bot, at));
    }

    // ------------------------------------------------------------------ 3 bots.fight.poisonGate

    /** Pure: skip a poisonous hunt? held = antipoison doses held (pack and bank), stock = antipoison(3)/(4)... in bot stock, hp = Hitpoints level. */
    static boolean poisonSkip(int held, int stock, int hp, int hpMargin) { return held <= 0 && stock <= 0 && hp < hpMargin; }
    /** Poison a food pack cannot outlast (npc poison severity 30+): the only hunts the gate holds back. 11-27 review review. */
    static boolean strongPoison(String hunt) { String n = hunt.toLowerCase(java.util.Locale.ROOT);
        return n.contains("tribesman") || n.contains("bush snake") || n.contains("poison spider") || n.contains("kalphite guardian"); }

    private static final Map<String, Long> QUIET = new ConcurrentHashMap<>();
    /** SmartAdventurers.Brain chooseJob / able (flag on, a poisonous hunt): true = skip it. log=false from able() (counts only the choice filter). */
    static boolean poisonGate(String bot, String hunt, int held, int stock, int hp, boolean log) {
        if (!poisonSkip(held, stock, hp, POISON_HP)) return false;
        if (log) {
            poisonSkip++;
            long now = System.currentTimeMillis();
            String k = bot + "|" + hunt;
            Long last = QUIET.get(k);
            if (last == null || now - last >= POISON_QUIET_MS) {
                QUIET.put(k, now); poisonLines++;
                System.out.println("[W56] poisonGate " + bot + " skips " + hunt + " (no antipoison, Hitpoints " + hp + " < " + POISON_HP + ")");
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ 4 bots.smith.madeLine

    /** Runner -> {product, pack count before the first anvil pulse of this stop}; weak keys: a halted runner drops out. */
    private static final Map<Object, Object[]> BASE = Collections.synchronizedMap(new WeakHashMap<>());
    /** SmithOwn.pulse, before the engine pulse runs (first pulse of a stop only). */
    static void smithBase(Object runner, int product, String name, int packNow) { BASE.putIfAbsent(runner, new Object[]{product, name, packNow}); }
    /** Pure: items made this stop. */
    static int madeCount(int base, int now) { return Math.max(0, now - base); }
    static String madeLine(int n, String item, String bot) { return "[W56] smith made " + n + " x " + item + " " + bot; }
    /** AfkTasks.Runner.afterProcess of a SMITH step (before the bank): the real count, from the pack. */
    static void smithMade(Object runner, core.game.node.entity.player.Player p) {
        Object[] b = BASE.remove(runner);
        if (b == null || p == null) return;
        int n = madeCount((Integer) b[2], p.getInventory().getAmount((Integer) b[0]));
        made++; madeItems += n;
        System.out.println(madeLine(n, String.valueOf(b[1]).toLowerCase(java.util.Locale.ROOT), p.getUsername()));
    }
    static int pending() { return BASE.size(); }
}
