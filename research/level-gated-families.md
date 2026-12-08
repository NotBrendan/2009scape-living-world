# Level-gated families: amulets, chinchompas, summoning

## The idea

Several big groups of items are missing because no bot has the level to make them. The code is
there and switched on. Nothing happens.

## What we found

Skill levels on a long-running world, about a hundred bots:

* Crafting: highest 5. Amulets need 24 and up. Ruby and diamond amulets need 50 and 70.
* Hunter: highest about 16. Chinchompas need 63.
* Summoning: highest 17. About 170 items sit above that.
* Fletching: highest 2. Herblore: highest 3. Runecrafting: highest 1.
* Magic: most bots about 10, with two at 95. Magic gear only matters to bots that cast.

Combat, Cooking, Fishing, Mining and Woodcutting are healthy. Bots grind combat and gathering.
Production skills were hardly trained until the skill-training work, and levels take real time
to rise.

The flags in question are `-Dbots.craft.amulets` (with its `.fix1`) and `-Dbots.hunter.chins`.
Both were turned on, and both did nothing because of the level gate. About 300 items sit behind
these gates.

## Chinchompas: the gap in numbers

Premise: the chinchompa flag could not work live because no bot is near Hunter 63. We counted
one live day of logs. The highest Hunter level in the whole fleet was 20, a gap of 43 levels.
Bots made 39 hunting runs that day, and every one was for swifts, none for chinchompas, so the
chinchompa item count stayed at zero. Leveling the fleet from 20 to 63 is not a flag.

The cheapest route we found is a test, not a live change: start a seeded test roster with
Hunter 63 or higher on three or more bots, run one ON and OFF pair, and count the chinchompa
"got" lines. A test can only show the code path works; it cannot supply chinchompas to the live
market. We called the live lever no-go and left it parked.

Open question: is it worth raising Hunter on live bots by training (swift and bird work first),
or is the right answer to leave chinchompas empty until Hunter climbs on its own?

## Why it is not done

No flag fixes a level. These families fix themselves if bots train the skill for long enough,
and stay empty if they do not. The work is making the early levels happen. That is what the
skill-training features are for.

## What to try next

* Wait, then measure. After a world has run for two or three weeks with the recommended flags,
  list the highest and the median level per skill. If Crafting has bots near 24 and Hunter is
  climbing, leave it alone.
* If a skill is not moving, find out why the low-level training is not running. Two examples we
  found:
  * Herblore stayed at 3 because the level check refused bots who had already done the quest.
    `-Dbots.herb.questFloor` fixes it. It passed two tests and was switched on.
  * Low-level Crafting has little to make. The glass work in
    [item-chains.md](item-chains.md) gives levels 5 to 10 something to do.
* Hunter: only a few bots are allowed in a hunting area at once (`-Dbots.hunter.areaBots`,
  default 3). Raising it to 5 is a cheap experiment.
* Do not start bots at higher levels to make the numbers look better. Artisans are already
  seeded to their trade. Adventurers are supposed to earn it.

## How you would know it works

The highest and the median level in the skill rise week on week, and the first gated items
appear on the market with no code change. For a fix to low-level training: that skill's
experience per day goes up in a paired test.

## Hunter, level 2 to 30

Hunter has two tiers: a bird snare on crimson swifts (level 1, 34 xp) and a box trap on red
chinchompas (level 63, parked, since the fleet tops out near 19 to 20). Nothing sits between.
Bots need combat 40, a 2-hour cooldown and a random draw (1 in 4 under level 20, 1 in 8 above).

The area caps bind. Each hunting area holds 3 bots and 9 traps. In a 3.6-hour read there were 20
runs and 67 refusals for the area, and none for missing kit. Every drawn attempt that fails is the
cap, not trap supply, so trap supply is not worth building. Runs themselves are clean: all banked,
about 4.5 catches and 150 xp each, which is near 10 xp an hour a bot.

Raising the caps to 8 bots and 16 traps (`-Dbots.hunter.areaBots=8`, `-Dbots.hunter.areaTraps=16`)
is a config-only test, and it is being run. Expect run starts to go up about 2.7x. It stops if
catches per run fall under 3.5 or walk stucks rise.

The wagtail tier is a later step. The engine rates the tropical wagtail at level 19 for about 95 xp
(2.8x a swift catch). There are 36 spawns in Feldip Hills, reachable on the planner with no doors,
but the route runs near ogres (about twice the exposure of the swift route). The blocker is bots:
only two or three are level 19 today. The change is now built, off by default
(`-Dbots.hunter.wagtail`): a third tier, a new anchor with its own three-bot cap, and the feather
added to the banked items. It has not been run in a test. A test must seed bots at Hunter 22 and
combat 50 and start them at Yanille, because the live fleet is too low to give enough catches.
It passes if stripy feathers are banked by at least three bots and Hunter xp per hunting bot is
at least 1.5x the flag-off world, with no more deaths or walk failures than flag-off plus two.
Drop it if fewer than 10 bots reach 19 after three days live.
