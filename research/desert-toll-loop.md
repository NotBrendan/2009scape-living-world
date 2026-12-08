# The desert toll loop: paying the Al Kharid gate over and over

## The idea

The Al Kharid gate costs 10 coins each way. A bot bound for the desert should pay once at most,
walk through Al Kharid and leave by the Shantay Pass. `-Dbots.nav.tollDesert` (off by default)
makes that so: a destination in the desert counts as east of the gate, so the bot is never sent
back west through it.

## Fix list (start here)

1. The fix works. Tolls fell by 94% in a test. Nothing to rebuild.
2. The coin check on that test could not be read, because the bots started too poor. Rerun it
   with a bigger starting purse before turning the flag on.

## What we found

**The loop.** `AfkTasks.Runner.tollHop` picks which way to cross the gate by one number: is the
destination's x east or west of the gate. A desert hunting spot such as the desert wolves lies
south of Al Kharid but a little west of the gate line. So a bot standing inside Al Kharid reads
"go west", pays 10 coins and hops out. The route then turns back east, because the only way
into the desert is the Shantay Pass, and the bot pays again. A stuck-bot rescue fires about
every five minutes, and then the loop starts over.

It is old and it hits every world. The worst test bot paid 350 tolls in three hours. One bot in
the live world paid 63 in an hour.

**The fix.** With the flag on, `W195TollDesert` uses the region test `Runner.desertSide`. If the
destination is on the desert side, the west hop is refused and a log line says so (once per bot
per ten minutes). A bot still west of the gate gets the east hop only if it has the 10 coins.

**The test.** Two worlds, one flag apart, bots seeded in Lumbridge with 1,500 coins and sent to
hunt desert wolves, three hours.

| | flag on | flag off |
| --- | --- | --- |
| Gate tolls paid | 127 | 2,179 |
| Worst single bot | 6 | 149 |
| "Cannot pay the toll" lines | 0 | 167 |
| "Broke" lines | 101 | 332 |

Stalls at the gate, stuck bots and errors were level. So the function is proven.

**Where the saving went.** The flag-on world paid 20,520 coins less in tolls. But at the end it
held only 6,338 coins more than the other world. About 14,000 coins of the saving is missing.
We traced it this far:

- About 5,600 went on more shop buys in the flag-on world (105 buys against 89).
- Settled by a recount: the flag-on world also paid 5,580 coins more in non-toll fees (teleport
  rune fees: 117 payments worth 21,060 coins against 86 worth 15,480). The count that had them
  equal summed only four of the twelve fee kinds, which happened to match at 9,180 on both sides.
  Some of a rune fee goes to the bots who sold the runes, so less than 5,580 may have left the world.
- The rest, between about 3,000 and 8,600, is not a fee or shop buy we could name. The flag-off
  bots hit zero coins early. Their world total sat flat for the last two hours. A broke bot cannot
  spend, so the flag-off world looks thriftier than it is. This is a floor effect of the small purse.

## Why it is not done

Our coin check compares how much each world's coins fell. It only means something when the
purse size has known noise and neither world is pinned to zero. At 1,500 coins both fail: the
noise between two identical worlds was already as large as the gap we measured (about 13
points), and one world sat on the floor. So the test came out inconclusive. Not a fail: every
function rule passed. A second pass on the same purse was running at the pause and will hit the
same wall. A third pass on 7,000 coins was prepared and never launched.

## What to try next

1. Rerun the pair with `-Dsmartbots.seed.coins=7000`. Keep everything else: Lumbridge start,
   combat 50, desert wolf hunters, three hours, the flag as the only difference.
2. Before reading coins, check the purse did not floor: under 10 "cannot pay" lines in the
   flag-off world, and "broke" lines roughly level.
3. Expect the flag-on world to keep more coins, by about 7 to 10 points. That is the tolls not
   paid. Work out the toll saving by hand (10 coins times the toll difference) and add it back.
   What is left should be inside the normal noise.
4. If the flag-on world loses more coin even after that, do not rerun. Tally fees and shop buys
   per world and name the route the extra coin left by.
5. Not covered by the fix: `Scenarios.atToll` (the replay model) still uses the old rule.

## How you would know it works

Tolls in the flag-on world are under half of the flag-off world, and no bot pays more than
about ten in three hours. Gate stalls are level. On a 7,000 purse the coin gap, with the unpaid
tolls added back, sits inside the noise of two identical worlds. In the live world, no bot shows
dozens of gate tolls in an hour, and the five-minute rescues near Al Kharid stop.
