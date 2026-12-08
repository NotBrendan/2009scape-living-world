# Buying food on a small purse

## The idea

When a bot banks, it tops its food back up. A "food ladder" picks the best food its hitpoints
allow (lobster early, then swordfish, monkfish, shark) and buys it, but only if the cost is no
more than a fifth of the purse. The aim is to stop bots running out of food mid-fight, the
failure behind the slow trips in [full-trip-fighting.md](full-trip-fighting.md) and the silent
bots in [mountain-troll-food.md](mountain-troll-food.md).

## What we saw

A bot normally wants 10 food per trip. At shop prices (lobster 161, swordfish 240, monkfish 138,
shark 180) the "a fifth of the purse" rule means a rung only fires with a big purse:

| Rung | Purse needed to buy 10 |
| --- | --- |
| Monkfish | 6,900 |
| Lobster | 8,050 |
| Shark | 9,000 |
| Swordfish | 12,000 |

We counted every "coins left" line from one day of play: 410 lines, 83 of 102 bots. By last
purse, 0 of 83 could fire even the cheapest rung. At their best purse of the day, 7 could. The
lever was dead for the bots that actually play.

It was not even a spending cap. When the ladder refuses, the old buying path runs, and it buys
the full amount for any bot that can pay for it outright, up to the whole purse. So the
fifth-of-purse rule only kept poor bots off the better food. It did not protect the purse.

A first test design seeded bots with 20,000 coins. No live bot was within a factor of two and a
half of that, so a pass there would only have shown the mechanism works in a world we do not have.

## What we tried

A part buy. Instead of asking for the full 10 and refusing, the bot buys what a fifth of its
purse covers: n = the smaller of what it wants and (purse / 5) / price. The rung fires only when
n is at least 3, otherwise it falls to the next rung, as before. Worked cases for monkfish:

* Purse 1,500, wants 10: share is 300, n is 2, refuse. The poor bot stays on the old path.
* Purse 2,070, wants 10: n is 3, buy 3 for 414.
* Purse 4,000, wants 10: share is 800, n is 5, buy 5 for 690.
* Purse 20,000: n is 10, same as before.

Spend never passes a fifth of the purse. The change sits behind its own switch, off by default,
on top of the ladder switch.

## What a test showed

Nothing yet. The test is planned or running, and we claim no result. The design, fixed before any
log existed:

* A paired test with the part-buy lever on in one world and off in the other. The ladder is on in
  both, so one switch differs.
* Both worlds start every bot with 3,000 coins, the live-like case. A fifth is 600: 4 monkfish or
  3 lobster.
* Fire check: at least 3 part-buy lines from at least 2 bots in the lever world, none in the other.
  No bot may buy twice within a minute (one ladder buy per bank visit).
* Money check: the coin gap must sit within 15,000 coins of zero, plus whatever the lever booked
  as bought food, capped at 42,000 (a fifth of the starting coins).
* Safety checks: out-of-food retreats no more than twice the other world's share, deaths no more
  than twice plus two.

## What is still open

* The test result, and a second pass with the worlds swapped.
* A second food purchase in the same bank visit could part-buy again on what is left. The test
  watches for it; if it shows up, one part buy per visit is the fix.
* How many live bots reach the hitpoints needed for monkfish was not measured.
* A pass here clears the part buy on top of the ladder, not the ladder against today's code. That
  needs one more pair with both switches off in one world.
