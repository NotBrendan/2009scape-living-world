# Alchemy at scale

## The idea

High Alchemy is how real players trained Magic past 55: buy cheap bows, alch them. Bots have the
routine. It should run for every bot that can afford even a few casts.

## What we found

On a long-running world the routine was considered about a hundred times a day and cast zero
times. The old path has four silent exits: too few nature runes on the market, no surplus bows on
the shelf, alch value not above cost, and a fixed batch of ten casts the bot cannot afford. None
of them prints a line, so the log cannot say which one stops it. With a typical purse under 2,000
coins, the fixed batch of ten is the likely one.

The fix is already written. `-Dbots.magic.alchAll.fix1` (in `W60Fire`) sizes the batch to the
purse and prints one skip line with the reason. A second flag, `fix2`, picks the bot that can
cast the most first. Alchemy creates coins, so it runs with `-Dbots.coin.alchCap`, which caps the
coins made per hour and per day across all bots.

## Why it is not done

The first two tests never fired:

* The first test build was too old, and its roster had no bot that qualified.
* The second build had the flags but not the class that sets market prices and shelf stock at
  start-up. It silently ignored those start-up settings, so the bows and runes were never there.

In a fresh test world the conditions for alchemy do not arise within three hours. You need a
world that starts with them, so we ported that class (`SeedMarket`, test-only) to a newer build.

Seeded that way, the fix and the cap passed two tests together, the second with the worlds
swapped. The ON world wrote 15 and then 16 alch plans; the OFF world wrote none both times.
Neither pass showed more stuck bots ON than OFF. The coin gap stayed inside the noise both ways:
3.3 points poorer, then 1.8 points richer, close to zero on average.

It still did not ship. Three things were missing:

1. The fix had not been approved for release. It had passed, but nobody gave the go.
2. The cap was never tested on its own terms. In both tests it booked every cast and never had to
   refuse one, so the refusal path (the daily limit) never ran. The tests prove booking, not the
   brake.
3. The code review was drafted but not signed off. About twenty-five commits ride along with the fix,
   and each needs a yes or a no.

## What to try next

1. Test the brake first. Seed the market as in steps 2 and 3 below, set the cap's daily limit low enough
   that it must refuse within the first hour, and check that refused casts are counted and cost
   nothing. Then run the normal pair.
2. Check whether your copy has `SeedMarket`. If not, write a small test-only start-up class that
   puts a bow surplus on the shelf (yew longbow, item 855, well over its target stock), enough
   nature runes (60 or more), and a guide price for the bow that makes the alch profitable.
3. Seed a few bots at Magic 55 or higher with 1,500 to 2,000 coins. Use a poor purse on purpose:
   that is the case the fix exists for.
4. Run two worlds. Both get the seeded market. Only one gets `alchAll.fix1` and `alchCap`.
5. In the first hour, look for the hourly `[W60]` line with `alchPlans` above zero. If it is zero,
   stop and fix the setup.

## How you would know it works

The ON world shows alch plans and casts above zero, and skip lines that name a reason. The OFF
world shows none. Coins made stay under the hourly and daily caps. Because alchemy creates coins,
check the coin gap in both directions: the ON world getting much richer than the noise allows is
also a fail. We judged this to be the best gain for the effort of anything in this folder.

## See also

* [runecrafting-altar-loop.md](runecrafting-altar-loop.md): two fixes that passed world tests and wait on a switch that is not on yet.
* [item-chains.md](item-chains.md): item chains that need a working market to matter.
* [how-we-test.md](how-we-test.md): why two passes with swapped worlds are needed before release.
