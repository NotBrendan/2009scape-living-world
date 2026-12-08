# Runecrafting: the altar loop that never starts

## The idea

A rune-making artisan should buy essence, walk to an altar, craft, and sell the runes. That is
the base loop, `-Dartisans.altarLoop`, and by default it uses the earth altar.
`-Dartisans.altarLoop2` adds a second altar (body) on top of it. `-Dbots.rc.runs` lets ordinary
bots do rune runs.

## Fix list (start here)

1. The earth altar trip stalls: with earth runes drained, all 6 of 6 trips stalled and crafted
   nothing at the altar, while the body route worked. Find where the earth walk stops.
2. The rune maker never plans a batch: `Artisans.choose` skips a rune whenever Exchange stock is
   at or over its target, and trader stashes keep it over target.

Fix 1 before 2: fixing 2 alone only sends the artisan on a trip that stalls. Details below.

## What we found

There are two faults, one behind the other.

**Fault 1: the rune maker never plans a batch.** In a normal three-hour world it printed two log
lines, opening shop and coming back, and bought no essence at all. The reason is in
`Artisans.choose`. A recipe is skipped when Exchange stock of the product is at or over its
target. Earth and body runes are cheap, so their target is small (150 or less). Trader bots keep
stashing runes on the Exchange, about 200 earth runes an hour, and stock sat near 500. No rune
was ever "needed", so there was no plan and the artisan idled for good.

It was not the level (the rune artisan starts at 65), not essence (plenty on the market), and
not the talisman or the route (never reached).

**Fault 2: when a batch is planned, the earth trip stalls.** We built a test setting that drains
earth and body runes to zero. Then the artisan did plan earth batches. In the world with only
the base loop it started 6 altar trips. All 6 stalled, fell back to the workshop, and the route
was parked 3 times. It crafted 0 runes at the altar and 1,838 at the workshop. In the other
world the second altar worked: 252 body runes in 9 crafts. So the body route walks and the
earth route does not.

Orbs (`-Dartisans.a1.orbs`, charging orbs for battlestaffs) failed two of three tests on real
grounds. Leave them.

## Why it is not done

Both faults are now understood and both fixes passed their world tests (see Status). What is
missing is the base loop itself: it has to be switched on in a live world, with the walk fix
given its second test first. Runecrafting is one of the skills furthest from where a real
player's would be.

## Status: both fixes built and tested in worlds, not shipped

Fault 2 (the walk) was found offline, without running a world. The artisan is sent to a point a
tile or two short of each step of its route. Near the earth ruins that point is blocked, so the
artisan stands still until the stall timer gives up. The fix walks to the route step itself. It
sits behind its own setting, `-Dartisans.altarLoop.walkFix`, which is off by default.

Fault 1 (no batch) got a floor: once a day the artisan plans one batch of the loop rune even when
Exchange stock is over target, up to a stock ceiling. That is option (a) below, behind its own
setting, `-Dartisans.altarLoop.floor`, also off by default.

Both were then tested in pairs of worlds, with earth runes drained so a batch is needed:

* The walk fix passed. With it, the artisan made 27 loops and crafted 752 earth runes at the
  altar with no stalls. Without it, 4 loops, 0 runes crafted, and all 4 trips stalled at the
  ruins. Coins stayed inside the noise.
* The floor, tested on top of the walk fix, passed on two tests with the worlds swapped. Both
  times it planned its daily batch and earth runes were crafted at the altar; without it, none.
  The first test lost a little more coin in the ON world than our money rule likes, inside the
  wider bound but above the drain guard. The second came out slightly the other way. The two
  together average well inside the guard.

Neither shipped. The base loop itself is not turned on in the live world, so there was nothing
for these fixes to repair yet, and the walk fix has only one passing test where we ask for two.
A second walk-fix test was prepared and never run.

## What to try next

If your copy has the two fixes, run the walk fix's second test, then turn the base loop on
with both fixes. If it does not, the steps below are how we found and fixed the faults.

1. Fault 2 first, since it is plain breakage. Turn on `-Dartisans.altarLoop` in one world and
   get earth rune stock under target (buy the runes out, or drain them in a test setup).
2. Read the hourly `[RC]` line from `RcRun.line`: loops, crafted, stalls, fallbacks, parks,
   noKey. Stalls equal to loops means the walk fails. noKey above zero means the talisman.
3. Add one log line where `RcRun.tick` declares a stall (`RcRun.stalled`, `RcRun.noteStall`):
   the leg, the artisan's tile and the target tile. Compare against `RcRun.findAltar` and the
   route table (`RcRun.ROUTES`) for earth. Likely causes: a wrong ruin or altar tile, a blocked
   path from the artisan's stand, or a stall limit too short for that walk. The body route is
   your working example.
4. Then fault 1. Do not just raise the target. Options: (a) give the altar-loop rune a floor of
   one batch a day whatever the stock; (b) count only stock the artisans supplied, not trader
   stashes; (c) point the loop at a rune whose stock really is short, with
   `-Dartisans.altarLoop.altars`. Option (c) needs no code and is the quickest check.
5. Put each fix behind its own flag and test the base loop alone before the second altar.

## How you would know it works

In a three-hour world with only `-Dartisans.altarLoop` on, the `[RC]` line shows loops above
zero, crafted above zero, and stalls well under loops. Runes crafted at the altar appear in
market stock and the artisan's coins hold steady. Only after that is a second-altar test
meaningful. Its pass is runes crafted at both altars.

## See also

* [alchemy-at-scale.md](alchemy-at-scale.md): another fix that passed its tests and still did not ship.
* [item-chains.md](item-chains.md): the crossbow-string chain, stopped by a similar stock rule.
* [how-we-test.md](how-we-test.md): the two-pass rule behind the floor result.
