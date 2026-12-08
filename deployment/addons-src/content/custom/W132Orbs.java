package content.custom;

import java.util.Arrays;
import java.util.List;

/**
 * item track w132 orbs + battlestaffs + runes (artisans.a1.orbs): A1 artisan rows, built by W130Rows.
 *
 * Only the six combination runes have an honest trade. The server's own CombinationRune/RuneCraftPulse binds
 * 1 pure essence + 1 elemental rune into 1 combination rune at the other element's altar (talisman per trip, 50%
 * loss without a binding necklace). Rows match the json RUNECRAFTING shape (essence in, rune out, no talisman),
 * with the elemental rune input picked from the two the server accepts: water/earth have bot stock, fire/air are
 * already products of json RUNECRAFTING rows.
 *
 * Left out (the test notes): charged orbs 569-575 (Magic cast at an obelisk, no Magic trade), so the four
 * elemental battlestaffs (Crafting 54-66, charged orb + Battlestaff) have no orb input; enchanted jewellery (Magic
 * enchant spells); teak/mahogany plank (Plank Make / sawmill, no trade); soul rune (soul altar commented out in this
 * server's RunecraftingData). Unpowered orb (Crafting 46) is already a json row.
 */
final class W132Orbs {
    static final int PURE_ESSENCE = 7936, FIRE = 554, WATER = 555, AIR = 556, EARTH = 557;

    static List<Artisans.Recipe> rows() {
        return Arrays.asList(
                W130Rows.row("RUNECRAFTING", 4695, "Mist rune", 1, 6, PURE_ESSENCE, 1, WATER, 1),   // at the air altar
                W130Rows.row("RUNECRAFTING", 4696, "Dust rune", 1, 10, PURE_ESSENCE, 1, EARTH, 1),  // at the air altar
                W130Rows.row("RUNECRAFTING", 4698, "Mud rune", 1, 13, PURE_ESSENCE, 1, WATER, 1),   // at the earth altar
                W130Rows.row("RUNECRAFTING", 4697, "Smoke rune", 1, 15, PURE_ESSENCE, 1, AIR, 1),   // at the fire altar
                W130Rows.row("RUNECRAFTING", 4694, "Steam rune", 1, 19, PURE_ESSENCE, 1, WATER, 1), // at the fire altar
                W130Rows.row("RUNECRAFTING", 4699, "Lava rune", 1, 23, PURE_ESSENCE, 1, EARTH, 1)); // at the fire altar
    }
}
