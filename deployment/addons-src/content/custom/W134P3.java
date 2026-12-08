package content.custom;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * item track w134 A1 P3 open set (-Dartisans.a1.p3, default off): A1 artisan rows, built by W130Rows (the test notes).
 * Five gnome-food knife/hand steps from the test notes whose input bots already trade and whose product sells
 * at 1x-3x its input (base prices, deployment/price-api/bot-base-prices.json): lemon chunks / slices, lime slices,
 * pineapple rings (4 per pineapple) and toad's legs (from a swamp toad). Fruit cuts follow the server's
 * FruitCuttingListener (no level; slice item amount, 1 chunk; the knife is a tool, not an input). Toad's legs is the
 * input of the json Agility potion(3) row; pineapple ring is the missing input of Pineapple pizza.
 * Pure: no engine import.
 */
final class W134P3 {
    static final int LEMON = 2102, LIME = 2120, PINEAPPLE = 2114, SWAMP_TOAD = 2150;
    static final int LEMON_CHUNKS = 2104, LEMON_SLICES = 2106, LIME_SLICES = 2124, PINEAPPLE_RING = 2118, TOADS_LEGS = 2152;

    static List<Artisans.Recipe> rows() {
        if (!W130Rows.P3) return Collections.emptyList();
        return Arrays.asList(
                W130Rows.row("COOKING", LEMON_CHUNKS, "Lemon chunks", 1, 1, LEMON, 1),
                W130Rows.row("COOKING", LEMON_SLICES, "Lemon slices", 1, 1, LEMON, 1),
                W130Rows.row("COOKING", LIME_SLICES, "Lime slices", 1, 1, LIME, 1),
                W130Rows.row("COOKING", PINEAPPLE_RING, "Pineapple ring", 4, 1, PINEAPPLE, 1),
                W130Rows.row("COOKING", TOADS_LEGS, "Toad's legs", 1, 1, SWAMP_TOAD, 1));
    }
}
