# Slayer: the master floor and the gear ladder

## The idea

Two separate things.

**Master floor.** Some bots asked for a Slayer task and got nothing, because no master in the
bot's list would take its combat level. `-Dbots.slayer.masterFloor` (in `W174SlayerFloor`) sends
such a bot to the lowest master it can reach, so it gets a task.

**Gear ladder.** Higher masters give tasks that need gear, such as earmuffs for banshees.
`-Dbots.slayer.ladder` has a bot with the level and the coins buy the gear and move up a master.

## What we found

The master floor does its job. In two tests the "no master for combat" line went from 73 and 59
in the OFF worlds to zero in the ON worlds, and those bots took tasks.

Its money check was the problem. The feature spends nothing directly, but the tests started
every bot on 20,000 coins, a far richer world than we had a noise measurement for. A third test
failed: two of its three runs broke the coin bound. The drain turned out to be spread across
ordinary kit buying, not one clear leak, so the master floor is parked.

The gear ladder had two early failures that were not its fault: each time one rich bot dropped
out of one world's count, which moved that world's coin total by more than 100,000. Then a
money-safety gate was changed so that a rich bot's own purse sets the allowed spend. After that
the ladder passed two tests and was cleared to go live, on its own, at a later restart on the
last working day. It did not ship. That afternoon another switch overshot and was turned off,
and the rule for the day was that any switch-off stops further ships. The ladder went back to
testing and never ran live.

## Why it is not done

The ladder passed twice but never went live (see above); ship it alone at a restart with a
watcher for the first hours of coins. The master floor is parked after its third test. If
`bots.slayer.ladder` is in `deployment/recommended-flags.txt` in your copy, that one is done.

## What to try next

* **Master floor:** pace kit spending first, since that is where the drain showed up. Then test
  it at a normal purse: a few thousand coins, not twenty thousand, with a purse you have
  measured noise for.
* **Gear ladder:** watch it live. Decide beforehand how you treat a bot that leaves the count
  halfway; we think it should be excluded from both worlds' totals rather than counted as a loss.
* The ladder needs bots with combat about 74 and Slayer 20 or so to have anything to do. A fresh
  world has few. Seed levels for any test, and say so in your report.
* Not built: a smarter choice of master by what the bot can actually kill.

## How you would know it works

Master floor: "no master" lines at zero in ON, and the same bots showing tasks taken and
finished. Gear ladder: gear bought, a task from the higher master taken and completed with that
gear, no rise in deaths, and spending per hour inside the ladder's own cap.
