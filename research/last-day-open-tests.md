# Open tests from the last day

These are the A/B tests that finished on the last working day without a clean pass. Each one is
open. Each row gives the result, why it came out that way, and what you could do next. How the
tests work (two worlds, one flag apart, three hours) is in [how-we-test.md](how-we-test.md).

## Start here: fix the coin counter first

Two of the money results below are suspect, and the cause is the coin counter, not the switch.

The coin check adds up every bot's coins every ten minutes. When one rich bot (about 90,000
coins) goes quiet mid-play with no logout line, the counter drops it from the total. The world
total then falls by 87,000 to 98,000 coins in a single ten-minute step. No coins were spent, and
the bot count goes down by one at the same moment. In one test this landed in the ON world and
made the switch look expensive. In another it landed in the OFF world and made the switch look
cheap. Either way it swamps a real result.

The fix is a counter that keeps a bot's last known purse when it drops out of the roster, and
names it in the log (`-Dcoinwatch.roster3`). It is built on the code meant for the next release,
but it was not on any test build before the pause.

The order for anyone continuing:

1. Get the roster counter into your test build and turn it on in BOTH worlds.
2. Rerun tests 1 and 2 below with it on.
3. Before you believe any money gap, look for a one-step drop where the bot count goes down by one.

## The open tests

| # | Switch | Result | Why | What to do next |
| --- | --- | --- | --- | --- |
| 1 | `artisans.chainKeep` | FAIL, but suspect | It fires: the ON world made 24 crossbow strings, the OFF world none. The money gap was +11.1 points against the switch, and most of it is the coin counter dropout above. | Rerun with the roster counter on in both worlds. Background: [item-chains.md](item-chains.md). |
| 2 | `artisans.shopInputs.d4b` | Inconclusive, needs an A/A run | It fires: 10 buys and 170 products made. The money gap was -16.5 points, again mostly the same dropout, this time in the OFF world. It has one earlier pass, so it needs one clean pass more. | Same fix: rerun with the counter on. If you are unsure of the noise, run both worlds with the switch off (an A/A run) first. |
| 3 | `bots.kit.worldStock` | FAIL | Amulet buys did not rise (ON 1, OFF 1), and the spend on world lots did not show the lever doing its job. | Rethink the premise before another test: check that bots actually lack the amulet and would buy it. |
| 4 | `bots.ranged.melee.every` | FAIL, second time; parked | The fire margin was too small (7 ranged trips in the ON world against 16 in the OFF world), and the coin gap sat inside the noise. | Redesign it or drop it. Background on ranged: [ranged-ammo-ladder.md](ranged-ammo-ladder.md). |
| 5 | `bots.slayer.fix9b` | FAIL, partly useful | Route failures fell from 705 to 40, but the test scenario still ends with the bot stuck at the pass, and crossings were not kept. | Keep the routing half. Rework how the bot handles the pass, then retest. Background: [slayer-ladder-and-master-floor.md](slayer-ladder-and-master-floor.md). |
| 6 | `bots.con.plankSupply` | One pass, one fail | It fires. The first test passed. The second failed on one count only: the ON world built 3 times and the OFF world 4, with coins inside the noise. | Not a redesign: set a floor on that build count (so 3 against 4 is not read as a loss), or run longer, then test again. Background: [planks-and-construction.md](planks-and-construction.md). |
| 7 | `bots.jobs.dropNoRoute` | 2 safety passes, 0 fires | Neither test world had an unreachable job spot, so the switch never acted. One run also raised a coin alarm in the ON world only, and the safety step refused it for that. | Explain that alarm first. Then build a test world that has unreachable spots, so the switch can fire. |

## Two that did pass twice

These are not open tests, but they are close to done and nobody shipped them:

- `bots.fight.fullTrip` (the food-aware design) passed twice. It needs a small log-search fix
  before it goes live. See [full-trip-fighting.md](full-trip-fighting.md).
- `artisans.sinewString.fix1` passed twice. It has to be moved onto the current code and
  registered as a switch. See [item-chains.md](item-chains.md).
