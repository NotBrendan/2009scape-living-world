# Wool spinning: bots get a turn but the job never starts

## The idea

A bot with Crafting under 10 should shear sheep at the Lumbridge pen, walk to a spinning wheel
and spin the wool into balls of wool. That trains Crafting for free and fills a shelf the market
is short of. The switches are `-Dbots.craft.spinJob` and `-Dbots.craft.spinJob.fix1`. The code
is in `content/custom/W16.java`.

It works in two steps. First `W16.woolTurn` decides the bot has a wool "turn": flag on, Crafting
under 10, the bot is in the share, the turn counter is due, and balls of wool on the Exchange are
under target. Then `W16.lift` raises the wool job's weight to 50 so the job chooser should pick
it. When the chooser picks it, `W16.woolJob` runs and prints either a start line ("chains wool to
balls of wool") or a "wool skip" line with the reason.

## What we found

On the live world the hourly line (`[Spin] wool hour`) showed turns but no starts and no skips.
Over one day: 23 turns, 0 starts, 0 skips, in all 11 hourly lines. Stock of balls of wool sagged
from 115 to about 65 against a target of 150, so there was demand the whole time. The flax
version of the same idea kept working next to it.

Every call to `woolJob` ends in a start line or a skip line. Zero of both means `woolJob` is
never reached. The turn is given, the weight is lifted, and then the wool job loses the pick
somewhere later in `SmartAdventurers.chooseJob`. The comment on `W16.lift` says as much: every
chooser gate after it still applies.

It had worked: an earlier day on the live world showed 11 starts. It stopped after a later
update, so it looked like that update broke it. It did not. `W16.java` was identical before and
after, and nothing in that update touches the wool path. Test worlds on the newer code start
wool jobs fine. What changed was the state of the bots, not the code.

We found three places in `chooseJob` that drop a turned wool job without a word:

1. **The broke branch (live candidate one).** For a bot under 400 coins the chooser replaces the
   score with a coin value: what the job's product sells for, cut by distance and crowding. That
   branch never reads `weight`, so the lift is thrown away. Raw wool is worth a few coins, so a
   broke bot's wool job loses to every pickpocket and every sellable gather. The wool turn is
   not broke-gated on purpose (wool is a free job), so broke bots do get turns and then lose
   them. Bots with Crafting under 10 are the newest and the poorest.
2. **The thieving damp.** Shearing is filed as a thieving-kind job. `-Dbots.jobShare` multiplies
   thieving jobs by 0.1 when the thieving share of all bots is 0.15 or more. That runs after
   the lift. This explained the test worlds with a high thieving share. The live world sat at
   0.07 to 0.11, so it is not the live cause.
3. **The far-and-poor gate (live candidate two).** A job more than 320 tiles away is skipped
   before scoring when the bot has under 5,000 coins. Wool has one spot, the Lumbridge pen, so a
   far, poor bot loses its turn before the lift is ever read. About a quarter of the
   low-Crafting bots on the live world spent most of their time farther away than that.

Both live candidates fit the test worlds: where every bot starts with 7,000 coins (nobody broke,
nobody under 5,000) about 0.8 wool jobs started per turn, at any thieving share; worlds with no
starting coins started few or none. That evidence cannot tell candidate one from candidate two.

## Why it is not done

The live cause is not proven, and there are two candidates (1 and 3 above). No log line says
whether the bot holding the turn was broke or far away. Only about 5% of bots are broke at any
one moment, so for 0 of 23 turns to start, about nine in ten turn-holders would have to be broke
at their turn; the far-and-poor gate may be doing part or all of the work.

Two things were built, neither tested on two worlds:

- `-Dbots.craft.spinJob.count`: logging only. Adds `brokeTurns=`, `woolFar=` and the other
  drop counters to the wool hour line. It changes no pick.
- `-Dbots.craft.spinJob.fix2`: exempts the turned wool job from the thieving damp (gate 2). It
  does not help the live world on its own.

The real fix is designed but not built, because it changes what a broke bot does with its time,
and that costs coins.

## What to try next

1. Turn on `spinJob.count` and read one day of wool hour lines. It counts both candidates:
   `brokeTurns` (candidate one) and `woolFar` (candidate two). Whichever is close to `turns` is
   the cause; if both are large, fix both.
2. If it is the broke branch, build `-Dbots.brokeJob.keepTurn` (default off): inside the broke
   branch, when the job is this bot's turned wool or flax job, set the coin value to at least
   `keepTurn.v` (800 was the design). It has to be a coin floor, not the weight path: weight
   scores are near 50 and coin scores run 240 to 1,440, so the lifted weight would still lose.
   800 beats the common low-level pickpocket jobs and loses to the better ones.
3. Print a line when a broke bot keeps its turn, so the test can count it.

## How you would know it works

Two test worlds with no starting coins, one flag apart. The world with the fix shows "keeps its
turn" lines, `brokeTurns` above zero and wool starts above zero. The other shows none. Then
check the coins: the worst case is about 195 coins lost per turn moved off a coin job, so total
coins across all bots should not fall by more than that times the kept turns. Turn it off if
broke bots (under 400 coins) pass 10% of the fleet, or if starts stay at zero after ten kept
turns.
