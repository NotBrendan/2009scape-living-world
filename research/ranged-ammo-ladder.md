# Ranged ammo ladder

## The idea

Ranged bots shoot whatever arrows they happen to have. A ladder would move them up to the best
arrows their Ranged level allows, buying bows, armour and ammo from the archery shops. To keep it
from draining the economy it is priced per hour: a hard cap of 1,000 coins an hour for the whole
lever.

## What we saw

The lever spends very little. In one soak it fired 17 times across 9 bots and spent
2,165 coins in total. The hourly total peaked at 908 and never touched the cap. It bought no
arrows at all in that run, only bows (4) and armour (8).

The money check is where it went wrong. Two paired tests split: one passed with a coin gap of
about 4.5 points, one failed at about 8 against a bound of about 7. The lever world finished with
less spent in shops than the other world, so the totals disagreed in a way the plain check read
as a loss.

That is the odd part. This lever SAVES coins: rangers who used to buy ammo and kit in the old way
buy less. A save shows up as a coin gap, and the plain check cannot tell a saving from a leak.

## What we tried

We read the gap line by line. The lever world spent about 7,000 more on assorted paid jobs and a
little more on some food shops, and 13,000 less on armour from one shop. Nothing near the roughly
80,000 to 140,000 coin hole. Three bots died with gravestones in the lever world, none in the
other, but they walked back and recovered their kit; the graves cost 540 coins. The lever world
also started about 4 percent richer.

So we wrote a stricter save-side rule: credit a saving only when it is measured. It needs both a
design line naming the old shop purchase the lever removes, and shop-buy lines at those shops in
the off world that the lever world lacks. Shops may not be picked after the fact from wherever
the off world spent more. Two other levers tested under the same rule got no credit, because they
add a buy rather than remove one.

Under that rule the ranged ladder counts as one pass and one fail. It is parked.

## What a test showed

The fresh paired test below is designed and not run. It was judged worth doing at low priority,
since it costs two soaks and no new code.

* Two passes with the worlds swapped, each with a different random seed, so a world difference
  averages out. A pass whose starting coin total differs by more than 2 percent is void.
* New logging in both worlds: a line whenever a bot leaves holding coins (the total counts only
  active bots, so a leaving bot makes coins vanish silently), and readings twice as often.
* Checks: deaths no more than the other world plus 2, unrecovered gravestones no more than plus 1,
  coins carried out by leaving bots no more than 10,000 apart, hourly cap never exceeded.
* Verdict: pass only if both passes clear the save-side money check and all of the above. A
  failed money check with clean side checks parks the lever for good.

## A simpler knob

We also tried a simpler knob: fighters switch to their bow more often, every second trip
instead of every third. The first test was invalid, because the test bots had Ranged level 1.
The second test gave them Ranged 30 and still failed to show anything. Only two or three bots
per world owned a bow at all, and about half the ranged trips left with no arrows, so the knob
had almost nothing to act on (7 ranged trips with it against 16 without, from a few bots).

Next: give the test bots a bow and arrows first, or fold the knob into the ammo-ladder work.

## What is still open

* The fresh pair itself.
* Whether any ammo is bought at all. The lever never bought arrows in the soak we read, so the
  ladder rung may be unreachable at normal purses.
* Per-bot purse lines do not exist, so the largest losers cannot be listed; adding one would
  help every money check, not just this one.
* The same saving shape may hide in other levers that were marked failed. See
  [defence-stance.md](defence-stance.md) for how a two-pass split was handled there.
