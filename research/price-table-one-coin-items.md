# One-coin price bases: the items left after the two repair sets

Status: open research. Corrections welcome.

## Why a 1 gp base hurts

The price base is the reference every price guard compares against. When a base is 1 gp, the allowed band
collapses to 1-2 gp. The margin check (product value vs input cost) then cannot be evaluated, the outlier
guard stays quiet or noisy for the wrong reason, and a buyer floor of "70 percent of base" is 1 gp. The
base is also adopted from the current guide, so a missing guide row reads as 1 and the 1 is frozen
forever. The band never self-heals.

Set 1 (18 ids: herbs, cowhide, leather, raw meat, woad, hammer, unf bolts) and the bone set (8 ids) are
already designed. This page lists what is still at 1-2 gp in the last live base snapshot and
matters to bots (made, bought, sold, or a recipe input). Ids marked ABS are not in the base file at all.

Sources: SHOP = shop_price in the item config cache. SIB = a sibling item. 2009GE = the 2009 GE guide;
no copy was available for this pass, so no GE number is quoted. UNKNOWN = no source, do not guess.

## Table

Group A: pottery and pie chain (the margin rows that cannot be price-checked today)

| id | name | base now | proposed | source | guards unblocked | used by |
|---|---|---|---|---|---|---|
| 1761 | Soft clay | 1 | UNKNOWN | no shop; SIB clay 434 is also 1 | margin row (Soft clay), outlier | pottery rows |
| 434 | Clay | 1 | UNKNOWN | no shop price | margin chain for 1761 | mining output |
| 1923 | Bowl | ABS | 4 | SHOP 4 | margin row (Bowl), buyer floor | pottery rows |
| 1791 | Unfired bowl | ABS | 32 (check) | SHOP 32; odd, 8x the fired bowl | margin row (Unfired bowl) | pottery rows |
| 1787 | Unfired pot | ABS | UNKNOWN | no shop | margin row for pots | pottery rows |
| 1789 | Unfired pie dish | ABS | UNKNOWN | SIB pie dish 2313 shop 3 | margin row (Unfired pie dish) | pottery rows |
| 2313 | Pie dish | ABS | 3 | SHOP 3 | pie chain input | pie rows |
| 2315 | Pie shell | ABS | UNKNOWN | SIB pie dish 3 | margin row (Pie shell) | pie rows |
| 1953 | Pastry dough | ABS | UNKNOWN | no shop | pie chain input | pie rows |

Group B: staples and small crafting inputs

| id | name | base now | proposed | source | guards unblocked | used by |
|---|---|---|---|---|---|---|
| 1734 | Thread | 2 | 4 | SHOP 4 | leather margin | leather crafting |
| 1733 | Needle | 1 | 1 | SHOP 1 | none needed, legit | leather crafting |
| 1925 | Bucket | 1 | 2 | SHOP 2 | staple floor | staples list |
| 1931 | Empty pot | 1 | 1 | SHOP 1 | none, legit | staples list |
| 1935 | Jug | 1 | 1 | SHOP 1 | none, legit | staples list |
| 1937 | Jug of water | 1 | UNKNOWN | SIB jug 1 | margin | water rows |
| 1775 | Molten glass | 2 | UNKNOWN | no shop | glass margin | glass rows |
| 1511 | Logs | 2 | 4 | SHOP 4 | smithing hasta margin | fletch, smith |
| 1550 | Garlic | 2 | UNKNOWN | no shop | herblore margin | herblore row |
| 221 | Eye of newt | 2 | 3 | SHOP 3 | potion margin | herblore |
| 91 | Guam potion (unf) | 2 | UNKNOWN | no shop; SIB guam 50 + vial | potion margin | herblore |
| 249 | Clean guam | 2 | UNKNOWN | SIB grimy guam repaired to 50 | herblore margin | herblore |
| 7936 | Pure essence | 2 | 1 (legit) | SHOP 1 | none | runecrafting |
| 1436 | Rune essence | 2 | 1 (legit) | SHOP 1 | none | runecrafting |
| 1458 | Law talisman | 2 | 125 | SHOP 125 | talisman margin | runecrafting |

Group C: food and cocktail inputs

| id | name | base now | proposed | source | guards unblocked | used by |
|---|---|---|---|---|---|---|
| 2142 | Cooked meat | 2 | 5 | SHOP 5 | cook margin | cooking, pies |
| 2140 | Cooked chicken | 2 | 5 | SHOP 5 | cook margin | cooking |
| 6701 | Baked potato | 2 | UNKNOWN | no shop | cook margin | cooking |
| 2307 | Bread dough | 2 | UNKNOWN | no shop | cook margin | cooking |
| 2102, 2114, 2120 | Lemon, Pineapple, Lime | 1 | 2 | SHOP 2 each | cocktail margin | cocktail rows |
| 2150 | Swamp toad | 1 | UNKNOWN | no shop | cocktail margin | cocktail rows |
| 1987 | Grapes | 1 | 1 | SHOP 1, legit | none | wine rows |
| 1963, 1947 | Banana, Grain | 1 | 2 | SHOP 2 each | outlier only | food rows |

Group D: ammunition

| id | name | base now | proposed | source | guards unblocked | used by |
|---|---|---|---|---|---|---|
| 877 | Bronze bolts | 2 | 3 | SHOP 3 | smithing margin | bolt rows |
| 9140 | Iron bolts | 1 | 60 | SHOP 60 (design kept 2) | bolt margin | bolt rows |
| 9375 | Bronze bolts (unf) | 1 | 1 | SHOP 1 | none, legit | bolt rows |
| 9378, 9379, 9382 | Steel/Mithril/Silver bolts (unf) | 1 | UNKNOWN | no shop | bolt margin | bolt rows |
| 819, 820 | Bronze/Iron dart tip | 1, 2 | UNKNOWN | no shop | dart margin | dart rows |
| 806, 807 | Bronze/Iron dart | 1 | UNKNOWN | no shop | dart margin | dart rows |

Count: 38 table rows (9 + 15 + 8 + 6); some rows hold two or three ids.

## Open questions

1. Unfired bowl at SHOP 32 against Bowl at 4: is the shop number a different item, or a real 2009 anomaly?
2. Which of the UNKNOWN rows have a 2009 GE guide number? A copy of the guide would settle most of them.
3. Is 1 gp really right for tinderbox, needle, pot, jug (SHOP 1)? Probably yes; the guards just need an
   allowlist so a legitimate 1 does not alarm.
4. Iron bolts: SHOP 60 per stack-unit or per bolt? The base of 2 may be right.
5. The root cause (a missing guide row read as 1) is only partly fixed by the repair sets. Should adoption
   refuse a guide value of 1 for any id whose shop price is above 1?
