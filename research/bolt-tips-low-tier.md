# Gem bolt tips: split out a low tier

## The idea

Gem-tipped bolts are a whole family that never reached the market: tips cut from gems, then
bolts made from the tips. The artisan recipe batch `-Dartisans.a1.craft` adds them. The gem
rows sit behind a second switch, `-Dartisans.a1.craft.tips`, because they behaved badly. A
third switch, `-Dartisans.a1.craft.tips.low`, keeps only the cheap gems.

## What we found

With the tips switch off, the batch passed twice and went on the list. Opal tips and opal bolts
come with it and are fine.

With the tips switch on, the artisan also cuts diamond and dragonstone tips. Those sat unsold:
about 140,000 coins of dead stock in one test. Two things cause it:

* Tips sell for less than the gem. One gem makes 12 tips, and the 12 are worth about 0.8 of
  the gem (pearl about 0.6). Every batch loses a little.
* The artisan picks recipes by how empty the shelf is times the item's value, not by profit. A
  dear item with an empty shelf wins. So it spends a diamond, or 6,000 coins of dragonstone,
  on tips nobody buys.

The coins move from one bot to another, so nothing leaves the world. But the maker's money ends
up frozen in stock, and it then makes less of everything else.

**The split was built.** In `W131Craft` the set `TIP_ROWS` used to be all or nothing. It now
has a low tier: jade, pearl, topaz and sapphire tips, and pearl, topaz and sapphire bolts.
That is seven rows. With the low switch on, only those rows are kept. The old switch still
means all rows.

**The first test failed the coin gate.** The low rows fired well: about 1,110 low-tier units
over all seven rows. But the ON world kept more coins than the OFF world. The gap was about 8
points, against a bound of 4.55. The gate is two-sided, so that is a fail.

**We read the fail as world noise.** Two reasons:

* The OFF side ran on the heaviest-spending world of the set. It had about 23% more combat,
  and combat is where bots spend.
* The lever only moves coins between bots inside the fleet. It has no sink and no faucet. It
  has no way to make a fleet richer by 8 points.

That reading is an explanation, not a pass. The switch holds 0 counted passes.

## Why it is not done

The one test it got does not count, and testing on our side has stopped. The code is in place
and off by default. It needs a clean two-pass series, which nobody has run.

## What to try next

1. Check `-Dartisans.a1.craft.tips.low` is in your copy (search `W131Craft` for the name).
2. Check each low row's inputs exist in your world. Pearl tips need oyster pearls, which may be
   scarce. A row with no input is harmless but will not fire.
3. Pick quiet worlds. Before the run, compare how much combat each test world sees. If one
   spends far more than the other, the coin gap will measure the world, not the switch.
4. Run a fresh two-pass series: both worlds with `-Dartisans.a1.craft`, the ON world adding the
   low switch. Swap the worlds between the passes. Write the gates down before the first run.
5. If low tips also pile up, the real fix is wider: a margin check in the recipe choice in
   `Artisans.choose`, so a row whose product sells under its inputs is skipped unless the shelf
   is empty. A guard like that exists for the sinew rows. Copy its shape.

Open question: is the 8-point gap a world effect, as we think, or does the switch change
spending in a way we did not see? The swapped pass answers it. If the gap follows the world,
it is noise. If it follows the switch, it is the lever.

## How you would know it works

The ON world makes low tips and bolts in at least five rows, and no diamond or dragonstone
units in either world. After three hours, count unsold tips and bolts on the Exchange and price
them: the total should be a few thousand coins, not tens of thousands. The fletching artisan's
purse is not lower than in the OFF world. Output of the other artisans holds at 80 percent or
more of the OFF world. The coin gap stays inside the bound in both passes, on both sides.
