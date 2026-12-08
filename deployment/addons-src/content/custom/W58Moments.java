package content.custom;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * w58-moments-a (the test notes): memorable player-bot moments, from the Gemini realism audit.
 *
 * bots.moments.blessHuman: a REAL player's gravestone gets blessed (Prayer 70, points over 10) or repaired (below 70) by the
 * nearest idle smart bot within 15 tiles with Prayer >= 10, through the stone's own engine option exactly as the crew path
 * (SmartAdventurers.crewBless) does it, so the engine charges the Prayer points. Once per grave, 10-minute cooldown per bot.
 * The scan is a world Pulse every 10 ticks, started from Announcer.startup only when the flag is on.
 *
 * Pets (bots.moments.pets) are NOT wired: the engine's only follower API (FamiliarManager/Pet) takes the bot's single
 * follower slot (Bob, combat familiars), writes petDetails into the bot's save and gives the pet item back on pickup.
 * Only the pure selection petKind() is here (tested), for a later lane; see the report's design note.
 *
 * Static init reads system properties only (no engine references); the hour timer starts only when a flag is on.
 */
final class W58Moments {
    static final boolean BLESS_HUMAN = Boolean.getBoolean("bots.moments.blessHuman");
    static final boolean ANY = BLESS_HUMAN;

    static final double RANGE = 15.0;               // tiles from the stone
    static final int MIN_PRAYER = 10;               // brief: Prayer >= 10 (the engine's bless needs 70, its repair 2)
    static final long BOT_COOLDOWN_MS = 10 * 60_000L;
    static final int SCAN_TICKS = 10;

    static int blessScan, blessed, blessSkip, blessGo, pets;
    static final Map<String, Long> COOLDOWN = new HashMap<>();          // bot (lower case) -> may bless again after
    static final Map<Object, Boolean> HANDLED = new IdentityHashMap<>(); // grave -> true once a bot was sent (once per grave)
    static final Map<Object, Boolean> SKIPPED = new IdentityHashMap<>(); // grave -> counted in blessSkip once

    static {
        if (ANY) { // the hour line only with a lane flag on (own daemon timer, as W50Look)
            long ms = Long.getLong("w58.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w58-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String hourLine() {
        return "[W58] hour: blessScan=" + blessScan + " blessed=" + blessed + " blessSkip=" + blessSkip + " blessGo=" + blessGo
                + " pets=" + pets + " flags=" + (BLESS_HUMAN ? "B" : "-");
    }

    // ---------------------------------------------------------------- pure rules (tested headless)

    /** One possible blesser, as the scan sees it. */
    static final class Cand {
        final String name; final int x, y, z, prayer; final double points; final boolean busy;
        Cand(String name, int x, int y, int z, int prayer, double points, boolean busy) {
            this.name = name; this.x = x; this.y = y; this.z = z; this.prayer = prayer; this.points = points; this.busy = busy;
        }
    }

    /** The engine option this bot would use on the stone, or null: "bless" needs Prayer 70 and points over 10 (GraveController
     *  onGraveBlessed), "repair" Prayer 2 and a point; this lane asks Prayer 10 for either. */
    static String option(int prayer, double points, boolean alreadyBlessed, boolean alreadyRepaired) {
        if (prayer < MIN_PRAYER) return null;
        if (prayer >= 70 && points > 10 && !alreadyBlessed) return "bless";
        if (points >= 1 && !alreadyRepaired && !alreadyBlessed) return "repair";
        return null;
    }

    /** Index of the bot that blesses a stone at (gx,gy,gz), or -1: same plane, within 15 tiles, not busy, off cooldown, has an
     *  option; the nearest wins (ties: the first). */
    static int pick(List<Cand> cands, int gx, int gy, int gz, boolean blessedAttr, boolean repairedAttr, Map<String, Long> cooldown, long now) {
        int best = -1; double bestD = Double.MAX_VALUE;
        for (int i = 0; i < cands.size(); i++) {
            Cand c = cands.get(i);
            if (c == null || c.busy || c.z != gz) continue;
            double d = Math.sqrt((double) (c.x - gx) * (c.x - gx) + (double) (c.y - gy) * (c.y - gy));
            if (d > RANGE) continue;
            Long until = cooldown.get(c.name.toLowerCase(Locale.ROOT));
            if (until != null && until > now) continue;
            if (option(c.prayer, c.points, blessedAttr, repairedAttr) == null) continue;
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    /** Whether a stone is still worth a scan: a real player's, not handled yet, not fully done. */
    static boolean graveDue(boolean ownerIsBot, boolean handled, boolean blessedAttr) {
        return !ownerIsBot && !handled && !blessedAttr;
    }

    /** Follow-up (review item 1): what a walking blesser does with the stone's flag this pulse. "skip" when the stone is already
     *  blessed/repaired before the bot issued its own option (a player or another bot got there first), "claim" only after its
     *  own click, null to keep going. */
    static String outcome(boolean flagNow, boolean clicked, int n) {
        if (!flagNow) return null;
        if (!clicked) return "skip";
        return n > 0 ? "claim" : null;
    }

    /** Pets (not wired, see the class note): ~10% of names, stable per name, "cat" or "dog", else null. */
    static String petKind(String name) {
        String k = name == null ? "" : name.toLowerCase(Locale.ROOT);
        long seed = 0x5DEECE66DL; for (int i = 0; i < k.length(); i++) seed = seed * 1_000_003L + k.charAt(i); // as W50Look.look
        Random r = new Random(seed ^ 0x9E7L);
        if (r.nextInt(100) >= 10) return null;
        return r.nextBoolean() ? "cat" : "dog";
    }

    // ---------------------------------------------------------------- world side (flag on only)

    /** Announcer.startup, flag on: the 10-tick scan. */
    static void start() {
        core.game.world.GameWorld.getPulser().submit(new core.game.system.task.Pulse(SCAN_TICKS) {
            @Override public boolean pulse() {
                try { scan(); } catch (Throwable t) { System.out.println("[W58] blessHuman scan: " + t); }
                return false;
            }
        });
        System.out.println("[W58] blessHuman scan started (every " + SCAN_TICKS + " ticks)");
    }

    @SuppressWarnings("unchecked")
    static void scan() {
        Map<Integer, Object> graves;
        try {
            java.lang.reflect.Field f = core.game.node.entity.combat.graves.GraveController.class.getDeclaredField("activeGraves");
            f.setAccessible(true); graves = (Map<Integer, Object>) f.get(null);
        } catch (Throwable t) { return; }
        Object[] all = graves.values().toArray();
        java.util.Set<Object> live = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object o : all) live.add(o);
        HANDLED.keySet().retainAll(live); SKIPPED.keySet().retainAll(live);
        if (all.length == 0) return;
        long now = System.currentTimeMillis();
        boolean counted = false;
        for (Object o : all) {
            core.game.node.entity.combat.graves.Grave g = (core.game.node.entity.combat.graves.Grave) o;
            if (g == null || !g.isActive()) continue;
            String owner = String.valueOf(g.getOwnerUsername());
            if (!graveDue(ownerIsBot(owner), HANDLED.containsKey(g), g.getAttribute("blessed", false))) continue;
            if (!counted) { blessScan++; counted = true; }
            core.game.world.map.Location at = g.getLocation();
            List<SmartAdventurers.Brain> brains = new ArrayList<>(); List<Cand> cands = new ArrayList<>();
            for (SmartAdventurers.Brain m : SmartAdventurers.BRAINS.values()) {
                if (m == null || m.bot == null || !m.bot.isActive()) continue;
                core.game.world.map.Location l = m.bot.getLocation();
                if (l == null || l.getZ() != at.getZ() || l.getDistance(at) > RANGE) continue;
                brains.add(m);
                cands.add(new Cand(m.bot.getUsername(), l.getX(), l.getY(), l.getZ(), m.bot.getSkills().getStaticLevel(core.game.node.entity.skill.Skills.PRAYER),
                        m.bot.getSkills().getPrayerPoints(), busy(m, now)));
            }
            boolean bl = g.getAttribute("blessed", false), rp = g.getAttribute("repaired", false);
            int i = pick(cands, at.getX(), at.getY(), at.getZ(), bl, rp, COOLDOWN, now);
            String danger = null;
            if (i >= 0) { try { danger = SmartAdventurers.graveDanger(at, null, brains.get(i).bot); } catch (Throwable t) { danger = "check failed"; } }
            if (i < 0 || danger != null) {
                if (!SKIPPED.containsKey(g)) {
                    SKIPPED.put(g, true); blessSkip++;
                    System.out.println("[W58] blessHuman nobody for " + owner + "'s grave at " + at + ": " + (danger != null ? danger : cands.isEmpty() ? "no bot within 15 tiles" : "no idle bot with Prayer " + MIN_PRAYER + "+"));
                }
                continue;
            }
            Cand c = cands.get(i);
            go(brains.get(i), g, owner, option(c.prayer, c.points, bl, rp), now);
        }
    }

    static boolean ownerIsBot(String owner) {
        String k = owner.toLowerCase(Locale.ROOT);
        if (SmartAdventurers.BRAINS.containsKey(k) || ServiceBots.LIVE.containsKey(k) || ServiceBots.LIVE.containsKey(owner)) return true;
        core.game.node.entity.player.Player p = Ledger.Wallet.findOnline(owner);
        return p == null || p instanceof core.game.bots.AIPlayer; // offline owner: leave it (nobody to thank the bot)
    }

    /** Not free for a stranger's grave: the crew path's own reasons (SmartAdventurers.blessOption) plus a trip, a service bot,
     *  low hitpoints or standing in the Wilderness. */
    static boolean busy(SmartAdventurers.Brain m, long now) {
        core.game.node.entity.player.Player b = m.bot;
        String k = b.getUsername().toLowerCase(Locale.ROOT);
        if (b.getAttribute("state:death", false)) return true;
        if (m.errand() || m.blessUntil > now || m.errandFor != null) return true;
        if (AfkTasks.RUNNING.containsKey(k) || ServiceBots.LIVE.containsKey(k)) return true;
        if (QuestRunner.active(b) || Deals.involved(b) || PlayerTrades.SESSIONS.containsKey(b)) return true;
        try { if (b.inCombat() || b.getProperties().getCombatPulse().isAttacking()) return true; } catch (Throwable ignored) { }
        if (b.getSkills().getLifepoints() < b.getSkills().getMaximumLifepoints() * 3 / 5) return true;
        core.game.world.map.Location l = b.getLocation();
        try { if (core.game.world.map.zone.impl.WildernessZone.isInZone(l) || Heat.wildLevel(l.getX(), l.getY()) > 0) return true; } catch (Throwable ignored) { }
        return false;
    }

    /** The crew path's walk-and-click (SmartAdventurers.crewBless pulse), for a stranger's stone. */
    static void go(SmartAdventurers.Brain m, core.game.node.entity.combat.graves.Grave g, String owner, String opt, long now) {
        final core.game.node.entity.player.Player b = m.bot; final core.game.world.map.Location at = g.getLocation();
        HANDLED.put(g, true); blessGo++;
        COOLDOWN.put(b.getUsername().toLowerCase(Locale.ROOT), now + BOT_COOLDOWN_MS);
        if (b.getDetails().getUid() == 0 && b instanceof core.game.bots.AIPlayer) b.getDetails().accountInfo.setUid(0x40000000 + ((core.game.bots.AIPlayer) b).getUid()); // as crewBless: the engine refuses "your own" stone at uid 0
        m.blessUntil = now + 75_000;
        BotChat.activity(b, () -> "blessing " + owner + "'s grave");
        System.out.println("[W58] blessHuman " + b.getUsername() + " goes to " + opt + " " + owner + "'s grave at " + at + " (" + (int) b.getLocation().getDistance(at) + " tiles, prayer " + b.getSkills().getStaticLevel(core.game.node.entity.skill.Skills.PRAYER) + ")");
        final String flag = opt.equals("bless") ? "blessed" : "repaired";
        core.game.world.GameWorld.getPulser().submit(new core.game.system.task.Pulse(2, b) {
            int n, tries; boolean clicked; // clicked: the bot issued its own option (follow-up: claims only after that)
            void end(String how) { m.blessUntil = 0; BotChat.clearActivity(b); m.nextThink = System.currentTimeMillis() + 3_000; if (how != null) System.out.println("[W58] blessHuman " + b.getUsername() + " gave up on " + owner + "'s grave: " + how); }
            @Override public boolean pulse() {
                try {
                    if (!b.isActive() || !g.isActive()) { end("the grave is gone"); return true; }
                    String oc = outcome(g.getAttribute(flag, false), clicked, n);
                    if ("skip".equals(oc)) { blessSkip++; System.out.println("[W58] blessHuman " + b.getUsername() + " skip " + owner + "'s grave at " + at + ": already " + flag + " by someone else"); end(null); return true; }
                    if ("claim".equals(oc)) {
                        BotChat.say(b, BotChat.pick("There you go, " + owner + ". Go get your stuff.", "Grave's " + flag + ". Run, " + owner + "!", "Saw your stone. Good luck, " + owner + ".", flag.equals("blessed") ? "Blessed it for you, " + owner + "." : "Patched your grave up. Hurry!"));
                        blessed++;
                        System.out.println("[W58] blessHuman " + b.getUsername() + " " + flag + " " + owner + "'s grave at " + at);
                        end(null); return true;
                    }
                    n++;
                    if (n > 36) { end("timed out " + (int) b.getLocation().getDistance(at) + " tiles short"); return true; }
                    boolean fighting = false; try { fighting = b.inCombat() || b.getProperties().getCombatPulse().isAttacking(); } catch (Throwable ignored) { }
                    if (fighting) { end("attacked on the way"); return true; }
                    if (!b.getPulseManager().hasPulseRunning() && !b.getWalkingQueue().isMoving()) {
                        if (tries++ >= 3) { end("couldn't reach it (" + (int) b.getLocation().getDistance(at) + " tiles short)"); return true; }
                        if (tries > 1 && b.getLocation().getZ() == at.getZ() && b.getLocation().getDistance(at) < 2) {
                            try { b.faceLocation(at); } catch (Throwable ignored) { }
                            kotlin.jvm.functions.Function2<core.game.node.entity.player.Player, core.game.node.Node, Boolean> h = core.game.interaction.InteractionListeners.get(g.getId(), core.game.interaction.IntType.NPC.ordinal(), opt);
                            if (h != null) { clicked = true; h.invoke(b, g); return false; }
                        }
                        clicked = true; core.game.interaction.InteractionListeners.run(g.getId(), core.game.interaction.IntType.NPC, opt, b, g); // walks there, then the engine's own option
                    }
                    return false;
                } catch (Throwable t) { end("error " + t); return true; }
            }
        });
    }
}
