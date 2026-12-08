package content.custom;

import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * w191 (-Dbots.herb.questFloor, default off; the test notes, gap brief 2 of 2026-12-06).
 * Premise (code): Gates.seedQuests / Seed (smartbots.seed.quest) mark a quest done with QuestRepository.setStage(quest, 100),
 * which never runs the quest's finish/reward, so a bot can hold Druidic Ritual with Herblore 1. W37Craft.planPotions then
 * refuses it at the level gate (attack potion needs 3) forever. With the flag on, such a bot is given the quest's own reward
 * (250 Herblore xp, unmodified like the engine's quest reward = level 3) once, and the potion plan continues.
 * Off: nothing is called and the [W37] line is unchanged.
 */
public final class W191HerbFloor {
    static final boolean ON = Boolean.getBoolean("bots.herb.questFloor");
    static final double QUEST_XP = 250.0;
    static volatile int potFloorLifts;
    static final Set<String> LIFTED = ConcurrentHashMap.newKeySet();

    private W191HerbFloor() { }

    /** Pure rule: lift only with the flag, the quest done, a static level under the floor, and not lifted before. */
    static boolean due(boolean on, boolean questDone, int staticLevel, int floor, boolean liftedBefore) {
        return on && questDone && staticLevel < floor && !liftedBefore;
    }

    /** Gives the quest's 250 xp once; true when the bot now meets the floor (the caller then continues). */
    static boolean lift(Player p, int floor) {
        String key = p.getUsername().toLowerCase(Locale.ROOT);
        int lvl = p.getSkills().getStaticLevel(Skills.HERBLORE);
        if (!due(ON, true, lvl, floor, LIFTED.contains(key))) return false;
        LIFTED.add(key);
        try { p.getSkills().addExperience(Skills.HERBLORE, QUEST_XP); } catch (Throwable t) { return false; }
        if (p.getSkills().getStaticLevel(Skills.HERBLORE) < floor) return false;
        potFloorLifts++;
        System.out.println(proof(p.getUsername()));
        return true;
    }

    static String proof(String bot) { return "[W37] potions " + bot + " lifted to Herblore 3 (Druidic Ritual done, xp was missing)"; }

    /** Appended to the hourly [W37] line only when ON. */
    static String tail() { return " potFloorLifts=" + potFloorLifts; }
}
