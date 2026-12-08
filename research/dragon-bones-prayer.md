# Dragon bones and the Prayer purse

## The idea

Bots train Prayer by burying what they loot, which is slow. Players bought bones. A bot with
spare coins should buy better bones from other bots' stock, up to dragon bones, in an amount
that fits its purse. `-Dbots.prayer.dragonPurse` (in `W179DragonPurse`) adds that purse-sized
rung on top of the existing Prayer buying, with a cap of 6,000 coins an hour for all bots.

The coins go to the bots who sold the bones, so this moves money between bots. It does not
remove it from the world.

## What we found

* The first test was inconclusive. The bots were started on 3,000 coins each and we had no
  measurement of normal noise at that purse, so the coin gap could not be read.
* The second test failed the coin check with the ON world *richer* by more than the noise
  bound. The feature itself had spent 287 coins in three hours and has no way to earn any. So
  the gap was noise or something unrelated, but a fail is a fail and we did not argue it away.
* The real blocker is elsewhere: bones are priced at 1 coin in the base price table. Any check
  on what a bot pays for bones is meaningless until that is fixed.
* A later test at real bone prices (bones priced properly in both worlds) passed. With the
  change, bots ran the dragon-bone rung 14 times against 0 without. Prayer experience was about
  9,068 against 1,076. Every bot kept a coin reserve; the lowest purse after a buy was about
  2,800. That is one pass.

## Why it is not done

It has one pass, at real bone prices, and needs a second confirming test. The bone price fix
([price-table-one-coin-items.md](price-table-one-coin-items.md)) must be live first, because
without it the feature is not money-safe and a test cannot tell us much.

## What to try next

1. Get the bone prices live first.
2. Run the pair with both price-repair flags on in *both* worlds, and `dragonPurse` as the only
   difference.
3. Seed every bot with 7,000 coins. That is a purse we have a noise measurement for, and it is
   enough for a bot to buy bones at all.
4. Two small things to tidy in the code: a buy made right at the turn of the hour can slip past
   the hourly count, and the "capped" counter counts checks, not refused buys.

## How you would know it works

ON shows bone buys by the new rung, each within the bot's purse rule, and the hourly total never
passes the cap. Prayer experience per bot is higher in ON. The coin gap is inside the noise in
both directions. Since the coins only change hands, a large gap either way means something else
is going on. Find it before you trust the result.
