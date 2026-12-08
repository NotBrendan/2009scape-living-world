# Boat to Karamja

## The idea

Bots that need Karamja (pirates, harpie bug swarms, some quests) take the boat at Port Sarim. They
talk to a seaman, pay 30 coins and sail. Often the talk goes wrong. The dialogue times out, or the
boat step fails before the bot lands. The bot then gives up on the boat and takes a fallback: a
long walk or a teleport that costs far more. `-Dbots.boat.direct` covers that case. When the
dialogue fails, the bot pays the same 30 coins directly and boards. It pays once per crossing,
never twice.

## What we found

The feature works. In one three-hour test with 60 bots seeded at Draynor:

* Without it, 44% of boat attempts got across and 91 ended with no boat at all.
* With it, 100% got across, with no failures.
* Every direct boarding landed on Karamja. No bot paid twice.

The first test still failed, for three reasons, none of them about the feature itself:

* **Too few events.** Direct boarding happens only after a failed dialogue, which was 7 times in
  three hours. The test wanted 10.
* **The wrong fare test.** The test required ON to pay for no more sea crossings than OFF. But a
  feature that makes crossings succeed will pay for more of them. Counted over the whole log, ON
  actually paid for fewer.
* **The coin test was unreadable.** Every bot started with 280 coins, a purse we had never
  measured noise for. After written-off debt was removed, the whole fleet had about 13,000 coins
  left, so a 1,800-coin difference looked like 12 points. Before the write-off it was 2 points.
  The direct fares came to 210 coins. The difference came from other payments (banking and fleeing
  fees) that one run cannot pin on the feature.

### Six bots, not 91 errands

We went back over that test's logs to see who failed. The 91 "no boat" endings in the OFF world
came from 6 bots, and the 7 misses in the ON world also came from 6 bots. It is the same fault
at the same rate in both worlds. The counts differ because of what happens next:

* In ON the direct boarding puts the bot across, so each miss shows once.
* In OFF the bot is sent to the teleport fallback. A poor bot cannot pay for it, the errand
  ends, the same hunt is picked again and the bot walks back to the same seaman. One bot made
  61 of the 91 failures this way (67%), and failed 61 of its 62 tries.

| Log line | ON | OFF |
| --- | --- | --- |
| Took the boat | 82 (53 bots) | 75 (54 bots) |
| No boat | 0 | 91 (6 bots) |
| Dialogue miss, then boarded direct | 7 (6 bots) | not applicable |
| "Talk didn't open" | 7 (6 bots) | 80 (7 bots) |

Of the 91, 80 timed out after 60 seconds without crossing and 11 had the dialogue end with
choices still to make. So the feature frees about 6 looping bots per three hours. It does not
save 91 separate errands.

### A lead on the cause

The boat trip is not marked as a quest step. Quest steps tell the bot's idle routine to leave
open dialogues alone. The boat trip uses the same dialogue driver but is started without that
mark, so the idle routine does what it does for any idle bot: it closes the dialogue. When the
"Talk-to" click is still being processed as the seaman's dialogue opens, the dialogue is closed
under the bot. Closed at once, the driver sees nothing and logs "talk didn't open", then times
out. Closed after the first screen, it logs a dialogue that ended with choices left.

All 7 logged misses fit: the pending action was the talk click, the bot was not move-locked, no
other window was open, and the seaman was 1 to 4.5 tiles away. The OFF world shows the same
signature, so the flag does not cause it.

This is read from the code and the log pattern. No run has proved it. It also does not explain
why one bot fails nearly every time while most never do, which points at some state that sticks
to a bot.

## Why it is not done

A second run was set up with the fixes below. It was five hours long, so it landed around the
pause or after it. The code rides the build with the flag off. If `bots.boat.direct` is in
`deployment/recommended-flags.txt` in your copy, it passed and this is done.

## What to try next

* Run the test with a larger purse, 7,000 coins a bot, so the coin noise is known.
* Run long enough for at least 10 direct boardings: five hours at Draynor did it in our setup.
* Judge fares per completed crossing: paid crossings divided by "took the boat" lines, ON no
  more than 1.1 times OFF.
* Swap the two worlds against the first run so a world quirk cannot pass as an effect.
* Separately, test the cause above. The cheap first step is one log line: where the quest code
  prints "talk didn't open", also print whether the idle routine was set to close dialogues,
  the pending action type and the distance to the seaman. If "close dialogues" is true on every
  miss, the lead is confirmed.
* The fix is then about one line in the bot brain (`SmartAdventurers`), where it decides each
  tick whether to close dialogues: also hold them open while a boat trip is in progress. Setting
  the hold from the boat step alone is not enough, because the brain resets it on its next tick.
* Find what is different about the bot that fails nearly every try.
* A bot that cannot afford the fallback should not pick the same hunt again at once. A short
  cool-off would stop the loop even with the miss unfixed.
* Fixing the miss at its source would make the direct-fare feature rarely needed. Keep it as a
  safety net.

## How you would know it works

Boat success near 100% in ON against well under that in OFF. At least 10 direct boardings, every
one followed by that bot landing. No bot charged twice. Fares per crossing about the same in both
worlds. The coin gap inside the noise bound for a 7,000-coin start.

For the cause: with the dialogue held open during a boat trip and the direct-fare flag off in
both worlds, "talk didn't open" lines at the seaman fall from about 80 in three hours to near
zero, and no bot ends more than a few errands with "no boat".

The open question: is the idle routine closing the dialogue really the cause, and why does it
hit a handful of bots over and over?
