package content.custom;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * w47-slayer (the test notes): -Dbots.slayer.ladder, default OFF. The rules; the engine side is W47Hooks.
 * Needs the Slayer errand with the live ladder switches (bots.slayer + vannaka + park + openCheck + fight.foodGate + fix6);
 * without them W47Hooks.ready() is false and every hook hands back what it was given.
 *
 * Why (live, 26 h, 88 Slayer bots, all combat 70-99): 623 of 635 errands went to Turael. Vannaka is only looked at after two
 * finished tasks in the session (584 errands never got that far), then needs two open tasks from his list; Mazchna did not
 * exist; banshees were offered but never open (the danger rule wants the earmuffs worn before the task is given); and 391
 * errands walked to Turael to find nothing open for a bot under 5,000 gp.
 *
 * On:
 *  1. The master by combat level, as the 2009 game has it: Turael, Mazchna 20, Vannaka 40, Chaeldar 70, Duradel 100. Chaeldar
 *     and Duradel stay with their own switches and rules (W9Chaeldar, W13Duradel: quest, food, open tasks); what they pick is
 *     kept. Below them the bot steps down: Vannaka when he has OPEN_MIN+ open tasks for this bot (no finished-task count),
 *     else Mazchna in Canifis (Priest in Peril, the fare over the Salve unless the bot is already there), else what the
 *     ladder said before (Turael). A rung picked here that ends without a task is not tried again for HOLD_MS.
 *  2. Slayer-only tasks at every master that hands them out: crawling hands (Slayer 5) and banshees (Slayer 15, earmuffs).
 *     A bot that qualifies and has no earmuffs buys them from the master at the 2009 shop price (200 gp, coins destroyed),
 *     keeping RESERVE gp, at most KIT_HOUR_CAP gp a world hour; they are worn at the trip's start and the engine's own
 *     equipment flag is set (a direct container add does not set it, and without it every hit on a banshee is zeroed).
 *  3. A bot under POOR gp that found nothing open at Turael does not walk there again for POOR_HOLD_MS while it stays poor.
 * No RNG draw anywhere in this class or in W47Hooks. This class reads properties and holds numbers and names only: no engine
 * class, no other custom class, no world.
 */
final class W47Slayer {
    private W47Slayer() { }

    static final String FLAG = "bots.slayer.ladder";
    static final boolean ON = Boolean.getBoolean(FLAG);

    /** Open tasks a rung picked here must have for the bot (Vannaka, Mazchna). */
    static final int OPEN_MIN = Math.max(1, Integer.getInteger(FLAG + ".openMin", 2));
    /** A rung picked here whose errand gave no task is left alone this long. */
    static final long HOLD_MS = Math.max(1, Integer.getInteger(FLAG + ".holdMin", 60)) * 60_000L;
    /** Nothing open at Turael for a bot under POOR gp: no Turael errand this long while it stays under POOR. */
    static final long POOR_HOLD_MS = Math.max(1, Integer.getInteger(FLAG + ".poorHoldMin", 180)) * 60_000L;
    /** Slayer.MIN_COINS (the "far + under 5k" line of the open check); TestW47Slayer reads the source for the same number. */
    static final long POOR = 5_000;
    /** Coins a bot keeps when it buys kit, and the kit coins the world may spend in one hour. */
    static final long RESERVE = Math.max(0, Long.getLong(FLAG + ".reserve", 5_000L));
    static final long KIT_HOUR_CAP = Boolean.getBoolean("bots.caps.seedOnly") ? W54Fix.cap(FLAG + ".kitHourCap", 2_000L) : Math.max(0, Long.getLong(FLAG + ".kitHourCap", 2_000L)); // w54 F17b
    static final long LOG_GAP_MS = 10 * 60_000L;

    // ---------------- the ladder ----------------

    static final int TURAEL = 0, MAZCHNA = 1, VANNAKA = 2, CHAELDAR = 3, DURADEL = 4, NONE = -1;
    /** Engine Master names and their combat requirement (TestW47Slayer E1 reads the engine's own numbers). */
    static final String[] RUNG = {"TURAEL", "MAZCHNA", "VANNAKA", "CHAELDAR", "DURADEL"};
    static final int[] RUNG_COMBAT = {3, 20, 40, 70, 100};
    /** Mazchna, npc 8274 (npc_spawns.json 3514,3513), Canifis. */
    static final int MAZ_X = 3514, MAZ_Y = 3513, MAZ_NPC_LEVEL = 40;

    static int index(String master) {
        if (master == null) return NONE;
        for (int i = 0; i < RUNG.length; i++) if (RUNG[i].equals(master)) return i;
        return NONE;
    }
    static String name(int rung) {
        if (rung < 0 || rung >= RUNG.length) return "none";
        return RUNG[rung].charAt(0) + RUNG[rung].substring(1).toLowerCase(Locale.ROOT);
    }

    /** The master a 2009 player of this combat level uses: the highest rung whose combat requirement is met. */
    static int rung(int combat) {
        int r = NONE;
        for (int i = 0; i < RUNG_COMBAT.length; i++) if (combat >= RUNG_COMBAT[i]) r = i;
        return r;
    }

    /** May this rung be looked at for the bot: its combat requirement, and not on hold after a fruitless errand. */
    static boolean rungDue(int rung, int combat, long holdUntil, long now) {
        return rung >= 0 && rung < RUNG_COMBAT.length && combat >= RUNG_COMBAT[rung] && now >= holdUntil;
    }

    /** A rung picked here is usable: its own gates passed and enough open tasks for the bot. */
    static boolean usable(boolean gates, int open) { return gates && open >= OPEN_MIN; }

    /**
     * The errand's master. base = what the switches before this one chose (NONE = no master). Chaeldar and Duradel (their own
     * switches' pick) and a Vannaka the old ladder already granted are kept. Else the bot steps down from its rung: Vannaka when
     * usable, then Mazchna when usable, then base. poorHold (only asked for a Turael base) = no errand at all.
     */
    static int choose(int combat, int base, boolean vannakaOk, boolean mazchnaOk, boolean poorHold) {
        if (combat <= 0) return base;
        if (base >= VANNAKA) return base;
        if (combat >= RUNG_COMBAT[VANNAKA] && vannakaOk) return VANNAKA;
        if (combat >= RUNG_COMBAT[MAZCHNA] && mazchnaOk) return MAZCHNA;
        if (base == TURAEL && poorHold) return NONE;
        return base;
    }

    /** The hold a pick leaves behind when it was not followed by a task from that master. */
    static long holdAfter(long pickedAt) { return pickedAt + HOLD_MS; }

    /** Nothing open at Turael, the bot is poor and the closed list says so: the time until which Turael is left alone. 0 = no hold. */
    static long poorUntil(boolean turael, long coins, String closed, long now) {
        return turael && coins < POOR && closed != null && closed.contains("under5k") ? now + POOR_HOLD_MS : 0;
    }
    static boolean poorHeld(long poorUntil, long coins, long now) { return poorUntil > 0 && now < poorUntil && coins < POOR; }

    /** The Mazchna errand needs a way over the Salve: already in Morytania, or a fare the errand rules let the bot pay. */
    static boolean mazchnaWay(boolean priestInPeril, boolean inMorytania, boolean canPayFare) { return priestInPeril && (inMorytania || canPayFare); }

    // ---------------- Slayer-only tasks ----------------

    /** Engine Tasks name, the hunt name key (lower case), the item, its equipment slot, its 2009 Slayer-master shop price, the
     *  effective combat a bot needs (crawling hands: the Slayer Tower rule in Brain.deadlyFor, 60), its name for the log. */
    static final String[] ONLY = {"CRAWLING_HAND", "BANSHEE"};
    static final String[] ONLY_KEY = {"crawling hand", "banshee"};
    static final int[] ONLY_ITEM = {0, 4166};
    static final int[] ONLY_SLOT = {-1, 0};
    static final int[] ONLY_PRICE = {0, 200};
    static final int[] ONLY_COMBAT = {60, 40};
    static final String[] ONLY_KIT = {"", "earmuffs"};
    static final int MIN_HP = 25;

    static int onlyIndex(String task) {
        if (task == null) return -1;
        for (int i = 0; i < ONLY.length; i++) if (ONLY[i].equals(task)) return i;
        return -1;
    }

    /** The table row whose kit a hunt of this name needs, or -1 (no kit, or not a Slayer-only hunt). */
    static int kitFor(String huntName) {
        if (huntName == null) return -1;
        String n = huntName.toLowerCase(Locale.ROOT);
        for (int i = 0; i < ONLY_KEY.length; i++) if (ONLY_ITEM[i] > 0 && n.contains(ONLY_KEY[i])) return i;
        return -1;
    }

    /** May the bot be given this Slayer-only task: the engine's Slayer level, combat, hitpoints, a hunt it may enter, the kit held. */
    static boolean qualifies(int idx, int slayer, int levelReq, int combat, int hp, boolean huntOpen, boolean kitHeld) {
        if (idx < 0 || idx >= ONLY.length) return false;
        if (slayer < levelReq || combat < ONLY_COMBAT[idx] || hp < MIN_HP || !huntOpen) return false;
        return ONLY_ITEM[idx] == 0 || kitHeld;
    }

    /** Why not, for the counters: "level", "gate" or "kit" (null = qualifies). */
    static String refusal(int idx, int slayer, int levelReq, int combat, int hp, boolean huntOpen, boolean kitHeld) {
        if (qualifies(idx, slayer, levelReq, combat, hp, huntOpen, kitHeld)) return null;
        if (idx < 0 || idx >= ONLY.length || slayer < levelReq || combat < ONLY_COMBAT[idx] || hp < MIN_HP) return "level";
        return huntOpen ? "kit" : "gate";
    }

    /** The kit at a job's start. WEAR: the hunt needs it and it is not on. OFF: it is on and this job does not need it. Else KEEP. */
    static final int KEEP = 0, WEAR = 1, OFF = 2;
    static int kitStep(boolean jobNeedsKit, boolean kitWorn) { return jobNeedsKit ? (kitWorn ? KEEP : WEAR) : kitWorn ? OFF : KEEP; }
    /** The hat to put back after the kit comes off: the one remembered when it went on, if the bot still holds it. 0 = none. */
    static int hatBack(int remembered, boolean stillHeld) { return remembered > 0 && stillHeld ? remembered : 0; }
    /** A cancel errand to Mazchna is off when the bot is west of the Salve and cannot pay the crossing. */
    static boolean cancelOff(boolean inMorytania, boolean canPayFare) { return !inMorytania && !canPayFare; }

    /** May the kit be bought now: a price, the purse keeps RESERVE, and the world's hour has the price left. */
    static boolean mayBuy(long coins, long price, long hourLeft) { return price > 0 && coins - price >= RESERVE && hourLeft >= price; }

    // ---------------- the kit hour (coins destroyed at the master's shop) ----------------

    static long hourNo = -1, hourSpent;
    static final AtomicLong spent = new AtomicLong();

    static long hour(long now) { return now / 3_600_000L; }
    static synchronized long hourLeft(long hour) { if (hour != hourNo) { hourNo = hour; hourSpent = 0; } return Math.max(0, KIT_HOUR_CAP - hourSpent); }
    static synchronized void spend(long hour, long gp) { if (hour != hourNo) { hourNo = hour; hourSpent = 0; } if (gp > 0) { hourSpent += gp; spent.addAndGet(gp); } }

    // ---------------- counters and lines ----------------

    static final AtomicInteger looks = new AtomicInteger(), raised = new AtomicInteger(), fruitless = new AtomicInteger(), poorHolds = new AtomicInteger(),
            poorSet = new AtomicInteger(), crossings = new AtomicInteger(), noFare = new AtomicInteger(), offered = new AtomicInteger(), refusedLevel = new AtomicInteger(),
            refusedGate = new AtomicInteger(), refusedKit = new AtomicInteger(), kitBought = new AtomicInteger(), kitWorn = new AtomicInteger(), kitOff = new AtomicInteger(),
            kitMissing = new AtomicInteger(), capped = new AtomicInteger();
    static final AtomicInteger[] picks = {new AtomicInteger(), new AtomicInteger(), new AtomicInteger(), new AtomicInteger(), new AtomicInteger()};
    static final AtomicInteger[] assigned = {new AtomicInteger(), new AtomicInteger(), new AtomicInteger(), new AtomicInteger(), new AtomicInteger()};
    static final AtomicInteger[] onlyAssigned = {new AtomicInteger(), new AtomicInteger()};
    static final AtomicInteger noneOut = new AtomicInteger();

    static void picked(int rung) { if (rung >= 0 && rung < picks.length) picks[rung].incrementAndGet(); else noneOut.incrementAndGet(); }

    static String five(AtomicInteger[] a) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.length; i++) b.append(i == 0 ? "" : ",").append(name(i)).append(':').append(a[i].get());
        return b.toString();
    }

    /** The decision line. */
    static String ladderLine(String bot, int combat, int eff, int rung, int base, String vannaka, String mazchna, int out, long coins) {
        return "[W47] ladder " + bot + " combat " + combat + "/" + eff + " rung " + name(rung) + " base " + name(base) + " vannaka " + vannaka + " mazchna " + mazchna
                + " -> " + name(out) + " (" + coins + " gp)";
    }

    /** The fire line: a task given by a master above Turael, or a Slayer-only task from any master. */
    static String assignedLine(String bot, String task, int amount, int master, int combat, int slayer, int rung, boolean only) {
        return "[W47] ladder " + bot + " assigned " + task + " x" + amount + " by " + name(master) + " (combat " + combat + ", Slayer " + slayer + ", rung " + name(rung)
                + (only ? ", Slayer-only" : "") + ")";
    }

    /** The hourly line. */
    static String line(boolean ready, long hourLeft) {
        return "[W47] on=[" + (ON ? "slayerLadder" : "") + "] ready=" + ready + " looks=" + looks + " picks=" + five(picks) + " none=" + noneOut + " raised=" + raised
                + " fruitless=" + fruitless + " poorSet=" + poorSet + " poorHolds=" + poorHolds + " crossings=" + crossings + " noFare=" + noFare
                + " assigned=" + five(assigned) + " only=offered:" + offered + ",hands:" + onlyAssigned[0] + ",banshees:" + onlyAssigned[1]
                + ",refusedLevel:" + refusedLevel + ",refusedGate:" + refusedGate + ",refusedKit:" + refusedKit
                + " kit=bought:" + kitBought + ",worn:" + kitWorn + ",off:" + kitOff + ",missing:" + kitMissing + ",capped:" + capped + ",spent:" + spent + ",hourLeft:" + hourLeft;
    }
}
