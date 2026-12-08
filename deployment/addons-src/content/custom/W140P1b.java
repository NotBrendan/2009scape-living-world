package content.custom;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * item track w140 A1 batch 2, P1 rows (-Dartisans.a1.p1b, default off): built by W130Rows, margin-guarded (the test notes).
 * Two short chains from market goods (clay, jug of water, garlic, gnome spice, cooked meat, pastry dough):
 *   pottery: clay + jug of water -> soft clay -> unfired bowl / unfired pie dish -> bowl / pie dish (shaped on a wheel, fired)
 *   kitchen: bowl + garlic -> chopped garlic -> + gnome spice -> spicy sauce -> + cooked meat -> chilli con carne;
 *            pie dish + pastry dough -> pie shell (the missing input of the json/W130 raw pie rows).
 * Every row's product value / input value is in [1.0, 3.0] by deployment/price-api/bot-base-prices.json (TestW140P1b asserts it).
 * The knife and the wheel/oven are tools, not inputs. Soft clay takes no level (1). Pure: no engine import.
 */
final class W140P1b {
    static final int CLAY = 434, JUG_OF_WATER = 1937, GARLIC = 1550, GNOME_SPICE = 2169, COOKED_MEAT = 2142, PASTRY_DOUGH = 1953;
    static final int SOFT_CLAY = 1761, UNFIRED_PIE_DISH = 1789, UNFIRED_BOWL = 1791, BOWL = 1923, PIE_DISH = 2313, PIE_SHELL = 2315;
    static final int CHOPPED_GARLIC = 7074, SPICY_SAUCE = 7072, CHILLI_CON_CARNE = 7062;

    static List<Artisans.Recipe> rows() {
        if (!W130Rows.P1B) return Collections.emptyList();
        return Arrays.asList(
                W130Rows.row("CRAFTING", SOFT_CLAY, "Soft clay", 1, 1, CLAY, 1, JUG_OF_WATER, 1),
                W130Rows.row("CRAFTING", UNFIRED_PIE_DISH, "Unfired pie dish", 1, 7, SOFT_CLAY, 1),
                W130Rows.row("CRAFTING", UNFIRED_BOWL, "Unfired bowl", 1, 8, SOFT_CLAY, 1),
                W130Rows.row("CRAFTING", PIE_DISH, "Pie dish", 1, 7, UNFIRED_PIE_DISH, 1),
                W130Rows.row("CRAFTING", BOWL, "Bowl", 1, 8, UNFIRED_BOWL, 1),
                W130Rows.row("COOKING", PIE_SHELL, "Pie shell", 1, 1, PIE_DISH, 1, PASTRY_DOUGH, 1),
                W130Rows.row("COOKING", CHOPPED_GARLIC, "Chopped garlic", 1, 1, BOWL, 1, GARLIC, 1),
                W130Rows.row("COOKING", SPICY_SAUCE, "Spicy sauce", 1, 9, CHOPPED_GARLIC, 1, GNOME_SPICE, 1),
                W130Rows.row("COOKING", CHILLI_CON_CARNE, "Chilli con carne", 1, 9, SPICY_SAUCE, 1, COOKED_MEAT, 1));
    }
}
