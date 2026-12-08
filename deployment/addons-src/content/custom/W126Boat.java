package content.custom;

/**
 * w126 (-Dbots.boat.direct, default off; the test notes). Pure rules for the Karamja boat: on a boat
 * failure before the fare is paid, board directly (30 gp from the pack and the engine sail, as SeamanDialoguePlugin.pay does)
 * instead of the paid teleport; with the fare already paid, wait GRACE ticks once for the landing. Wired in AfkTasks.w126.
 */
final class W126Boat {
    private W126Boat() { }
    static final boolean ON = Boolean.getBoolean("bots.boat.direct");
    static final int REACH = Integer.getInteger("bots.boat.direct.reach", 6), GRACE = 20;
    /** Board without the dialogue: flag on, a bot, not landed, fare not yet paid, not used on this boat, ground floor,
     *  still on the leaving shore, within REACH of the boarding spot, fare in the pack, free to move, no rum on the way back. */
    static boolean direct(boolean on, boolean bot, boolean landed, long spent, boolean used, int z, boolean out, boolean onKaramja,
                          double distBoard, int reach, int packCoins, int fare, boolean moveLocked, boolean rum) {
        return on && bot && !landed && spent <= 0 && !used && z == 0 && out != onKaramja && distBoard <= reach
            && packCoins >= fare && !moveLocked && !(rum && !out);
    }
    /** Fare already paid and the ship still sailing: wait GRACE ticks once, no teleport on top. */
    static boolean grace(boolean on, boolean landed, long spent, boolean graced) { return on && !landed && spent > 0 && !graced; }
}
