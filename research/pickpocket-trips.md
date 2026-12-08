# Pickpocket trips: a long walk for one pocket

## The idea

A bot that walks across the map to pickpocket should stay and pick a fair number of pockets.
It did not: nearly every trip ended after one to five pockets. `-Dbots.thieve.tripPicks` (off
by default) sizes each trip to 10 pockets. Thieving was one of the skills furthest behind, and
this is the cheapest lift we found for it.

## Fix list (start here)

1. Built, and passed two tests. It was never turned on in the live world.
2. It creates new coins. Turn it on by itself, with someone watching the world's coin total.

## What we found

**Why trips were short.** A job stops when the bot has collected its target. For most jobs the
target comes from what the market wants. Coins have no market target, so a coin job fell back
to a floor of 14 coins (the sizing is in `SmartAdventurers`, where the job is started). A
warrior's pocket holds 18 coins. So a bot walked 123 tiles from Lumbridge, paid the Al Kharid
toll, picked one pocket for 26 XP and went home. Farmer trips ended after 2 pockets and man
trips after 5. A normal three-hour world had 165 to 225 such trips. Knights were already fixed
the same way earlier (30 pockets a trip).

**The fix.** `W157ThieveTrip` sets the target to ten pockets' worth for the Man, Farmer, Warrior
and Guard targets. Knights, Master Farmers and stalls are untouched.

**The cap.** Pocket coins come from nowhere, so longer trips mint money. The first build was
refused for that. The fix adds a world ceiling: 2,500 planned pocket coins an hour
(`-Dbots.thieve.tripPicks.coinsHour`). Once the hour's budget is used, trips run at the old
size. At the default that is at most about 60,000 new coins a day.

**The tests.** Two worlds, one flag apart, three hours, ordinary bots with no seeding. Run
twice on different rosters.

| | first test, on / off | second test, on / off |
| --- | --- | --- |
| Pockets per sized trip | 9.6 / 2.2 | 7.9 / 2.1 |
| Thieving XP from pockets | 15,262 / 4,989 | 16,202 / 4,315 |
| Sized trips | 61 | 58 |

Pocket XP about tripled. The world coin totals stayed inside noise both times (3.6 points one
way, 0.6 the other). Planned pocket coins stayed under the ceiling. No errors.

The second test first failed a check on trips ending badly. The cause was two bots stuck with
a full bank and a full pack, a separate fault that also showed in the flag-off world (see
[full-bank-stuck-bots.md](full-bank-stuck-bots.md)). With those ends set aside it passed.

Both tests passed and the switch was cleared to go live. It counts as a money change, so it
waits for a restart of its own; it was not yet switched on when these pages were written. If
`bots.thieve.tripPicks` is in `deployment/recommended-flags.txt` in your copy, it is on.

**A related idea we dropped.** Valuing guard pockets higher (`bots.thieve.guards`) was parked
before building. About a third of bots have Thieving 40 or more, but those bots almost never
choose to pickpocket: 1 to 3 warrior trips out of 50 to 80 came from them.

## Why it is not done

Only the order of switching. A switch that mints coins must go on alone, at a restart someone
will read one hour and three hours later. Other switches were ahead of it in the queue, and
the project paused before its turn. The code and both test results are sound.

## What to try next

1. Turn on `-Dbots.thieve.tripPicks=true` and nothing else at a restart.
2. Read the hourly line from `W157ThieveTrip` (trips, per-target counts, picksPlanned,
   thieveXp) and the world coin total at one hour and three hours, then daily.
3. If the coin total climbs faster than before, lower the ceiling to 1,500 an hour. If it
   holds for a week, try 4,000.
4. Fix the full-bank fault first if you can. It muddies the "trips end well" count.
5. Later: the capped trips still walk 123 tiles for one pocket. A better rule would skip a
   pickpocket trip when the hour's budget is spent, or pick a closer target.

## How you would know it works

Sized trips average 8 or more pockets. Thieving XP from pockets is at least double the day
before. Planned pocket coins never pass the hourly ceiling, and the world coin total rises by
no more than about 60,000 a day from this source. Trips that end badly stay within a few
percent of before. After a week, average Thieving has moved toward the other skills.
