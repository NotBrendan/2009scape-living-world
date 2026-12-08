# Open items: where the item tests ended

This page is the final state of the item work. Testing on our side has stopped. It ranks the
item groups that are still open, says what was shelved and why, and lists what went live. Each
part ends with an open question for anyone who continues. The drop-keep, shop-input and
tree-seat groups are ranked elsewhere and are left out here on purpose.

## How the rank was made

One number: new item names that can reach the live market per test pass (one paired soak, flag
on against flag off, same seed). Two passes for three items scores 1.5. A group behind a skill
level the live bots lack scores 0 until a read of live levels says otherwise.

## The stop rule (same for every group)

- 2-PASS rule: a switch ships after two passing pairs, not one.
- Coin gate: the coin-drop gap between the arms must stay within 4.55 points in absolute value
  (measured from the noise between identical test worlds). It is two-sided. An ON world that
  keeps too many coins fails just like one that loses too many.
- A third pass is allowed only if it was written down before the second pass was read.
- Any FAIL on the last pass shelves the switch. No fourth pass, no re-judging with new gates.

## Open items, ranked

| # | Group | New items | Counted passes | Final state | Open step |
|---|---|---|---|---|---|
| 1 | Low gem bolt tips (`tips.low`) | 7 | 0 | first test failed the coin gate; read as world noise | a fresh two-pass series on quieter worlds, worlds swapped between passes |
| 2 | Glass C2 | 3 | 0 | not runnable as built | move the glass code onto the current release, then build a new test pair |
| 3 | Herblore H2 rows + cleanOwn | 3 potions + clean herbs | 1 each | code in the live build, switch off; bots are under the level | read live Herblore levels first; no test needed for that |
| 4 | D'hide | up to 33 | 0 | not read | read the live count |
| 5 | Level-gated sets | about 296 on the list | none useful | switches on, levels missing | re-measure live levels; no switch fixes it |
| 6 | Poisoned ammo | 10 rows | none | PARKED | nothing; see reopen evidence |

### 1. Low gem bolt tips

Jade, pearl, topaz and sapphire tips plus pearl, topaz and sapphire bolts. A split sub-flag
exists, so the diamond and dragon tips that made dead stock are never bought. The rows take no
shop input, so no coin leaves the game.

The first test ran and failed the coin gate. The switch fired well: about 1,110 low-tier units
over all 7 rows. But the ON world kept more coins than the OFF world, by about 8 points against
the bound of 4.55. We read that as world noise, not as the lever. The OFF side ran on the
heaviest-spending world of the set, with about 23% more combat. And the lever only moves coins
between bots inside the fleet. It has no sink and no faucet, so it has no way to make a fleet
richer. A fail is still a fail: the switch holds 0 counted passes.

Open question: does the gap go away on quieter worlds? Run a fresh two-pass series, with the
worlds swapped between the passes. Stop: rule above, plus zero high-gem units in both arms.
Details are in [bolt-tips-low-tier.md](bolt-tips-low-tier.md). This is still the first item to
pick up.

### 2. Glass C2

Beer glass, candle lantern, oil lamp from molten glass. The glass code exists but sits on an
old base, so it is not runnable as built. No test pair was ever launched. Per `glass-chain.md`
the first step is to move the code onto the current release, run the unit suite with the flag
off and on, and build a new test pair from the current driver template. Two 360-minute passes.
Molten glass still has an unknown price base (`price-table-one-coin-items.md`), so read the
coin gap with care. Stop: rule above; it rides its own build, not a shared one.

### 3. Herblore H2 rows + cleanOwn

Restore, energy and defence potions (Herblore 22, 26, 30) and cleaning of own herbs (guam at 3,
up to kwuarm at 54). Code is in the live build (switch off) with one PASS each, plus a combined build of the two.
Live bots were under Herblore 3, so both are still inert. The first step is a read, not a
pass: take a journal window 3-4 days after the level floor ships. Only if bots stand at the row
levels, run one more pass each. If the read shows levels at 22 or above this group moves to
second place. Stop: rule above; an inert pass is not a PASS.

The read is ruled, with numbers. Count bots, not log lines. The base is every herb bot named in
any herb log line in the window, and a bot with no level logged counts as below the level (only
bots that start a run log a level, so this keeps the share a floor, not a flattering guess).
Fewer than 20 bots in the base is not a read: widen the window.

- Extra potion rows: level 22. Go at 25% or more of the base and at least 5 bots at 22 or above.
- Clean own herbs: level 20 (guam at 3 is true for nearly every bot, so it tells you nothing).
  Go at 25% or more of the base and at least 5 bots at 20 or above.
- Under 10% for a switch: park it. No pass.
- From 10% up to 25%: wait 3 more days and read once more. Still under 25% means park. There is
  no third read.
- First check that the level floor worked: 70% or more of the base at Herblore 3 or above. If
  not, fix the floor first and run no pass.

A go buys exactly one more pass per switch, judged by the usual rule in
[how-we-test.md](how-we-test.md) (gap of 4.55 or more). With the pass already held that makes
two and the switch may ship. If the new pass fails, the switch is parked at one each: no third
pass was planned ahead, and a third pass decided after seeing a result does not count.

### 4. D'hide

The keep switch is live; green hide has a cause tied to one area, not to the switch. Read the
live count of hides and bodies first. No pair until the area cause is named. The leather stock
floor was a separate test and is covered below.

### 5. Level-gated sets

Amulets, chinchompas, magic gear, summoning items. The switches are on; the bots lack the levels
(Crafting 24+, Hunter 63, Magic, Summoning). A pass gains nothing; re-measure levels first.

### 6. Poisoned ammo (PARKED)

Stays parked. To reopen, all of: a live
scale source; poisoned priced above plain; a buyer or user; a herbalist at Herblore 60.

## Tested and shelved

### Base price repair

The first set of price repairs fixes items stuck at 1 coin in the price table (see
`price-table-one-coin-items.md`). It ran three passes. The last one failed one hard gate: an
hourly coin-drain alarm fired on the ON side only. Coin totals ended equal, with a gap of
-0.29.

The alarm hour was a step in the coin total, caused by a player logging out. The step happened
in both arms. The OFF side's hourly window happened to straddle it, so no alarm fired there.
That reads like chance. But over the three passes the alarm fired on the ON side twice and on
the OFF side never. That is too few runs to call it the lever, and too few to call it noise.
By the stop rule the switch is shelved.

Reopen it only with all four:

- (A) The same alarm fires in 2 or more of 10 runs with the switch off. That would make it a
  fleet habit, not the lever.
- (B) Repair spending is under 10% of the coin fall in the alarm hours.
- (C) A recount of price drift still flags 15 or more of the 20 base items.
- (D) A new two-pass series, with its alarm rule written before it runs.

The bone-price add-on held two passes. It only acts when the first set is on, so it is blocked
with it.

### Leather stock floor

The floor was meant to keep leather on the market for crafters. Two values were tried, 100 and
then 45. Both failed the no-harm gate in the same way: the floor protected the stock by
refusing purchases. At 45 it refused 81 buys. Crafters made 4 sewing runs, against 11 without
the floor. Stock ended at 50 against 24. So the floor starves the crafters it was meant to
help. Coins were not harmed; the ON side kept more. Both values are parked.

Open question: a different design, not a third number. One idea is a floor that lets crafters
buy for their own sewing and blocks only resale and export. The shelf cap was never reached in
either test, so it is untested.

### Earlier shelves

`a1.p1b` and `a1.p3` stay shelved; nothing here reruns them.

## What went live

- **Cook working capital.** Loans from rich artisans to broke cooks passed two tests and are
  live. In the first hour both cooks borrowed and cooked. Whether they repay is still open.
  See [cook-working-capital.md](cook-working-capital.md).
- **Craft artisan rows.** Live, on their own switch. They stayed on through an overnight coin
  rule with no flag-off. They fire only while the crafters hold coins: 7 batches in the first
  evening, then quiet. Open question: what refills a crafter's purse.
- **Herb artisan rows.** Live, on their own switch, and through the same overnight rule. They
  never fire live, because the market never holds their inputs. Restore potion, garlic, super
  restore and blue dragon scale stood at 0 for two days. In the test they fired only because
  the test seeded those inputs. Open question: a live source for the inputs.

## Live but silent

Several live item switches showed zero activity in about 43 hours of logs: amulet crafting and
its fix, low-level amulets, sinew stringing, arrow fletching, and two kit-buying switches. A
switch that never fires tells you nothing, good or bad. The next step is to read each one's
skip counters to find what blocks it. Levels, purses and missing inputs are the usual three.
