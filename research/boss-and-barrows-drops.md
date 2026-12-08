# Boss and Barrows drops: think before touching

## The idea

About 150 items come only from bosses (God Wars, spirit shields, about 100 items) and from
Barrows (48). They are among the best-known items in the game, and none of them exist in the
bot economy. It is tempting to add them.

## What we found

We did not build any of this. We looked at what it would do to the money and stopped.

* **Scale.** All the bots in a world of about a hundred hold a few hundred thousand coins
  between them. A typical bot has one or two thousand. One spirit shield is worth more than all
  of that put together.
* **Nobody can buy it.** An item no bot can afford sits on the market for ever, or the price
  system drags it down until it is worth nothing. Either way the price means little.
* **If something does pay for it, coins appear.** The economy rule is that coins come only from
  selling something. If stale boss drops are bought up by the clerk fund or alched, that is a
  large new source of coins, and the alarms are tuned for a world without one.
* **Barrows is a minigame.** It needs its own behaviour (tunnels, brothers, prayer switching)
  and about 70 Attack and Defence. It is a project, not a flag.
* **Deaths.** Bots are meant to avoid deaths they can see coming. Boss fights are mostly
  deaths you can see coming.

A related group is ordinary monster drops from areas bots do not visit, about 150 items. A
first batch (`-Dbots.hunt.d3Batch1`) was built. Its test failed on a check that turned out to be
badly designed, and it was not redone.

## Why it is not done

On purpose. The risk to the money supply is high and the gain is mostly cosmetic. Human players
on your server can still go and get these items themselves.

## What to try next

If you want this anyway, settle these on paper before writing code:

1. **Where do the coins to buy a 500,000 coin item come from?** If the answer is "nowhere", the
   item is decoration. That may be fine, but decide it.
2. **What stops it being turned into coins?** Keep it out of alchemy and out of the clerk fund,
   or cap it very hard.
3. **How many per week?** Put a world-wide limit on drops, far below the real drop rate. A
   hundred bots killing a boss around the clock is nothing like a 2009 world.
4. **Who is it for?** If it is so players see a godsword in the bank now and then, a handful of
   high-tier bots carrying one would be simpler and safer than a working boss economy.

Start with the smallest piece, such as one mid-level boss with ordinary drops. Run it for a week
on a test world with the coin alarm on before going further.

## How you would know it works

The world's coin total over a week looks the same with and without it. No single item holds
more value than a large share of all bot coins. Bot deaths do not rise. And someone actually
notices the items. If nobody does, it was not worth the risk.
