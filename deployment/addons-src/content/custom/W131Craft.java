package content.custom;

import java.util.ArrayList;
import java.util.List;

/**
 * item track w131 Crafting + Fletching + Smithing (-Dartisans.a1.craft, default off): A1 artisan rows, added by W130Rows.
 * Pure data, no engine import; W130Rows loads this class only with the flag on. Every input is an existing recipe's product
 * or already on the market (the test notes). Ids, levels and tip amounts checked against the server jar
 * (GemBoltsCraftInfo, CutGemsIntoBoltTipsScript: 12 tips per gem, 6 per oyster pearl; SilverProduct: holy 16, unholy 17).
 * Hastas / spears are 2009 Barbarian smithing (bar + logs); the server has no handler, the artisan row is abstract like all rows.
 * Left out: onyx tips/bolts, rune hasta/spear, studded body/chaps (product > 3x inputs or no onyx on the market),
 * elemental battlestaffs (builder 3, W132Orbs), and every row with an untouched input (see the results md).
 */
final class W131Craft {
    private W131Craft() { }

    static final int BRONZE_BOLTS = 877, BLURITE_BOLTS = 9139, IRON_BOLTS = 9140, STEEL_BOLTS = 9141, MITHRIL_BOLTS = 9142,
            ADAMANT_BOLTS = 9143, RUNE_BOLTS = 9144;

    /** review sink re-check 12-05 MF3: gem bolt tips + gem bolts sell below their inputs and nothing buys them; artisans pick by
     *  shortage, so they drain fletcher coin (~140k gp per fill). Off by default; only read when artisans.a1.craft is on. */
    static final boolean TIPS = Boolean.getBoolean("artisans.a1.craft.tips");
    static final java.util.Set<Integer> TIP_ROWS = new java.util.HashSet<>(java.util.Arrays.asList(9187, 46, 9188, 9189, 9190, 9191, 9192, 9193, 880, 9336, 9337, 9338, 9339, 9340, 9341));

    static List<Artisans.Recipe> rows() {
        List<Artisans.Recipe> l = new ArrayList<>();
        // Fletching: gem -> bolt tips (GemBoltsCraftInfo levels)
        l.add(W130Rows.row("FLETCHING", 45, "Opal bolt tips", 12, 11, 1609, 1));
        l.add(W130Rows.row("FLETCHING", 9187, "Jade bolt tips", 12, 26, 1611, 1));
        l.add(W130Rows.row("FLETCHING", 46, "Pearl bolt tips", 6, 41, 411, 1));
        l.add(W130Rows.row("FLETCHING", 9188, "Topaz bolt tips", 12, 48, 1613, 1));
        l.add(W130Rows.row("FLETCHING", 9189, "Sapphire bolt tips", 12, 56, 1607, 1));
        l.add(W130Rows.row("FLETCHING", 9190, "Emerald bolt tips", 12, 58, 1605, 1));
        l.add(W130Rows.row("FLETCHING", 9191, "Ruby bolt tips", 12, 63, 1603, 1));
        l.add(W130Rows.row("FLETCHING", 9192, "Diamond bolt tips", 12, 65, 1601, 1));
        l.add(W130Rows.row("FLETCHING", 9193, "Dragon bolt tips", 12, 71, 1615, 1));
        // Fletching: 10 metal bolts + 10 tips -> 10 gem bolts
        l.add(W130Rows.row("FLETCHING", 879, "Opal bolts", 10, 11, BRONZE_BOLTS, 10, 45, 10));
        l.add(W130Rows.row("FLETCHING", 880, "Pearl bolts", 10, 41, IRON_BOLTS, 10, 46, 10));
        l.add(W130Rows.row("FLETCHING", 9336, "Topaz bolts", 10, 48, STEEL_BOLTS, 10, 9188, 10));
        l.add(W130Rows.row("FLETCHING", 9337, "Sapphire bolts", 10, 56, MITHRIL_BOLTS, 10, 9189, 10));
        l.add(W130Rows.row("FLETCHING", 9338, "Emerald bolts", 10, 58, MITHRIL_BOLTS, 10, 9190, 10));
        l.add(W130Rows.row("FLETCHING", 9339, "Ruby bolts", 10, 63, ADAMANT_BOLTS, 10, 9191, 10));
        l.add(W130Rows.row("FLETCHING", 9340, "Diamond bolts", 10, 65, ADAMANT_BOLTS, 10, 9192, 10));
        l.add(W130Rows.row("FLETCHING", 9341, "Dragon bolts", 10, 71, RUNE_BOLTS, 10, 9193, 10));
        // Fletching: grapple tip on a mithril bolt (the rope is a later step, 9419)
        l.add(W130Rows.row("FLETCHING", 9418, "Mith grapple", 1, 59, 9416, 1, MITHRIL_BOLTS, 1));
        // Crafting: silver bar in a mould (the mould is a tool, as needles/chisels are never inputs)
        l.add(W130Rows.row("CRAFTING", 1716, "Unblessed symbol", 1, 16, 2355, 1));
        l.add(W130Rows.row("CRAFTING", 1722, "Unpowered symbol", 1, 17, 2355, 1));
        // Smithing: Barbarian smithing, bar + logs
        l.add(W130Rows.row("SMITHING", 11367, "Bronze hasta", 1, 5, 2349, 1, 1511, 1));
        l.add(W130Rows.row("SMITHING", 11369, "Iron hasta", 1, 20, 2351, 1, 1521, 1));
        l.add(W130Rows.row("SMITHING", 11371, "Steel hasta", 1, 35, 2353, 1, 1519, 1));
        l.add(W130Rows.row("SMITHING", 11373, "Mithril hasta", 1, 55, 2359, 1, 1517, 1));
        l.add(W130Rows.row("SMITHING", 11375, "Adamant hasta", 1, 75, 2361, 1, 1515, 1));
        l.add(W130Rows.row("SMITHING", 1245, "Adamant spear", 1, 75, 2361, 1, 1515, 1));
        if (!TIPS) l.removeIf(r -> TIP_ROWS.contains(r.product));
        return l;
    }
}
