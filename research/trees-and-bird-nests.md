# Trees and bird nests

## The idea

Bots should do tree runs for Farming: buy or find a seed, grow the sapling, plant it, come back.
Seeds mostly come from bird nests, which fall while woodcutting. `-Dbots.farming.trees2fire`
(with its `.fix1`) makes the tree run start. Before it, tree runs almost never happened, and a
whole branch of items stood still: tree seeds, saplings, nests, tree produce.

## What we found

With the flag on, tree runs happen. One three-hour test had 55 runs and 42 trees planted,
against almost none without it.

The open question is coins. We ran this four times: one clean pass, one hold, one fail, and one pass
that on a second look sat above our money-drain guard. In that run the ON world lost about 5.5 points more
of its coins than the OFF world.

So we added up every coin the feature can spend. Nests put seeds straight into the finder's
bank: no coins. Seeds move from bank to bank: no coins. The only spending is getting a run ready
(a sapling and tools) and optionally paying a farmer to watch the tree, which no bot did.
In that test the extra farming spend was about 1,100 coins. The gap between the worlds was about
53,000.

Two percent of the gap is the feature spending. The other 98 percent is one of two things:

* **Noise.** Two identical worlds can differ by that much.
* **Time.** 55 tree runs are 55 trips a bot did not spend on a job that pays. Nothing is spent,
  but less is earned.

### The second pass under the money-drain guard

The run above was the second of the earlier passes. Its tested gap was +5.54 points. That is inside the noise
bound for an untouched roster (7.04) but above the stricter line we hold a spending feature to
(4.46), so by the rule in [how-we-test.md](how-we-test.md) it earned exactly one more run, not a
pass. That run's rules were written before launch:

* Same build, same flags, same roster seed, every bot started with Farming 15 and one acorn so
  a nest finder can plant. Three hours. The two worlds swapped against the earlier run.
* ON and OFF differ by `bots.farming.trees2fire` and its `.fix1` only.
* It passes the coin check only if its gap is no more than +3.80 points. That makes the mean of
  the two runs 4.67 or less. Neither run may be above 7.04.
* Bots that drop out of the ON world are not excused: for a money feature they count as its
  effect. There is no third run. Above +3.80 is a fail.

Verdict of this pass: being tested. It was prepared and queued when these pages were written and
had not printed a verdict.

### The cost split

Booked farming spend in that earlier run was about 1,100 coins against a gap of about 53,000: about 2% of
the gap. So even a failed second pass would not show that the feature spends too much. It would
show that tree runs take time from paid work, or that the two worlds drifted.

### A knob that limits tree runs before coins do

Separate from the coin question, we counted why the tree planner says no. `-Dbots.farming.max`
(default 8) caps how many bots in the whole world may hold a farming seat at once. A seat is
held while crops stand, so herb and allotment crops hold one for hours, and tree runs share the
same seats. In one eight-hour read of a long-running world the tree planner skipped 865 times
and started no tree run:

| Reason for the skip | Count | Share |
| --- | --- | --- |
| Fleet cap (all 8 seats taken) | 380 | 44% |
| Patch too far away | 310 | 36% |
| No sapling | 122 | 14% |
| No free slot | 43 | 5% |
| No row | 10 | 1% |

So 44% of tree skips come from the cap and nothing else. Raising `farming.max` from 8 to 12
needs no build. We expect it to turn most of the 104 herb and allotment cap skips into runs (41
runs in that read, perhaps 50 to 60 after) and to let a few tree runs through, not a flood: the
freed bots then meet "too far" and "no sapling". It was not set before the pause.

## Why it is not done

We could not tell noise and time apart before the pause. The swapped second pass was
queued but had not reported. Being tested: if `bots.farming.trees2fire` is in `deployment/recommended-flags.txt` in
your copy, the answer was "noise" and this is done.

## What to try next

* Run it again with the worlds swapped. If the gap follows the flag, it is the time cost. If it
  follows the world, it is noise.
* To measure the time cost directly, compare coins earned from sales per bot between the worlds,
  and the number of paid jobs started.
* If it is the time cost, do not block the feature. Limit it: tree runs per bot per day, or only
  for bots above a purse. Then test again.
* If you want farmers paid to protect trees, treat that as its own money feature.
* Try `-Dbots.farming.max=12` as its own pair, one flag apart. Set it back to 8 if herb and
  allotment runs or harvests fall by more than a fifth, if the coin total drops past your
  floor, or if "freed stale seat" lines climb.
* Saplings are the next wall after the cap. Count "no sapling" skips again once the cap is
  raised before building anything for them.

## How you would know it works

Tree runs and planted trees well above zero in ON. Farming experience up. The coin gap inside
the money-drain guard on two runs with swapped worlds. After a few days, nests, tree seeds and
saplings showing market stock. For the knob: the fleet-cap count in the tree skip tally stops
climbing, tree runs go from zero to a few a day, and herb and allotment runs do not fall.

The open question is still the same one: is the 98% of the gap that the feature did not spend
noise, or the time cost of tree runs?

## Why a short test cannot show the nest lever

A nest is not a random drop. The bird nest comes on every 30th banked log haul in a world
(`NEST_EVERY` 30, set with `-Dbots.farming.trees2fire.nestEvery`). One counter covers all the bots
in that world, and it counts hauls, not logs. So a test that sees fewer than 30 hauls cannot show
the lever at all, however well it works.

The three tests so far show it:

* The earliest had about 30 hauls and got one nest, with almost no run time left.
* The longest had about 90 hauls and got three nests.
* The last had 12 hauls and 0 nests. That was judged a failure, but the lever never had a chance.

Hauls are slow in the first hour (0 to 11) and then run at 6 to 33 an hour. Three hours gives a mean
near 36 hauls with a wide spread, so about one three-hour run in three misses.

The proposed test runs long enough for 30 or more hauls (eight hours, about 96 expected). It reads
the last hourly haul count and the largest count in any nest line, and uses them as a first check:

* Fewer than 30 hauls and no nest: the run is void, not failed. It says nothing about the lever.
* 30 or more hauls and no nest: a real failure. Record why (a full bank, for one).
* Any nest line: the lever works as designed.

If a void run happens, retry with `nestEvery` at 15 and word the verdict as "fires at 15".

## Woodcutting power mode (`bots.wc.power`)

The power mode is meant to have low-level bots cut willows and drop the logs for fast experience.
It has never started in live play. Two gates stop it:

* **The glut gate.** It only switches on when willow logs are in a glut, meaning market stock at 3x
  the target (about 450 to 600 logs). Stock sat at 177 to 226 all window, above the target but far
  below a glut, so the chooser never gives it a power weight.
* **The poor-bot branch.** A bot under 400 coins chooses by the coin value of the item and ignores
  the weight, so a power lift is lost. That branch also skips items in surplus.

A fix is now built, off by default (`-Dbots.wc.power.noGlut`): accept stock at or above target
in place of a glut when the bot is not poor, keep the level cap, and cap power bots at two a world
so the fire line still gets logs. Poor bots are left out on purpose and counted. It has not been
run in a test yet. A test seeds Woodcutting 30 so every bot is under the level cap. The wanted log is "started willow drop"; a first start shows it
works, and power turns itself off once stock falls under target.
