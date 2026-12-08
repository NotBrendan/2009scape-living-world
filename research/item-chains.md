# Item chains: crossbow string, scale dust and poison

## The idea

Some items are missing only because one input at the root is missing. Fix the root and a whole
branch appears. We found three such chains.

## What we found

**Molten glass** has its own page: [glass-chain.md](glass-chain.md).

**Crossbow string.** Nothing made sinew, so no string and no crossbows. `-Dartisans.sinewString`
and `-Dartisans.ubow` add sinew, string and six unstrung crossbows. Both went into use. A later check
of market stock found none of these items on sale yet, so either the makers are short of money
or the inputs are thin. That check is worth repeating.

We found why. The artisan keeps a reserve of every input before it plans a batch, and sinew is
an input to string, so the string maker never had enough sinew to start. A switch that exempts
chain inputs from that reserve, `-Dartisans.chainKeep`, was built and tested. It worked for
items: the ON world made 24 crossbow strings and the OFF world made none. But the ON world ended
much poorer, and one coin alarm fired, so the test failed and the switch stays off. Our reading
of the log is that almost all of the loss is one rich bot dropping out of the coin count in a
single ten-minute step, not money spent on strings. A rerun with a log line that names any bot
leaving the count would settle it.

A smaller fix for the same chain, `-Dartisans.sinewString.fix1`, passed two tests. It targets
the same sinew shortage at the string maker (sinew made: 3 in the ON world, 0 in the OFF world,
both times), and its log prints a line each time it shrinks the sinew held back. Read its code
before relying on that description. It is built on an older code base and is not yet registered as a
switch, so it needs to be moved onto the current code and registered before it can ship.

**Dragon scale dust and poison.** Blue dragon scale becomes dust, dust becomes weapon poison,
and poison goes on about 180 kinds of ammunition and weapon. Bots fought blue dragons hundreds of
times a week and kept no scales, because loot is filtered to the job's own product list. A flag
to keep the scales, `-Dbots.hunt.prodInject`, was built. Its test was blocked: in our test data no
monster's drop table has a row for the scale (item 243), so there was nothing to keep. Ten poison
recipes also exist behind `-Dartisans.a1.herb.dips`, but with no scale supply every batch loses
coins.

## Why it is not done

Crossbow string is on but unproven on the market, and the fix that lets strings be made failed
its coin test, most likely on a counting gap rather than a real cost. Poison has no
source for its first input.

## What to try next

* **Crossbow string:** on a world that has run for a few days, count market stock of sinew,
  crossbow string and the unstrung crossbows. If it is zero, read the artisan log for why the
  recipe is skipped.
* **Poison:** give the scale a source first. Either add the drop row for blue dragons in the
  drop tables, or use the ground spawns in Taverley dungeon. Then add a profit check so dips are
  made only when the poisoned item sells for more than its inputs. Add six to ten popular rows,
  not all 180.
* **Low gem bolt tips** are a separate small job: [bolt-tips-low-tier.md](bolt-tips-low-tier.md).

## How you would know it works

The root item shows market stock above zero within a day, and the items made from it follow.
The makers' coins do not fall faster than in the OFF world. For poison, no batch is made at a
loss.

## See also

* [runecrafting-altar-loop.md](runecrafting-altar-loop.md): another artisan loop that stalled on stock rules.
* [alchemy-at-scale.md](alchemy-at-scale.md): a fix that passed twice and still waits for release steps.
* [how-we-test.md](how-we-test.md): the two-pass rule and the coin check that failed here.
