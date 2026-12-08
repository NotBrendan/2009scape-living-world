package content.custom;

import java.util.ArrayList;
import java.util.List;

/**
 * item track w133 Herblore + scale dust / weapon poison chain (-Dartisans.a1.herb, default off; the test notes).
 * Built by W130Rows.add (after the json rows, W86 and W98), which skips any row whose product already has a row.
 * Ids, names and amounts from the server's item definitions (rs-harness qt/game/data/configs/item_configs.json) and server.jar:
 *   GrindingItem.BLUE_DRAGON_SCALE 243 -> 241 (pestle and mortar is a tool: like every json row, tools are not listed);
 *   PoisonedWeaponListeners: one Weapon poison (187) dips min(5, stack) ammo -> 5 x (p), no skill level (vial back: not modelled,
 *   as no json row models a by-product); PoisonSets pairs arrow 886/888/890/892 -> 887/889/891/893, dart 808/809/810/811 ->
 *   814/815/816/817, knife 867/868 -> 875/876.
 * Weapon poison (187, json HERBLORE 60: Kwuarm potion(unf) + Dragon scale dust) and Antifire (2454) already exist; the dust row
 * feeds both. No source of Blue dragon scale exists (no NPC drop, no shop, a ground spawn no bot visits; prodInject cannot supply it):
 * the dust row is inert live until one exists. The ten dip rows sit behind their OWN default-off sub-flag -Dartisans.a1.herb.dips
 * (review 12-05 C1: it stays off until a scale source, a margin guard for W130Rows rows and a shelf of 10 for 887/889/891 exist), so
 * -Dartisans.a1.herb alone is 3 rows: dust, Guthix balance(unf), Mixture - step 1(3).
 * Pure: no engine import.
 */
final class W133Herb {
    static final String H = "HERBLORE";
    static final int POISON = 187, DIP = 5;
    static final boolean DIPS = Boolean.getBoolean("artisans.a1.herb.dips"); // only read when artisans.a1.herb is on (W130Rows.add)

    static List<Artisans.Recipe> rows() {
        List<Artisans.Recipe> r = new ArrayList<>();
        // A3 chain head: grind a blue dragon scale (Herblore, no level in game).
        r.add(W130Rows.row(H, 241, "Dragon scale dust", 1, 1, 243, 1));
        // Poison dips (-Dartisans.a1.herb.dips only): 5 ammo + 1 weapon poison -> 5 poisoned (no level in game; level 1).
        int[][] dips = {
                {887, 886}, {889, 888}, {891, 890}, {893, 892},   // steel / mithril / adamant / rune arrow(p)
                {814, 808}, {815, 809}, {816, 810}, {817, 811},   // steel / mithril / adamant / rune dart(p)
                {875, 867}, {876, 868}};                          // adamant / rune knife(p)
        String[] names = {"Steel arrow(p)", "Mithril arrow(p)", "Adamant arrow(p)", "Rune arrow(p)",
                "Steel dart(p)", "Mithril dart(p)", "Adamant dart(p)", "Rune dart(p)", "Adamant knife(p)", "Rune knife(p)"};
        if (DIPS) for (int k = 0; k < dips.length; k++) r.add(W130Rows.row(H, dips[k][0], names[k], DIP, 1, dips[k][1], DIP, POISON, 1));
        // From the a1-herb list, inputs on the market: garlic into a 3-dose restore; unicorn horn dust into a 3-dose super restore.
        r.add(W130Rows.row(H, 7654, "Guthix balance(unf)", 1, 22, 127, 1, 1550, 1));
        r.add(W130Rows.row(H, 10911, "Mixture - step 1(3)", 1, 65, 3026, 1, 235, 1));
        return r;
    }

    private W133Herb() { }
}
