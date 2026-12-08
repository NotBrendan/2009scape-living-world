# Plank supply and Construction

## The idea

Construction needs planks, and bots could not get them. The Construction ladder
(`-Dbots.con.ladder`) existed, but its log was full of "no supply" lines, so about 80
Construction items never appeared. `-Dbots.con.plankSupply` (in `W141Plank`) gets planks to the
bots that want to build. It pays out nothing by itself: the plank purchase is still the existing
one at the Exchange, under the existing Construction caps.

## What we found

Supply works. "No supply" lines fell (38 to 14 in one run). But in two tests the ON world lost
about 9 and about 6.5 points more of its coins than the OFF world. The allowed gap was about
4.5 points.

The ladder itself is not what overspends. Its own spending on planks was lower in ON in both
runs (about 12,000 against 16,000, and 17,000 against 19,000). It already has caps in `W46Con`:
4,000 coins a run, a quarter of the purse, 5,000 kept back, and 10,000 coins and 3 runs an hour
for the whole world.

The coins went to the estate agent. In one run house and parlour payments were 18,000 ON
against 12,000 OFF; the other run was worse, about 22,000 more in ON. Those coins leave the
world for good.

There are two house buyers, and this is the part to fix:

* The ladder (`W46Hooks`, prices in `W46Con`) pays 1,000 for a house and 1,000 for a parlour,
  inside its hourly cap.
* An older path (`W13c`, used by `-Dbots.con.hotspot` and the house altar) pays 5,000 for the
  same house, 1,000 for a parlour and 50,000 for a chapel. It is capped only when
  `-Dbots.con.hotspotCap` is on.

In the two ON logs there were 8 house payments of 5,000 and 6 of 1,000. Most of the lost coins
went through the dearer path. We checked the launch flags of both tests afterwards:
`-Dbots.con.hotspot` and `-Dbots.con.ladder` were on in both worlds of both tests, and
`-Dbots.con.hotspotCap` was off in all four. So the 5,000 path ran with no cap at all. Turning
the cap on is the cheapest first retest.

We considered subtracting the house purchases and calling it a pass. We decided against it.
That is moving the goalposts after the run. The coins really are gone.

### The three passes, side by side

The premise came from counting first. Over one day on a long-running world the ladder logged
about 1,300 "no supply" lines against 5 runs. Logs and nails were in stock the whole time. The
wall was the purse: the ladder kept 5,000 coins back, plus 2,000 for a bot with no house, so no
bot under about 8,100 coins ever started a run, and most bots hold less than 5,000. Plank supply
lowers the amount kept back to 2,500, lets a bot walk further to the Exchange (1,500 tiles, not
300) and gives the walk a longer clock. The planks still come from the sawmill, whose fee leaves
the world, so there is no new money path.

Both finished tests were three hours, one flag apart, with the worlds swapped and a new roster
seed for the second.

| | First pass ON / OFF | Second pass ON / OFF |
| --- | --- | --- |
| Verdict (first word of the judge line) | FAIL | FAIL |
| "No supply" lines | 14 / 38 | 21 / 23 |
| Ladder runs | 5 / 5 | 3 / 5 |
| Ladders built | 9 / 7 | 4 / 7 |
| Planks used | 174 / 136 | 96 / 131 |
| Construction experience | 5,020 / 3,927 | 2,769 / 3,775 |
| Ladder spend, coins | 17,038 / 19,436 | 12,144 / 15,696 |
| Houses bought | 2 / 5 | 2 / 3 |
| Coin drop | 29.95% / 21.32% | 25.43% / 19.66% |
| Coin gap, points | +9.22 | +6.47 |

The feature fired in both: long walks happened, and "no supply" was lower in ON. What failed
was different each time.

* The first pass failed on the coin gap only. Ladders, runs and planks were all level or up.
* The second pass got through the coin check under the wider bound for an untouched roster
  (7.04 points), though it is above the money-drain guard. It failed because ladder runs fell
  (3 against 5), ladders built fell (4 against 7), and one new kind of payment showed up in ON
  only: a single 180-coin recovery fee.

So the coin test was confounded in both passes by the uncapped house path, which ran in both
worlds, and the second pass added a result the house path does not explain.

### The third pass

Same build and same pass rules. `-Dbots.con.hotspotCap=true` is in both worlds, so it is not
the flag under test: the only difference is still `-Dbots.con.plankSupply`. With the cap on,
house, parlour and chapel fees from the older path are booked under the ladder's hourly cap and
print a "booked" or "refused" line. New roster seed, worlds swapped again, three hours.

It passed. "No supply" fell (16 in ON against 29 in OFF), ON built more ladders (5 against 4)
on the same runs, and the coin gap was 4.0 points, inside the noise.

### The fourth pass

The fourth pass used the same rules with the cap on in both worlds, a new roster seed, and the
worlds swapped again. It failed on one rule only. The coin gap was 3.1 points, inside the noise.
"No supply" fell (36 against 45), and runs held (3 against 2). But ON built 3 ladders against
4 in OFF. The ladder rule asks ON to build at least as many as OFF, so one build decided it.

With the cap on, the coin problem from the first two passes is gone: both capped passes are
inside the noise. What is left is the ladder count, and at these numbers (3, 4, 5) it is mostly
chance. Four passes have now gone FAIL, FAIL, PASS, FAIL. Only the first two lost coins.

## Why it is not done

With the cap on in both worlds the coin check passes; the ladder count is now the open part. It
needs a ladder rule that suits counts this small (a floor, or a longer run), and the cap
shipped with it as one money change. Construction is a coin sink in the real game
too. The question is how much of a small world's money it may take.

## What to try next

A proposed design:

1. One shared budget for every payment to the estate agent: house, parlour, rooms, chapel. One
   helper that both `W46Hooks` and `W13c` call before paying. Do not put it in the plank code.
2. Size it per day, not per hour: for example 0.5 percent of all bot coins a day. An hourly cap
   of 10,000 allows 240,000 a day, far too much for a small world.
3. One price. Decide whether a house costs 1,000 or 5,000 and use it in both places.
4. A purse floor: a bot buys a house only when it keeps, say, 10,000 coins afterwards.
5. A limit on new houses a day (say 3), so the cost is spread over weeks.
6. Print one hourly line: coins paid to the estate agent this hour and today, and refusals by
   reason. Then run the pair with the cap in both worlds and plank supply in one.

Also unexplained: ON built fewer ladders than OFF in the second pass (4 against 7, on 3 runs
against 5), after building more in the first (9 against 7). Two leads:

* In the second pass the ON world logged 19 "poor" refusals, bots that held the turn but could
  not afford a run even with the lower reserve. Check whether the lower reserve lets poorer bots
  take the turn and then fail, where a richer bot would have built.
* It may be small numbers. Three runs against five is a difference of two. Count runs and builds
  over a third and fourth pass before designing anything.

The capped passes answer the coin half: with the house path capped in both worlds, plank supply
cost nothing outside the noise. The ladder half is still open. Before a fifth pass, decide what
ladder count counts as "no worse" at three to five builds, or run six hours instead of three.

## How you would know it works

The number to measure is coins paid to the estate agent per day, summed from the `[Paid]` lines
for house, parlour and chapel. It stays under the budget in both worlds, and the ON world is
within a few thousand of OFF. "No supply" lines fall and builds rise in ON. The coin gap is
inside the money-drain guard on two runs with swapped worlds. If it only passes when you
subtract something, it has not passed.
