# Cooking: cooks with no coins to buy raw food

## The idea

Artisan cooks buy raw food on the Exchange, cook it, and sell it back. There are 62 cooking rows
in the artisan recipe table. Almost none of them fired, because the cooks were broke.
`-Dartisans.capital` is a small loan between artisans: the richest artisan lends a broke cook
enough for a first batch, and the cook pays it back from sales. No coins are created.

## Where it stands (start here)

1. The code passed two tests and is now on in the live world.
2. The first live hour went as designed. Both cooks borrowed, cooked and listed food.
3. Repayment has still never been seen. Both cooks sit at the debt cap. That is the open
   question on this page.

## What we found

**The cooks have no purse.** On one restart the eleven artisans came back with very uneven
purses. Six held about 17.6 million coins between them. Five held under 5,000. The two cooks had
6 and 15 coins. The check that stops them is in `Artisans.buyInputs`: if the purse is under the
batch cost, the plan is dropped. Six coins buys one raw beef and no fish at all.

**They are not leaking money.** Sale proceeds already go back to the artisan that supplied the
goods (`Ledger.supply`, then the credit in `Ledger.settle`). The cooks simply have no first batch
to sell, so nothing ever comes back.

**Options we weighed.**

- Shrink every batch to fit the purse. Costs nothing, but a cook with 6 coins makes one item per
  trip. It would take weeks to build a float. Kept only as a narrow helper.
- A loan from the richest artisan. Chosen. Coins move from one artisan to another, so the artisan
  pool total is the same before and after.
- Inputs on credit, paid when the food sells. Rejected. Either the gatherer waits unpaid or the
  coins come from nowhere until the debt closes.
- Fund the cook from the clerk budget or a rich ordinary bot. Rejected. The first is a mint. The
  second drops the fleet coin total and looks like a drain.

**The rule that was built** (`W147Capital`, called from `Artisans` just before `buyInputs`):

- Borrower: an artisan in `-Dartisans.capital.trades` (default `COOKING`) that cannot afford its
  plan and holds under 5,000 coins.
- Lender: the richest other artisan, and only if it holds 500,000 or more.
- A loan tops the purse up to 5,000. Caps: 5,000 owed per cook, 10,000 lent per hour, 25,000
  owed in total, 50,000 lent per day. One loan per cook per hour.
- Repay when the purse reaches 10,000, leaving 5,000 behind.
- A cook in debt has its batch cut to fit its purse, so a full load of shark cannot stall it.
- Debts are saved in their own file. If it cannot be read, nothing is lent.

**Test results.** Two test worlds, three hours, one flag apart, both cooks starting at 15 coins
or less. With the flag on: 4 loans, about 10,000 coins lent, and 10 cooking batches (5 baked
potato, 4 shark, 1 anchovies). With it off: 0 loans and 0 batches. Every loan line showed the
pool total unchanged. No coin alarms. Nothing was repaid. A second pass gave the same picture,
with a small dip in the fleet coin measure, inside the allowed band.

**The first hour live.** The two live cooks started with 6 gp and 15 gp. Each got a loan of
about 5,000 gp, which is the per-cook cap. The lender's and the borrower's books balanced on
every loan. The cooks then made 18 batches over 4 recipes (salmon, trout, sinew, lobster) and
put up 16 market listings.

After that both cooks sat at the debt cap with nothing repaid. Further loans are refused. That
is the cap working, not a fault: by design a cook starts to repay only when it holds 10,000 or
more.

One coin-drain alarm fired in that hour. It is the same kind that fired several times in the
night before the switch went live, so it is not a new alarm and did not trip the stop rule
below.

## Why it is not done

The switch is live, but the loop is not closed. A loan is only working capital if it comes
back. No cook has repaid yet, in any test or in the live world. Until one does, we do not know
if the cooks can live on their own sales or if they just spent a one-time gift. The next read
checks whether the cooks repay and keep cooking from their own sales, or stall at the cap.

Three other poor artisans (not cooks) were left out until cooking was proven. They still are.

## What to try next

1. Check `-Dartisans.capital` is in your copy (search for `W147Capital`). Read the purses first:
   the `[Artisans] <name> is back with N gp` lines at boot. If your cooks already hold a few
   thousand coins, this lever has nothing to do.
2. If it is off in your copy, turn the flag on alone in one world. Change nothing else that
   touches coins in the same run.
3. Read `[W147] lent` lines. Each one prints the pool before and after. They must be equal.
4. Count `[Artisans] <cook> bought ... to make ...` lines for the cooks. Expect a handful of
   distinct rows, not 62. Cooks are slow (10 to 15 minutes a batch) and stop when shelves are full.
5. Watch the cooks after they reach the cap. This is the open question. Do they keep cooking
   from sale proceeds? Does a purse climb toward 10,000? Run it for a day or more to see a
   `[W147] repaid` line.
6. If no repay line ever comes, the food is not selling fast enough, or it sells under the cost
   of the raw food. Look at prices and shelf targets before raising any cap. A higher cap only
   makes a bigger debt.
7. Only after a repayment, add other trades to `-Dartisans.capital.trades`, one at a time.

Stop and turn the flag off if a loan line shows the pool changing, if total debt passes 25,000,
if a lender falls under 500,000, or if a new coin alarm appears that was not there before.

## How you would know it works

Each broke cook has one loan line in the first hour. The cooks make at least 6 batches across 2
or more food types, and sell lines follow. The hourly `[W147] hour:` line shows debt at or under
the caps. The fleet coin total stays inside its normal swing. All of that has now been seen
live. The part still missing: over a few days at least one repay line appears, total debt
falls, and the cooks go on cooking with no new loan.
