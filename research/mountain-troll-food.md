# Mountain trolls and food

## The idea

Some of our richest bots go quiet near the mountain trolls and never come back. A bot with a
big purse should be the safest one in the world, so this looked wrong. The idea is a food gate:
do not start a troll trip unless the bot carries enough food and has enough hitpoints. The same
kind of gate already exists for Morytania hunts (`-Dmory.foodMin`, in SmartAdventurers.java).

## What we found

A "vanish" is a bot whose player object disappears with no logout line. The combat code removes
a bot at zero hitpoints and prints nothing, so a death looks like a disappearance.

Three rich bots go silent in 79 of 164 test runs. In 28 of
those the last thing they did was reach the mountain trolls, after a Camelot teleport with
only about ten trout in the pack. Trolls hit hard and a trip like that is short on food.

Two lines from test logs show the shape of it:

    [Slayer] <bot> task trip TROLLS -> Mountain trolls (154 left)
    [NavShadow] outcome <bot> ... arrived after 470 s (planner: 694 tiles)

Nothing from that bot follows. In the same logs, other bots on a hard hunt show the warning
signs first:

    [AfkTasks] <bot> emergency teleport (low on health with no food left) to [2809, 3441, 0]
    [SafeRetreat] <bot> holds at [2809, 3441, 0] (hp 34/94 poisoned=false food=0 ...)

So a bot that runs out of food usually tabs out and holds. The troll dropouts look like the
ones that do not get the chance.

## Why it is not done

We have not proved the cause. The logs end at the arrival line, so the link to death is an
inference from timing, not a death line.

The gate was built and tested, but it never fired. The test sent every bot straight to the
trolls through a shortcut that skips the code where the gate sits, so the gate was never asked.
Also, in the live world only about two bots a day fight trolls, and they get there through Slayer
tasks, which do not pass the gate either. So the test said nothing either way. It is parked until
the gate also covers the Slayer task path.

## What to try next

* First add one log line when the combat code removes a bot at zero hitpoints. Then the cause
  is a count, not a guess.
* Add the same food and hitpoints check to the Slayer task path, so a troll task is held back
  until the bot has food.
* Then test with bots given a troll Slayer task, not bots sent straight to the trolls.
* Keep it behind a flag, default off, so a test world can run with and without it.

## How you would know it works

Fewer silent rich bots in a three-hour run with the flag on, with no drop in kills and no rise
in food bought per kill. Count silent bots among those rich ones, and check the new
death line count falls with them.
