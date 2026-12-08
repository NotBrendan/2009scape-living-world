# The glass chain: molten glass to blown goods

Status: built, unit-tested on its own class, never soak-tested. Nothing here is live.

## What the chain is

1. An artisan buys bucket of sand and soda ash from shops (the "shop inputs" switch, already live,
   capped at 5,000 gp and 40 buys per hour for the fleet, 500 gp and 10 buys per bot).
2. The artisan turns them into molten glass and puts it on the Exchange shelf.
3. With `-Dbots.craft.glass=true`, bots under Crafting 24 buy molten glass from that shelf, blow it at
   a bank with the engine's own glassblowing action (beer glass, candle lantern, oil lamp, by level),
   put the products back on the shelf and scrap what the shelf does not need. A batch is 13 at most.

The aim is Crafting 5 to 10 in about four runs, on an item root that had no user before.

## Why it is a money lever

Bots pay coins for xp. Two flows matter: the glass price (a transfer from the bot to the artisan, so
coins stay in the world) and the glassblowing pipe (a shop buy, the only true coin sink). Because it
moves purses, it is tested and shipped apart from every other money switch.

## Verdict on the first prepared test pair: rebuild it

A first pair of test worlds was prepared and never launched. Keep its ideas, not its setup.

- Base drift. The glass code sits on an older build than the one now live, and later builds were
  planned on top. The glass code and a later herb change both edit the same crafting class; the
  merge is clean on paper but was never compiled or unit-tested together. A pass on the old base
  would test code that will not ship.
- Units. The last full-suite run on the second build was 121 of 122, the one failure in the glass
  test itself. The fixed build reports 48 of 48 for the glass test, but the full suite on it was
  never re-run.
- Judge rules out of date. The coin rule is current (the money-lever rule, bound 4.55 points from
  the noise-bound measurement, a purse dropout gives HOLD-RERUN, not FAIL). Missing:
  - no check on new kinds of paid transaction, so new `[Paid]` kinds and the capped-base allowance
    are not judged; the lever's own kinds (pipe buy, glass buy) are not declared;
  - both arms use one fixed roster seed, and nothing varies it per pass;
  - no pass number, no swapped-worlds check, no rule for combining two passes;
  - the world pick takes any free pair, so a heavy-spending test world can land in an arm.
- The shelf-stock check is a proxy (first hour against last hour on the ON arm only). Keep it
  labelled as such; do not present it as an ON-against-OFF check.

Kept as they are: the fire checks, OFF-arm-clean, the Crafting gain rule, one run per real
hour, the shop-input caps, and "no exceptions and no purse moved by the sink".

## The replacement pair

Build: the glass code rebased onto the newest live build, full unit suite green with the flag off
and on. Driver: copied from the current driver template, not from the old setup.
Both arms: live flags, shop inputs on, no fast-trader clock (the caps are per real hour).
ON adds only `-Dbots.craft.glass=true`. The dry diff must show exactly that one flag.

Pass rules, written down before launch:

| | Pass 1 | Pass 2 |
|---|---|---|
| Length | 360 min | 360 min |
| Worlds | one free pair, never the heavy-spending world | same pair, arms swapped |
| Roster seed | seed A, same in both arms | seed B, same in both arms |
| Coin gap | within +/- 4.55 points after the money rule | same |
| Paid kinds | only declared glass kinds new; capped base allowed | same |

- Validity first: at least 80 percent shared roster, three or more ON hour lines, flag line present.
- NO-FIRE is not a pass. A pass with no blown glass is rerun once, after reading why.
- Stop rule: PASS + PASS = cleared. Any FAIL on the shop-input caps or the no-exceptions rule =
  stop, no second pass. One PASS and one coin-only HOLD from a purse dropout = one third pass, and
  only because this page registers it now. No fourth pass. Two coin FAILs = rejected, back to design.

## Which build it rides

It rides its own build: the rebased glass code on the newest live build and nothing else, shipped
flag-off. A rollback of that build is then only a glass rollback.

Money bundle: the switch flips alone, on its own restart, after the code has been live flag-off
through one steady restart. No other money switch flips in the same restart, and the first live day
is read for the pipe spend and the shelf stock before anything else touching purses is flipped.

## Open questions

- Will the molten-glass shelf hold stock at the capped input rate? The design flagged an empty shelf.
