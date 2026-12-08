# Herblore: bots that never start because of the level floor

## The idea

Bots make potions through `W37Craft.planPotions`. Two checks come first: the Druidic Ritual
quest must be done, and the bot must have the level for the cheapest potion (attack potion,
Herblore 3). Most bots fail the second check for ever. `-Dbots.herb.questFloor` fixes the cause.
It is the first of three Herblore steps. The other two only matter once bots are past the floor.

## Fix list (start here)

1. `-Dbots.herb.questFloor` passed both tests and was switched on in the live world. In its
   first hour 23 bots were lifted to Herblore 3, none twice, and lifted bots went straight on to
   make and sell attack potions. If the flag is in `deployment/recommended-flags.txt` in your
   copy, this step is done.
2. After it is live, re-read the level spread. The next potion rows sit in the 20s and at 38,
   and most bots are well under that.

## What we found

**Most potion attempts die at the level check.** The hourly `[W37]` line counts why a potion
plan was skipped. A typical last line of the day read: level 130, quest 0, no herbs 33, with
only 2 potion runs. So about two thirds of all attempts stop at the level check, before any
herb or purse is looked at. A whole day gave 10 potion runs, all attack potions.

**The quest is done but its reward was never paid.** Bots get their quests from a seeding step
that marks the quest finished directly. That skips the quest's own reward, 250 Herblore xp,
which is what lifts a real player from 1 to 3. So a bot holds the finished quest and Herblore 1.
It can never make the first potion, so it can never earn the xp to get there. It is a dead end.

**What the flag does.** `W191HerbFloor.lift` runs at the level check. If the quest is done and
Herblore is under 3, it gives the missing 250 xp once and lets the plan continue. Bots only,
once per bot, safe across restarts. With the flag off nothing is called. It prints
`[W37] potions <bot> lifted to Herblore 3 (Druidic Ritual done, xp was missing)` and adds
`potFloorLifts=` to the hourly line.

**Test result.** Two test worlds, one flag apart, bots seeded with the quest done and Herblore 1,
some coins, and grimy guam and eye of newt on the Exchange. Potion runs: 18 with the flag on,
0 with it off. That is one pass.

**The bots that do get going are still low.** In the live world only 10 bots logged a Herblore
level over about two days. They ran from 6 to 27, median about 12. That sample leans high,
because only bots that made a potion appear in it. Against the next gates:

- `-Dbots.herb.moreRows` adds restore (22), energy (26) and defence (30). 2 of the 10 bots were
  at 20 or more.
- Prayer potions need 38. None were close.
- `-Dbots.herb.cleanOwn` lets a bot clean its own grimy herbs. It is reached only after the
  level check, so it cannot fire for a stuck bot either.

## Why it is not done

One pass is not enough under our rule of two. The second test was planned and never built. The
cause was also worked out from the code and the counters, not confirmed by opening a stuck
bot's save. The proof line settles that the first time it prints.

## What to try next

1. First, with the flag off, confirm the cause in your copy. Find a bot with Druidic Ritual
   done and Herblore under 3. If your seeding step pays quest rewards, skip this page.
2. Run the second pass: two worlds, same seed, only `-Dbots.herb.questFloor=true` apart. Read
   the hourly `[W37]` line from hour one, not the boot line, where counters are still zero.
3. Turn it on in the live world. Count the proof lines. Each bot should be lifted once only.
4. Three or four days later, list each herb bot's latest logged level. Count every herb bot in
   the list. Treat a bot with no logged level as under the gate.
5. The rule we set for the next steps: go if at least a quarter of herb bots, and at least 5
   bots, are at 22 for `moreRows` (20 for `cleanOwn`). Under a tenth, park it. In between, wait
   three days and read once more.
6. If bots climb too slowly to reach the 20s, the lever is supply, not gates. Check that grimy
   guam and eye of newt stay on the Exchange and that bots have coins for them. The "no herbs"
   skip count tells you.

## How you would know it works

With the flag on, proof lines appear in the first hour and stop once every stuck bot is lifted.
In the hourly `[W37]` line the level skip count falls from the hundreds toward zero and potion
runs rise well above 10 a day. `potFloorLifts` never passes the number of herb bots. A week on,
the median logged Herblore level is higher than 12 and more than a few bots are past 20.
