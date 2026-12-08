# Artisan market listing: a switch that changes nothing

## The idea

Sixteen items had a recipe and stocked inputs, yet never reached 20 on the shelf. The suspect
was a rule in `Artisans`: an item the market does not treat as "active" is capped at a target of
10. `-Dbots.artisan.marketActive` lifts that cap for the sixteen.

## What we found

The test showed no difference at all. Units listed on the Exchange were 173 in the ON world and
173 in the OFF world.

So we worked out the rule by hand for each of the sixteen, using two days of hourly stock
readings:

* Fourteen are already active with the flag off. Seven are shop gear, four are inputs to another
  recipe, and three are food. The checks for those run before the cap is ever reached. The first
  survey had missed that.
* The flag does lift the other two: an unfinished Rogue's purse potion and broad-tipped bolts.
  Neither can be made, because their own inputs (Rogue's purse, and unfinished broad bolt tips)
  had zero stock in every reading.
* The cap was the limit for none of the sixteen. Across all of them the highest stock ever seen
  was 6.

The real reason these items stay low is elsewhere: thin input supply, or artisans short of
coins.

## Why it is not done

It is done, in the sense that it is closed. We left the flag off and the code in place.

## What to try next

* Do not test this again as it stands. You will get the same 173 against 173.
* It reopens only if Rogue's purse (item 1534) or unfinished broad bolt tips (item 13279) ever
  show stock above zero. Then the two lifted items could be made, and the cap would matter.
* If you want those two on the shelf, work on their inputs. Rogue's purse is a herb that needs
  a gatherer. Broad bolt tips come from Slayer masters.
* For the other fourteen, look at artisan money. `-Dartisans.capital` lets artisans lend to each
  other, and many recipes came back once the artisan could afford inputs
  ([items-missing-from-market.md](items-missing-from-market.md)).
* Cleaning up is fair too: remove the flag and its check. It is off by default, so removal
  changes no behaviour.

## How you would know it works

For the reopened case: stock of the two lifted items rises above 10 in the ON world and stays at
or under 10 in the OFF world. If both worlds show the same, the cap is still not the limit.
