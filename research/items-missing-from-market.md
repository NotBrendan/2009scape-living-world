# Items missing from the market: the overall picture

## The idea

Count every tradeable item and ask which ones the bot economy never touches, and why. Then fix
the causes that matter and deliberately ignore the rest.

## What we found

Over a week on a long-running world, 2,707 of 3,326 tradeable items never appeared on the market
and were never used by any bot. Only about 620 item names moved at all.

The main causes:

* **Nothing makes it** (about 1,090). The artisan recipe file stops at 472 rows. About 250 of
  these have an ordinary skill recipe.
* **Bots lack the level** (about 360). See [level-gated-families.md](level-gated-families.md).
* **The source is somewhere bots never go** (about 310).
* **An input further up is itself missing** (about 270). See [item-chains.md](item-chains.md).
* **Needs a quest or unlock** (about 200).
* **Should stay out** (about 460): rares, minigame pieces, leftovers.

A few days later we counted again. 2,595 were still untouched. Code now existed for about a
hundred more, but nearly all of it was switched off or made things only in test worlds.

## Why it is not done

It cannot be "done", and it should not be. Our best guess is that about 1,000 more items could
reasonably move. The other 1,650 or so should stay untouched on purpose. An untouched item is
only a problem if it holds back a skill or blocks a chain.

## What to try next

Worth doing, roughly in order:

* **Recipe rows for common skills:** cooking (dough, pies, cakes, pizza), a few more potions,
  crafting. First batches exist behind `-Dartisans.a1.cook`, `-Dartisans.a1.craft` and
  `-Dartisans.a1.herb`. Add 20 to 30 rows at a time and check the inputs are on the market first.
* **Artisan money.** Many recipes were dead only because the artisan could not afford inputs.
  `-Dartisans.capital` lets artisans lend to each other, which should bring about 60 cooking rows
  back to life. It was being tested. If it is in `deployment/recommended-flags.txt`, it is done.
* **The chains** in [item-chains.md](item-chains.md).
* **D'hide.** Keeping dragonhide is on. Green hide still has a "bots do not go there" cause.

Leave these alone:

* Clue rewards, quest items, Barbarian Assault gear, gear sets, degraded items, burnt food,
  event items, half-made food, 1 and 2 dose potions. Nobody should be making them.
* 4-dose potions. The server makes 3-dose. Only decanting makes 4, and that barely ran in tests.
* Rune equipment and onyx. Runite rocks are in the Wilderness or behind quests. Onyx needs a
  decision about a very expensive shop.
* Brews, gnome food with worms or toads, barbarian mixes. The input chains (hops, barley, yeast)
  do not exist yet.
* Shop goods that are not an input to anything. Buying them only burns coins.
* Boss and Barrows drops. See [boss-and-barrows-drops.md](boss-and-barrows-drops.md).

## How you would know it works

Not by the untouched count going down. Count the items a change was meant to move and check
they have market stock after a few days. Then check the skill behind them is being trained more.
