# Poor bots casting magic, under a spending cap

## The idea

Superheat and enchanting train Magic, but each cast loses a little money. The old rules kept a
1,000 coin floor and wanted five casts at a time, so only well-off bots ever cast. Most bots are
poor. `-Dbots.magic.poorCast` (in `W190PoorCast`) lowers the floor to 300 coins and allows a
batch as small as two casts.

## What we found

It works, and it costs more than first measured.

* With the flag on, about a third of the bots cast in three hours, against almost none without.
* Every superheat was a loss-making cast: silver ore into a silver bar, about 230 coins of inputs
  for a bar worth about 90. That is roughly 140 coins lost per cast for 53 Magic experience.
* The existing loss budget (3,000 coins an hour for all bots together, 1,500 for one bot) was
  used to the limit in every hour. One bot lost 1,390 coins in an hour from a 1,500 purse.
* Our first reading under-counted the cost, because it read the last hourly line instead of
  adding up the casts. The real figure was about 11 percent of the bots' coins in three hours.
* Enchanting is not counted in that budget at all. Its amulets came from stock that pays nobody.

## Why it is not done

At the default caps it spends too much. 3,000 coins an hour is 72,000 a day, and on a world
whose bots hold a few hundred thousand coins in total that reaches the coin floor in about a day.

The answer needs no new code, only three settings next to the flag:

    -Dbots.magic.poorCast=true
    -Dbots.magic.superheat.budget.gpHour=600
    -Dbots.magic.superheat.budget.botGpHour=400
    -Dbots.magic.enchant.perHour=1

400 a bot is two casts, the smallest batch the feature allows. 600 for all bots is at most 96
casts a day, about 14,000 coins at worst. Much of that is paid to other bots for ore and runes and
comes back when the bars sell.

With these settings it passed its test. But the safety step before going live refused it,
because its own coin bound did not fit: the bound it was judged against is not one that suits
this kind of change. It stays off. If `bots.magic.poorCast` is in
`deployment/recommended-flags.txt` in your copy, someone has since settled that; check the three
caps are there too.

## What to try next

* Find a coin bound that fits this kind of change, and the data to back it. Then decide whether
  to redesign the feature or park it.
* When you re-run, put the three caps in *both* worlds and the flag in one.
* Do one run with every bot seeded to 7,000 coins. Seeded to 1,500, two identical worlds differ
  too much for the coin gap to mean anything ([how-we-test.md](how-we-test.md)).
* Later: let superheat use runes the bot already holds, and pick the recipe that loses least.
  That would cut the cost per cast. A fire staff already saves about 28 coins a cast.

## How you would know it works

ON shows loss-budget casts in at least three runs, OFF shows none. No hourly line goes over 600.
No bot loses more than 400 in an hour. The summed loss over three hours stays under 2,400 coins.
Afterwards, on a long-running world, turn the flag off if the coin total reads under the floor
twice in a row while the budget is being spent.
