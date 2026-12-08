# Smaller leads

Short notes on things that did not need a page each. Same idea: what we saw, and what we would
do next.

## Desert toll ping-pong (fix built, being tested)

Bots heading for the desert paid the 10 coin Al Kharid gate toll, came back through, and paid
again, in a loop. The worst bot paid 350 tolls in three hours and needed a watchdog rescue about
every five minutes. Cause: the code picks which side of the gate to walk to from the
destination's east-west position alone, which is wrong for desert trips. `-Dbots.nav.tollDesert`
fixes the side choice. If it is in `deployment/recommended-flags.txt`, it is done. To check:
count toll payments per bot per hour. Nobody should be far above the rest.

## Pickpocket trips that ended after one pocket (being tested)

A coin job has no item target, so the trip's stop size fell back to 14 coins, and one pocket
from a warrior is 18. Every pickpocket trip ended after one pick. `-Dbots.thieve.tripPicks` sizes
the trip to ten pockets, with a world-wide cap on coins per hour
(`-Dbots.thieve.tripPicks.coinsHour`, default 2,500) because pickpocketing creates coins. It
passed twice, the second time after a re-read that set aside two full-bank stuck bots. If you
turn it on, turn it on alone and watch the coin total. Lower the cap to
1,500 if coins climb. The useful lesson is general: read why a common job stops early.

## Fight trips with no bank nearby

A fight trip ends at once when no bank is within 220 tiles. About 90 trips a day ended after
one kill this way, mostly at moss giants, crocodiles and lesser demons. Filter fight spots by
distance to a bank when choosing the job. Low priority, small gain.

## Bursts of "recover" lines

`AfkTasks` sometimes prints dozens of recover lines in a few minutes: 75 in one test world, 43
in another, flag on or off. The cause is unknown. They are mostly harmless, but they made two
tests fail for no real reason. Someone should read a burst from start to end and find the
trigger.

## Jobs dropped when there is no route

`-Djobs.dropNoRoute` drops a job when the bot has no route to it, where before it tried
and failed. It passed on a normal roster. It failed where the roster was started at hard-to-reach
spots: dead starts fell only to 0.81 of the OFF count and the rule wanted half. It needs a
second pass on a normal roster.

## Ranged gear ladder, Defence catch-up, food ladder

`-Dbots.ranged.ladder` passed once. Its default hourly cap is far too high for a small world.
Run it only with `-Dbots.ranged.ladder.perHour=1000`. `-Dbots.stance.defCatch` (a stance change for
bots whose Defence lags) and `-Dbots.foodLadder` were both mid-test when these pages were
written. Each needs two clean passes before it goes on the recommended list.

## Parked levers: when to pick each one back up

Five skill switches are built or specified but parked. Each has one test for "now worth
another try". All five are off by default. "Evidence" names our own test run; the logs are not in
this repo.

### Slayer fare floor (`-Dbots.slayer.fareFloor`)
- What it does: today a far Slayer task is closed to any bot under 5,000 coins. This switch asks for
  two teleport fares plus 500 coins instead.
- Why parked: it fired (16 lines) but only 2 bots joined a far task, and the test wanted 8 joins from
  5 bots. Our test worlds have few bots with 2,000 to 5,000 coins, and a seeded roster has no A/A noise set.
- Revive when: a log from the OFF arm shows at least 10 far-task skips per 60 bots per day, or a
  roster has at least 8 bots in the 2,000-5,000 coin band. Then run an A/A pair first.
- Count: `grep -c "far+under5k" soak-OFF.log` (OFF) and `grep -c "^\[W150\] fareFloor" soak-ON.log` (ON).
  Count decisions, not candidates (one decision printed six lines).
- Evidence: one three-hour A/B test.

### Firemaking line ready (`-Dbots.fm.lineReady`)
- What it does: a Firemaking bot walks to the nearest line spot 40 to 150 tiles away and lights its
  own banked logs, instead of waiting for a close spot.
- Why parked: built and unit-tested, never run live. It needs a steady log supply, so both test arms
  must run the Woodcutting ladder below.
- Revive when: the Woodcutting ladder is live and an OFF arm shows at least 15 "ladder" lines in
  3 hours, plus at least 10 Firemaking jobs that ended for lack of a spot.
- Count: `grep -c "^\[W42\] ladder .* cuts " soak-OFF.log`, then in the ON arm
  `grep -c "^\[W156\] lineReady" soak-ON.log`.
- Evidence: unit tests of the built feature, flag on and off.

### Woodcutting ladder (`-Dbots.wc.ladder`)
- What it does: Woodcutting bots move up to better trees (oak, willow, maple, yew) as their level
  rises.
- Why parked: the unseeded test was invalid. It had 6 ladder lines where the judge needed 15. An
  older start-up setting that used to supply them is no longer read.
- Revive when: a 3 hour OFF arm shows at least 15 ladder lines on a roster with at least 20 bots at
  Woodcutting 15 or more.
- Count: `grep -c "^\[W42\] ladder .* cuts " soak-OFF.log`.
- Evidence: one three-hour A/B test.

### Barbarian course exit (`-Dbots.agility.barbExit`)
- What it does: a bot that finishes the Barbarian Outpost course walks to the bank instead of
  standing at the gate until the 20 minute idle limit.
- Why parked: the problem it fixes never showed in test. Live logs had 61 such idles in a day, from
  14 bots. The test worlds had none in 180 minutes.
- Revive when: a test world's OFF arm shows at least 3 gate idles in 3 hours, or a live log shows at
  least 20 a day.
- Count: `grep -c "idle at \[2545, 3569" soak-OFF.log`. In the ON arm: `grep -c "^\[W154\] barbExit" soak-ON.log`.
- Evidence: one three-hour A/B test.

### Thieving guards (`-Dbots.thieve.guards`)
- What it does: sends bots with Thieving 40 or more to the guard pickpocket row.
- Why parked: never built. Our pre-check showed the bots that pickpocket warriors are fresh ones at
  Thieving 25 to 35. Bots at 40 or more almost never take that job, so the lever has nobody to move.
- Revive when: in a 3 hour OFF arm, at least 20 pickpocket starts come from bots at Thieving 40 or
  more (we saw 4 to 11).
- Count: `grep "pp_" soak-OFF.log`, then join the bot names to their Thieving levels in the roster save.
- Evidence: a log count done before building.

## Flat skills: Firemaking and Fishing

Both skills barely moved in a three-hour read. The cause is different in each.

### Firemaking
Firemaking has no job of its own. It happens only at the end of a trip, through the fire line, and
three gates cut most tries:

* A 1-in-4 roll, so three trip ends in four never try.
* A 90-minute gap per bot.
* No fire spot within 40 tiles, the biggest counted drop (48 misses against 43 starts).

Logs are also thin: willow and oak sit only 30 to 80 over target, so packs are 5 to 23 logs. The
big surplus is yew, out of reach under level 60. One bot level takes about 27 hours at this rate,
so starts, not experience per start, are the limit.

Proposed flag, default off: `bots.fire.line.band` (needs `bots.fire.line`). For bots under level 60
it skips the 1-in-4 roll, widens the spot search from 40 to 120 tiles on a planned walk, cuts the
gap to 45 minutes, and lets normal logs feed the line for levels 30 to 59. Expect about three
times the starts. The hourly cap stays.

### Fishing
High-level bots fish bait. 48 of 90 starts were sardines and herring (20 to 30 xp), all by bots at
Fishing 60 or more, pulled by the bait bounty. A swordfish trip is worth about four times a bait
trip. The better rungs are cut when a bot has under 5,000 coins: the guild rule skips rungs from
tuna up even for a bot already at Catherby, and any far job needs the 5,000. Bots under 400 coins
never get a ladder turn.

Proposed flag, default off: `bots.fish.ladder.band` (needs `bots.fish.ladder`). It keeps high rungs
when a non-guild spot is within walking reach, scores bait and net rows low for bots at Fishing 40
or more when a better rung is in reach, and exempts ladder-lifted rows from the far-job rule when a
walk is planned. Expect fewer bait starts by 60+ bots and more swordfish and lobster.
