package content.custom;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * item track w130 Cooking (-Dartisans.a1.cook, default off): A1 artisan rows, built by W130Rows (the test notes).
 * Ten rows from the test notes whose inputs bots already trade: doughs (pot of flour + bucket of water),
 * the plain pizza chain up to the json Plain pizza row, meat pizza, the dairy churn (bucket of milk) and potato with butter.
 * Ids are the lowest unnoted ids in rs-harness item_configs.json; levels from server.jar (DairyProduct 21/38/48,
 * PlainPizza 35, MeatPizza 45, ButterPotato 39; dough making has no level). Containers the game hands back (empty pot,
 * bucket) are not credited: a small container sink, never a faucet. None of these rows is a 1-input raw-to-cooked step
 * except the three churn rows, and those are added after the json COOK loop, so AfkTasks.Runner.COOK is unchanged.
 * Pure: no engine import.
 */
final class W130Cook {
    static final int POT_OF_FLOUR = 1933, BUCKET_OF_WATER = 1929, BUCKET_OF_MILK = 1927, TOMATO = 1982, COOKED_MEAT = 2142,
            BAKED_POTATO = 6701, PLAIN_PIZZA = 2289;
    static final int PASTRY_DOUGH = 1953, PITTA_DOUGH = 1863, PIZZA_BASE = 2283, INCOMPLETE_PIZZA = 2285, UNCOOKED_PIZZA = 2287,
            MEAT_PIZZA = 2293, POT_OF_CREAM = 2130, PAT_OF_BUTTER = 6697, CHEESE = 1985, POTATO_WITH_BUTTER = 6703;

    static List<Artisans.Recipe> rows() {
        if (!W130Rows.COOK) return Collections.emptyList();
        return Arrays.asList(
                W130Rows.row("COOKING", PASTRY_DOUGH, "Pastry dough", 1, 1, POT_OF_FLOUR, 1, BUCKET_OF_WATER, 1),
                W130Rows.row("COOKING", PITTA_DOUGH, "Pitta dough", 1, 1, POT_OF_FLOUR, 1, BUCKET_OF_WATER, 1),
                W130Rows.row("COOKING", PIZZA_BASE, "Pizza base", 1, 1, POT_OF_FLOUR, 1, BUCKET_OF_WATER, 1),
                W130Rows.row("COOKING", INCOMPLETE_PIZZA, "Incomplete pizza", 1, 35, PIZZA_BASE, 1, TOMATO, 1),
                W130Rows.row("COOKING", UNCOOKED_PIZZA, "Uncooked pizza", 1, 35, INCOMPLETE_PIZZA, 1, CHEESE, 1),
                W130Rows.row("COOKING", MEAT_PIZZA, "Meat pizza", 1, 45, PLAIN_PIZZA, 1, COOKED_MEAT, 1),
                W130Rows.row("COOKING", POT_OF_CREAM, "Pot of cream", 1, 21, BUCKET_OF_MILK, 1),
                W130Rows.row("COOKING", PAT_OF_BUTTER, "Pat of butter", 1, 38, BUCKET_OF_MILK, 1),
                W130Rows.row("COOKING", CHEESE, "Cheese", 1, 48, BUCKET_OF_MILK, 1),
                W130Rows.row("COOKING", POTATO_WITH_BUTTER, "Potato with butter", 1, 39, BAKED_POTATO, 1, PAT_OF_BUTTER, 1));
    }
}
