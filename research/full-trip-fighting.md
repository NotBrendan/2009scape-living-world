# Full-trip fighting

## The idea

Fight trips looked short. A bot would kill a few monsters, reach its loot target, walk to the
bank and walk back. Fewer and longer trips should mean less walking and more fighting.
`-Dbots.fight.fullTrip` (in `W180FullTrip`) makes a fight trip run to the full trip size.

## What we found

Trips got longer. Kills went down.

| Three hours, 60 bots | ON | OFF |
| --- | --- | --- |
| Fight trips | 320 | 484 |
| Minutes spent fighting | 2,343 | 2,471 |
| Kills | 4,177 | 4,431 |

The ON world made 164 fewer trips and still fought for fewer minutes. If walking had been the
limit, those saved trips would have come back as fight time. They did not.

Two reasons:

* Fighting is only about 22 percent of bot time in both worlds. The rest is quests, Slayer,
  artisan work and paid jobs. Trip length does not touch that share.
* Some fights are slow. Trips that ended "out of food" ran about 27 minutes at about half a kill
  a minute, against three kills a minute on normal trips. On those the loot target is never
  reached, so the trip only ends when the food is gone. The flag moved about 280 fight minutes
  out of fast trips and into these slow ones.

## Why it is not done

The plain flag was shelved, but a second design was tested and passed its first test. It only
extends a trip when the bot starts with enough food, and it stops the short loot stops that
cut trips off early. In three hours, short loot stops fell from 226 to 0 and the fighting part
of a trip rose from about 5.1 to 6.3 minutes. Running out of food stayed inside the allowed
rate (25 of 315 trips), and nobody died on either side.

That is one pass. The second, confirming test, with a fresh roster and the worlds swapped, also
passed: short loot stops 188 in the OFF world, 0 in the ON world. So the food-aware design has
the two passes a change needs. It was not shipped before the pause on purpose. It is a money
switch, and nobody would be there to watch the hours after it went live. One more fix is needed
first: the search that counts its log line on the live server expects the tag at the very start
of a line. Live server logs put a timestamp first, so that search would read zero.

## What to try next

First, fix the live-log search for its fire line (match the tag anywhere in the line), then ship
the food-aware design alone and watch the first hours of coins and kills.
Beyond that, the lead is in the slow fights, not the trip length.

* Slow, out-of-food fights take between 17 and 28 percent of all fight minutes in both worlds.
  Steer bots away from them. Score a monster by kills per minute the bot has actually achieved
  there, and drop the spot when it is far below the bot's usual.
* Measure where the other 78 percent of time goes per job type. The logs do not carry minutes
  per job, so add that first. It is the reading most likely to find real combat experience.
* Related: a fight trip ends at once when no bank is within 220 tiles, usually after one kill.
  We counted about 90 such trips a day. A filter on fight spots by distance to a bank fixes it.
* Whatever you test, add a check that ON fight minutes and ON kills are at least equal to OFF.
  Without it a test can pass while gaining nothing.

## How you would know it works

More kills and more combat experience per bot over three hours, with deaths and food bought no
higher. Longer trips are not the measure.
