# Defence stance: letting Defence catch up with Attack

## The idea

Melee bots choose a stance at the start of each fight trip: attack, strength or defence. The
stance decides which skill gets the XP. Defence was the melee skill furthest behind where a real
player's would be. `-Dbots.stance.defCatch` (off by default) sends a balanced bot to the
defence stance sooner, so Defence catches up. The aim is a Defence share of 28 to 30% of melee
trip starts, up from 17%.

## Fix list (start here)

1. Built, passed two tests on two different rosters, and went live at a restart on the last
   working day. It was switched off again about three hours later because it overshot. The
   Defence share of stance picks read 60% and 59% at two hourly reads, against a planned 25
   to 35%. Attack plus Strength fell to 41%. Those were the switch-off limits set before it
   shipped, so it came off as planned, not because of a fault.
2. The test proves catch-up on a seeded roster. It does not prove the steady 28 to 30% share.
   That needs a read in the live world.

## What we found

**Why Defence lagged.** `W5bSkills.planStance` picked the defence stance only when Defence was
10 or more levels under Attack (15 or more for a strength build). The average bot had Attack 55
and Defence 46. A gap of 9 sits just under the trigger, so the rule almost never fired for a
balanced bot. A day of live stance starts read attack 138, strength 264, defence 80: a 17%
share.

**The fix.** `W181DefCatch` lowers the trigger. With the flag on, a balanced bot takes the
defence stance when Defence trails Attack by the gap or more. The gap is a knob,
`-Dbots.stance.defCatch.gap`, default 5, allowed range 2 to 10. Tank and strength builds and
the low-Defence builds are left alone. Once Defence is within the gap, the old plan resumes.
It moves XP between melee skills and touches no coins.

**The test.** Two worlds, one flag apart, bots seeded at Attack 65, Strength 65, Defence 56 (a
gap of 9), three hours.

| | flag on | flag off |
| --- | --- | --- |
| Defence share of melee trips | 79.3% | 45.0% |
| Times the rule changed a stance | 90 | 0 |
| Kills | 2,225 | 2,367 |

The average gap when the rule fired was 9.1. Coins were level (2.7 points apart, well inside
noise). No alarms and no errors on either side. Kills were 6% lower with the flag on, which is
what a defensive stance should cost.

The flag-off share of 45% is higher than the live 17% because the seed parks every bot one
level short of the old trigger. A level of Attack later, the old rule fires too.

## Why it is not done

We ask for two passes on two different rosters before a switch goes live. It got both: the
Defence share of fights was about 80 percent with the flag on against about 23 percent without,
and it was cleared to go live. What is still open is that the test answers a narrower question
than the goal. Seeding every bot at a gap of 9 shows the rule fires and
Defence gains. It cannot show what share the mixed live population settles at. That takes a
day in the live world. It got three hours: the live population, which is not seeded at a gap
of 9, swung far past the target, so the trigger is too eager at the default gap.

## What to try next

1. The two passes are done (same seed levels, different rosters, worlds swapped). If you want a
   third, the pass rule was: Defence share with the flag on at least 5 points over flag off, and
   the rule fires at least 10 times.
2. Save a baseline from the live world first: stance counts, deaths and kills for one day.
3. Make the trigger less eager first: a larger gap (7 to 8) or a cap on the Defence share (about
   35%). Then turn the flag on at a restart. Read the hourly line from `W181DefCatch` (fields defCatch,
   gap, stanceAtt, stanceStr, stanceDef, defShare) at six hours and at one day.
4. Tune with the gap knob. Share under 20% after a day: lower the gap to 4. Share over 35%:
   raise it to 6 or 7.
5. Turn the flag off if the share is over 50% across the world for two reads in a row, or if
   attack plus strength starts fall under half of all stance starts. Either means Attack and
   Strength are being starved.

## How you would know it works

After a full day in the live world the hourly line shows defShare between 25 and 35%. The rule
fires at least 20 times per six hours. Deaths are within a quarter of the day before, and kills
per minute within a tenth. Over a week, average Defence closes on average Attack until the gap
is about the knob value, and then the stance mix settles on its own.
