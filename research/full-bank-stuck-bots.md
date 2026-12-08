# Full-bank stuck bots

## The idea

A bot whose bank is full and whose pack is full has nowhere to put anything. It should clear some
junk and carry on.

## What we found

It does not carry on. Every job it starts ends at once with "Bank is full or nothing to deposit."
(the deposit step in `AfkTasks`). The bot picks another job, that ends the same way, and it stays
idle for good. We saw it most after a bot had been buying quest items from shops. In test logs
there were thousands of these lines.

It also spoiled tests. A stuck bot in one world skews that world's counts, and one test of an
unrelated feature failed for exactly that reason.

## Why it is not done

The cause is narrow. The deposit step only banks items the bot gained since the job began. A pack
already full of older leftovers (quest-shop items, mostly) deposits nothing, so every job ends.

A fix was written late: `-Dbots.bank.fullFix`. When a bot hits this state it first banks any pack
item its runner does not need to keep. Only if that frees nothing does it drop a few of its
cheapest stacks, limited to four slots and to items worth 200 coins or less per slot, so it can
never throw away anything that matters. Each rescue writes one log line saying what
it banked, what it dropped and whether the job carried on. Unit tests passed and it rides the
build with the flag off. The side-by-side runs had only just started when these pages were
written: three pairs added together, because one pair rarely has enough stuck bots.

Being tested. If the flag is in `deployment/recommended-flags.txt` in your copy, this is done.

## What to try next

* If the flag exists in your copy, run the test below.
* If it does not, write it. Find the "Bank is full or nothing to deposit" line in `AfkTasks`. At
  that point, pick the lowest-value stacks in the pack (use the price table, and see
  [price-table-one-coin-items.md](price-table-one-coin-items.md) because a 1 coin price would make
  a valuable item look like junk), drop or sell a few, and let the job continue.
* Keep both limits. Without them this becomes a way for bots to destroy value.
* A better long-term fix is to stop the bank filling up: sell bank stock nobody needs. That is a
  larger piece of work.

## How you would know it works

The problem is rare per bot, so one pair of worlds may show only two or three stuck bots. Run
several pairs and add them up. Count the "Bank is full" lines per bot in each world. With the fix
on, no bot should repeat the line more than a few times, and no bot should sit idle for the rest
of the run. Check that the total value dropped is tiny against the bots' coin total.
