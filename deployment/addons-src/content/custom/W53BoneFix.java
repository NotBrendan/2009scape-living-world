package content.custom;

import core.game.node.entity.player.Player;

/**
 * w53-tests (-Dbots.con.boneFix, default off; the test notes; audit G11 follow-up): W46Hooks.plan's busy gate named
 * the plank run (mill) but not the bone run (bone), so with bots.con.ladder on a trip end could start a ladder run while a
 * bone run was still set. With this flag on the gate also holds a bot whose bone run is set. One hook in W46Hooks.plan,
 * after the old clauses, so with the flag off the line short-circuits exactly as before. No RNG, no timer, no engine refs
 * in the static init (only the system property is read).
 */
final class W53BoneFix {
    private W53BoneFix() { }

    static final boolean ON = Boolean.getBoolean("bots.con.boneFix");

    /** Times the gate held a bot for its bone run (flag on only). */
    static volatile int FIRES;

    /** Flag on only: true = the bot is on a bone run, the ladder turn waits. Logs "[W53] boneFix <name> bone=<n>" each time. */
    static boolean hold(int bone, Player bot) {
        if (bone == 0) return false;
        FIRES++;
        System.out.println("[W53] boneFix " + (bot == null ? "?" : bot.getUsername()) + " bone=" + bone + " fires=" + FIRES);
        return true;
    }
}
