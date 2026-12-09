# Research: open work, with the homework done

This folder is for anyone who wants to pick up where the project paused. Each page is one topic:
something that was researched, often built, sometimes tested, and not finished. Nothing here is
needed to run the add-ons. It is a to-do list with the homework already done.

You can work through a page by hand or hand it to an AI coding agent. The pages are written so
either can start cold.

## Start here

1. Read [how-we-test.md](how-we-test.md) once. It is the method every page relies on: two test
   worlds, one flag apart, pass rules written before the run.
2. Pick a topic from the table below. The ones near the top help the most bots for the least work.
3. Read "What we found" and "Why it is not done" on that page. That is usually enough to save a day.
4. Do the step in "What to try next", test it, and report back, even if the answer is "it still
   does not work".

Every topic page has the same five sections: the idea, what we found, why it is not done, what to
try next, and how you would know it works.

## What the status means

* **open**: a question or a design. Little or no code yet; a good place to start fresh.
* **partly done**: code exists behind a flag that is off by default. It needs a test, a second
  test, or one named fix before it can be recommended.
* **tested and shelved**: it was tried and set aside, and the page says why. Read it before
  building the same thing again; pick it up if you can remove the reason.

## Topics, where you can help most first

| Page | In one line | Status | Where it stands |
| --- | --- | --- | --- |
| [items-after-the-pause.md](items-after-the-pause.md) | Where the item tests ended: open items ranked by what to test first, what was shelved, what went live | open | final state, open questions |
| [full-bank-stuck-bots.md](full-bank-stuck-bots.md) | A bot with a full bank and a full pack stops working for good | partly done | built, being tested |
| [alchemy-at-scale.md](alchemy-at-scale.md) | High Alchemy never casts; the fix passed two seeded tests but did not ship | partly done | passed, three things before release |
| [poor-bots-casting-magic.md](poor-bots-casting-magic.md) | Let bots with small purses cast, under a spending cap | partly done | passed; refused at the safety step, stays off |
| [price-table-one-coin-items.md](price-table-one-coin-items.md) | 85 items are priced at 1 coin, which blinds every value check | partly done | fix built, being tested |
| [glass-chain.md](glass-chain.md) | Bots blow molten glass to get from Crafting 5 to 10 | partly done | built, needs a six-hour test |
| [slayer-ladder-and-master-floor.md](slayer-ladder-and-master-floor.md) | A master for low-combat bots; gear for higher masters | partly done | ladder passed twice, not shipped (held on the last day); master floor parked |
| [runecrafting-altar-loop.md](runecrafting-altar-loop.md) | The rune maker never plans a batch, and the earth trip stalls | partly done | both fixes passed world tests; the base loop is not on yet |
| [pickpocket-trips.md](pickpocket-trips.md) | Pickpocket trips ended after one pocket; sized to ten under an hourly coin cap | partly done | passed twice, not yet on |
| [defence-stance.md](defence-stance.md) | Balanced bots take the defence stance sooner so Defence catches up with Attack | partly done | passed twice; live for three hours, overshot (Defence share 60%), switched off; larger gap (7-8) or a share cap, then retry |
| [herblore-quest-floor.md](herblore-quest-floor.md) | Bots with the quest done but Herblore 1 never make a potion; a one-time xp top-up fixes it | partly done | passed twice, switched on |
| [boat-to-karamja.md](boat-to-karamja.md) | Bots fail to board the Karamja boat; the direct-fare fix works but its test was set up wrong | partly done | built, being tested |
| [buying-food-on-a-small-purse.md](buying-food-on-a-small-purse.md) | The food ladder never fires for live purses; a part buy sized to a fifth of the purse | partly done | built, test pending |
| [wool-spinning-job.md](wool-spinning-job.md) | Low-Crafting bots get a wool turn but the job never starts or logs a skip; broke bots lose the lift in the chooser | partly done | cause narrowed, counter built, fix designed |
| [cook-working-capital.md](cook-working-capital.md) | Cooks hold a few coins and cannot buy raw food; a capped loan between artisans starts the cooking rows | partly done | live; repayment not yet seen |
| [planks-and-construction.md](planks-and-construction.md) | Plank supply works; with house buying capped the coins hold, the ladder count is open | partly done | 1 pass of 4, needs a ladder rule |
| [item-chains.md](item-chains.md) | Crossbow string, dragon scale dust and poison | partly done | string fix made strings but failed its coin test (likely a counting gap); off |
| [desert-toll-loop.md](desert-toll-loop.md) | Desert-bound bots pay the Al Kharid gate over and over; the fix cuts tolls 94% but the coin check was unreadable | partly done | inconclusive |
| [bolt-tips-low-tier.md](bolt-tips-low-tier.md) | Gem bolt tips: keep the cheap ones, drop the dear ones | partly done | first test failed the coin gate (read as noise), open |
| [mountain-troll-food.md](mountain-troll-food.md) | Rich bots go silent near the mountain trolls: a food gate | open | gate built but never fired in test; parked |
| [items-missing-from-market.md](items-missing-from-market.md) | Four in five tradeable items never move: which matter | open | open question |
| [trees-and-bird-nests.md](trees-and-bird-nests.md) | Tree runs work, but do they cost the world coins? | open | open question |
| [boss-and-barrows-drops.md](boss-and-barrows-drops.md) | Why we did not touch these | open | open question |
| [dragon-bones-prayer.md](dragon-bones-prayer.md) | Prayer training on bought bones, sized to the purse | tested and shelved | passed once at real prices; needs a second test |
| [ranged-ammo-ladder.md](ranged-ammo-ladder.md) | Better arrows priced per hour; the lever saves coins, which the plain money check misreads | tested and shelved | simpler knob failed; parked |
| [full-trip-fighting.md](full-trip-fighting.md) | Longer fight trips gave fewer kills, not more | tested and shelved | food-aware design passed twice; fix the live-log search, then ship alone and watch |
| [level-gated-families.md](level-gated-families.md) | Amulets, chinchompas, summoning: the bots lack the levels | tested and shelved | parked |
| [idle-cut-for-emptied-rocks.md](idle-cut-for-emptied-rocks.md) | Built, but the problem is too rare to test | tested and shelved | parked |
| [smaller-leads.md](smaller-leads.md) | Short notes on six smaller things | tested and shelved | parked |
| [artisan-market-listing.md](artisan-market-listing.md) | A switch that turned out to change nothing | tested and shelved | closed |
| [last-day-open-tests.md](last-day-open-tests.md) | The tests that ended without a clean pass on the last day, and the coin-counter fix to make first | open | 7 open tests; fix the coin counter, then rerun |

If you only have one evening: the full-bank fix and the alchemy test setup are the two that help
the most bots for the least work. [items-after-the-pause.md](items-after-the-pause.md) ranks the
item and artisan topics by what to test first.

## Reporting back

Open a pull request or an issue. A useful report says which page you worked on, what you changed,
the launch flags of both test worlds, how long they ran, and the numbers the page asks for. A
result that says "no effect" is as welcome as a fix: it stops the next person repeating it. If you
close a topic, edit its page and its row here in the same pull request.

## About flag names

Flag names (`-D...`) and class names are the ones in the working copy when the project paused.
Search `deployment/addons-src` for the name before you start. If it is there, the code is in your
copy and off by default. If it is not, the feature did not make this snapshot and the page tells
you what to build. Some topics were still in testing when these pages were written. If a page says
"being tested" and the flag is in `deployment/recommended-flags.txt` in your copy, it is done.
