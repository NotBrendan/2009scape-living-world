# How we test a change

Bots are noisy. Two worlds started from the same data drift apart within minutes, so "I turned it
on and it looked better" proves nothing. `deployment/tests/README.md` covers the tools. This page
covers the method.

## The method

1. **Two test worlds, one flag apart.** Start both from the same pristine data with the same bot
   count. One has the new flag on, the other off. Compare the two launch lines before you walk
   away: they must differ by that one flag and nothing else.
2. **Three hours.** Shorter runs are mostly start-up noise.
3. **Write the pass rules before the run.** A wrong rule means a new run, not a new rule.
4. **Two passes.** For the second, swap the worlds (the one that ran ON now runs OFF) and change
   the roster seed. One pass can be luck or a quirk of one world's folder.

## What a pass checks

* **It fired.** The feature's own log line shows up in the ON world often enough to matter, and
  not at all in the OFF world. If it never fired, the run says nothing: it is not a pass and not a
  fail, and it needs a different setup.
* **It did what it is for.** More casts, fewer stuck lines, whatever the feature claims.
* **Nothing new broke.** No new exception kinds, no new alarm kinds in the ON world.
* **The coin gap is inside the noise.** See below.

A failed fire check or coin check is never outvoted. Two passes and one fail is a fail until you
can explain the fail from the logs.

## The coin-gap check

`CoinWatch` prints the total coins held by all bots. For each world take the percentage drop from
start to end. The gap is the ON drop minus the OFF drop, in percentage points. A positive gap
means the ON world lost more coins.

The catch: two *identical* worlds also show a gap. We ran pairs with no flag difference to measure
it. Over three hours an untouched roster gave gaps up to about 7 points. With every bot started on
7,000 coins it was about 5.5. With every bot on 1,500 coins it was over 13, which makes that setup
useless for money questions. So measure your own noise first with at least four identical pairs,
and use the setup you measured.

A gap inside the noise proves nothing either way. It only means the test cannot see a
difference. A gap outside the noise is a fail.

## The money-drain guard

For a feature that spends coins we were stricter on the draining side. With a noise bound near 7,
a gap above about 4.5 on the ON-loses-more side was not a pass. It got one more swapped run, and
passed only if the two runs averaged under about 4.7. Also add up what the feature spent from its
own log lines and compare that with the bots' total purse. That number is often clearer than the
gap. On a long-running world, keep a floor: if the coin total sits under roughly two thirds of
normal on two readings in a row, turn the newest money flag off.

## Traps we fell into

* **A judge that silently skips rows.** One checking script looked for "Ogre" when the log said
  "Ogres" and counted zero. Another split its results on a character that was also in the text.
  Run every new checking script on an old log before the real run.
* **A seed that never reaches the code.** We set start-up properties that no class read. Nothing
  complained, and the feature had nothing to act on for three hours. Check the fire line in the
  first hour, and make your launcher refuse a property the build does not read.
* **A world that spends unusually.** One rich bot leaving, or one world buying a house, moved the
  gap by more than any feature did. Before blaming the feature, find where the coins went.
* **Counting an exit code instead of the verdict.** A build script can exit 1 on a harmless last
  line and a checking script can exit 0 after printing FAIL. Read the verdict line.
* **Reading the last hourly line.** Hourly totals roll over. Sum the per-action lines.
* **Building before counting.** Five of seven ideas in one batch died because the problem they
  fixed almost never happened. Count it in an existing log first.

## Money-test rules

These are the rules of record for the coin-gap check (we call it M1). Every number below was
fixed before the tests it judged. "Gap" is always ON drop minus OFF drop, in points.

### Rule 1: seed bounds

The allowed gap depends on how the bots' purses were set at the start. Each start setup has its
own bound, measured on identical pairs of the same kind that gets judged: three hours, equal
rosters.

* **Untouched roster: 7.04 points** (rule of record). It is 1.645 times the RMS gap of 7
  identical pairs. The test is two-sided: a gap of -7.5 fails just like +7.5.
* **Every bot started on 7,000 coins: 5.48 points** (provisional). It is the largest gap of 4
  identical pairs. A set counts from 4 pairs; from 6 it becomes of record.
* **Old noise bound: 4.55 points.** The largest of 6 shorter, quieter pairs. It fails about one
  clean three-hour pair in four, so it is kept only for old checking scripts.
* **Money-drain guard.** A flag that spends coins, with a gap over +4.46, is not a pass even
  under 7.04. It gets one swapped second run. It passes only if the two-run mean is 4.67 or
  less and neither run is over 7.04.
* **Purse band.** A set's bound applies only if both worlds start within 25% of that set's
  usual purse. A richer start gets no points bound. The bound is held at its coin size, about
  62,500 coins.

Example: a stance flag showed +2.70 on an untouched roster. Inside 7.04, pass. A firemaking flag
showed +5.54. That is over 4.46, so it needed a second run at +3.80 or lower.
Example for the purse band: a test seeded at 20,000 coins per bot ended 96,423 coins apart.
Outside 62,500, fail. Its repeat ended 39,454 apart, which is inside.

### Rule 2: unfit seeds

A start setup whose identical pairs differ by more than 10.0 points is unfit. The coin gap then
says nothing, in either direction. There is no fallback to the 7.04 bound. Seeding every bot
with 1,500 coins measured 13.64, so it is unfit.

What replaces it: run the test again at 7,000 coins or on an untouched roster. Or decide on
the flag's booked cost (what its own log lines say it spent) and do not cite the gap at all.

Example: a magic flag run at 1,500 coins showed gaps of -0.37 and +1.53. Both look fine. Neither
counted. Its booked cost was about 7 points of the purse, larger than any bound, so it was held.

### Rule 3: the strict save-side rule (saveSide)

Sometimes ON ends richer because the flag removes an old spending path on purpose. saveSide
lets a test credit that saving, but only under all of these:

* The gap is negative (ON richer). A credit never helps a world that lost more.
* The credit is the coins OFF spent at named NPC shops on the path the flag replaces, minus
  what the flag itself spent. The shop list is fixed before the re-read.
* The design notes, written before the test, say the flag is meant to remove that path.
* Gap plus credit must land inside 7.04 on both sides.
* Guards: ON still drains at least 21.2% (the lowest drop seen in an identical world), the
  credit is 20 points at most, other spending in ON is within 25% of OFF, and ON has no new
  coin source.

Example: a ranged-gear flag stops rangers walking to the old bow and arrow shops. One run
showed -11.49 with a credit of 16.00. That gives +4.51, a pass. The other run showed -6.38 with
a credit of 14.47. That gives +8.09, a fail: the saved coins were going somewhere else. So the
flag has one pass, not two, and stayed parked.

When it does not apply: a desert-toll flag asked for the same credit. Tolls are not shop lines,
and the credit worked out by hand was 35.18 points, over the cap of 20. No credit. Another test
passed only if a house purchase was taken out of the ON world. That was refused. The short
form: if it only passes when you subtract something, it has not passed.

### Rule 4: reader tests

Write down how the result will be read before the worlds start. That means the bound, the
counts that prove the feature fired, the run length, and what a fail leads to. The written
rule beats the checking script. A fail on M1 or on a fire count is never outvoted by a reason
found afterwards.

Example: before the third and last run of a cooking flag we wrote: the printed gap must be
between -4.55 and +4.00, or it fails even if the script prints PASS, and any fail shelves the
flag. The run came back at -8.45. Shelved.
Example: a bird-nest feature missed its fire count in one run of three. We did not relax the
count. We registered a six-hour run with the same count and wrote down the chance of a clean
miss, about 13%, before starting it.

## See also

* [runecrafting-altar-loop.md](runecrafting-altar-loop.md): a pass that took the two-run mean (one run in the grey band, one clean).
* [alchemy-at-scale.md](alchemy-at-scale.md): two passes with swapped worlds.
* [item-chains.md](item-chains.md): a fix that did its job but failed the coin check.
