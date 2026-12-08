package content.custom;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * w117 (-Dnav.seaRecheck, default off; the test notes, L13 12-04). A trip whose walk is under way while the bot is
 * on the other side of the sea from its goal (Karamja against the mainland) re-runs goTo, which takes the boat or the paid
 * sea-crossing teleport. Live cause: the P90 climb-out (AfkTasks walk(), "climbed out of the dungeon") calls goTo in the same
 * tick as the ladder teleport, so goTo reads the underground tile, acrossSea() is false and the pending teleport skips the boat
 * and the crossing: the bot walked from the Falador exit at the sea and looped at 2924/2925,3217 until the Watchdog's 248 gp
 * rescue. Pure rules, no engine import. Flag off: never called (the hook is guarded), no line, no counter.
 */
final class W117SeaRecheck {
    private W117SeaRecheck() { }

    static final boolean ON = Boolean.getBoolean("nav.seaRecheck");
    /** Re-plans per leg at most (fix1: walk() resets the count on arrival; a goTo across the sea always ends in a boat, a teleport or finish(); the cap is a backstop). */
    static final int CAP = 3;
    static final AtomicInteger FIRED = new AtomicInteger(), CAPPED = new AtomicInteger();

    /**
     * True when walk() should hand this tick to goTo(state, dest): a bot (artificial), walking to a spot, bank or station,
     * no boat set, no teleport pending (it lands next tick; fix1: or a bots.realTeleAnim cast still in its 3 ticks, W50Look.telePending), not a shop walk's crossOnly runner (its own pulse drives the boat),
     * the goal across the sea from where it stands, and fewer than CAP re-plans on this runner.
     */
    static boolean fire(boolean artificial, boolean walkState, boolean boatSet, boolean telePending, boolean crossOnly, boolean across, int done) {
        if (!artificial || !walkState || boatSet || telePending || crossOnly || !across) return false;
        if (done >= CAP) { CAPPED.incrementAndGet(); return false; }
        FIRED.incrementAndGet();
        return true;
    }

    /** fix2 (afford gate, ab117r: broke bots crossed for 30 gp, paid the 180 gp sea-crossing teleport on the bank leg and could not
     *  come back): -Dnav.seaRecheck.reserve=N gp fixes the reserve; unset or <= 0 = computed by reserve() below. */
    static final long RESERVE = Long.getLong("nav.seaRecheck.reserve", 0L);
    static final AtomicInteger SKIPPED = new AtomicInteger();

    /**
     * fix2: the coins a re-plan needs before it crosses: override when > 0, else 2 x the crossing fare the re-plan would pay
     * (boatFare when goTo would take the boat, else teleFare) + the fare back to a mainland bank, taken as teleFare (the bank
     * legs off Karamja paid the sea-crossing teleport in ab117r: the bots' banks lie past TELEPORT_MIN from the Port Sarim landing).
     * Farm prices: boat 30 + 30 + 180 = 240 gp; teleport 180 x 3 = 540 gp.
     */
    static long reserve(long override, boolean boat, long boatFare, long teleFare) {
        if (override > 0) return override;
        return 2L * (boat ? boatFare : teleFare) + teleFare;
    }

    /** fix2: true = re-plan; false = this leg keeps the flag-off walk (counted in SKIPPED). */
    static boolean afford(long coins, long reserve) {
        if (coins >= reserve) return true;
        SKIPPED.incrementAndGet();
        return false;
    }

    static String skipLine(String bot, long coins, long reserve, int n) {
        return "[SeaRecheck] " + bot + " skips: coins " + coins + " < reserve " + reserve + " (" + n + ")";
    }

    /** fix3 (review re-check M1): bank legs swapped to a bank in boat range of the Port Sarim landing. */
    static final AtomicInteger BOAT_BANKS = new AtomicInteger();

    /**
     * fix3 M1 (ab117r: the bank leg off Karamja paid the 180 gp sea-crossing teleport to Ardougne, and the walk back from there
     * was a second 180): true when a bot on Karamja going TO_BANK to a mainland bank farther than teleMin from the Port Sarim
     * landing should bank instead within teleMin of it (Draynor, ~65 tiles), so goTo's farOn is false and both crossings of
     * the cycle are the 30 gp boat (60 gp instead of 360). on = W117SeaRecheck.ON at the call site.
     */
    static boolean boatBank(boolean on, boolean artificial, boolean toBank, boolean onKaramja, boolean destMainland, double destToLanding, int teleMin) {
        if (!on || !artificial || !toBank || !onKaramja || !destMainland) return false;
        return destToLanding > teleMin;
    }

    /**
     * fix3 M3: the reserve's "boat" test with goTo's own boat-branch terms (L4046 boatOk, telePending, coins >= fare; L4051
     * fareFits; the boarding NPC within BOAT_NEAR; the goal within TELEPORT_MIN of the landing). Any false = teleport reserve.
     */
    static boolean boatLeg(boolean boatOk, boolean telePending, boolean fareFits, long coins, long boatFare, boolean nearBoard, boolean landWithin) {
        return boatOk && !telePending && fareFits && coins >= boatFare && nearBoard && landWithin;
    }

    static String boatBankLine(String bot, String bank, int n) {
        return "[SeaRecheck] " + bot + " banks at " + bank + " by boat (" + n + ")";
    }

    static String line(String bot, int fx, int fy, int tx, int ty, int n) {
        return "[SeaRecheck] " + bot + " at " + fx + "," + fy + " walking to " + tx + "," + ty + " across the sea: re-planned the crossing (" + n + ")";
    }
}
