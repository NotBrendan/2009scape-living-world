# Contributing

I'm taking a break from this project, so replies will be slow. Contributions are still very
welcome: issues, test results, small fixes and whole features. I will merge what I can test, and a
well-tested pull request is the easiest kind to say yes to.

## Where to start

* **Pick up open work.** [research/README.md](research/README.md) lists 30 topics that were
  researched and not finished, ordered by where help counts most. Each page says what was found,
  why it is not done and what to try next.
* **Report what you see.** If you run the add-ons and a bot does something odd, an issue with the
  console lines around it is useful on its own.
* **Bring your own idea.** Open an issue first if it is large, so nobody builds the same thing
  twice.

## Proposing a change

1. Fork the repository and make a branch.
2. Put new behaviour behind a `-D` switch that is **off by default**, so a pull request never
   changes how an existing server plays until its owner turns the switch on.
3. Test it (next section).
4. Open a pull request that says what the switch does, how you tested it and what the numbers
   were. If it closes or moves a research topic, edit that page and its row in
   `research/README.md` in the same pull request.

A result that says "I tried this and it made no difference" is worth a pull request to the
research page too. It saves the next person the same three hours.

## Testing a change

Bots are noisy: two worlds started from the same data drift apart within minutes, so "I turned it
on and it looked better" does not tell you much. The method that works is a paired test, described
in full in [research/how-we-test.md](research/how-we-test.md). In short:

1. **Two test worlds, one switch apart.** Start both from the same seed data with the same number
   of bots. One has your switch on, the other off. Nothing else differs.
2. **Let them run about three hours.** Shorter runs are mostly start-up noise.
3. **Decide what a pass looks like before you start**, and do not change it afterwards.
4. **Check four things:** the feature's own log line appears in the "on" world and not in the
   "off" world; it did what it is for; no new exception or alarm kinds appeared; and the bots'
   total coins (the `[CoinWatch]` line) did not fall noticeably faster in the "on" world.
5. **Run it a second time with the worlds swapped** if the first run passed. One pass can be luck.

Unit tests live under `deployment/tests/` and its [README](deployment/tests/README.md) explains the
harness. Test worlds bind to `127.0.0.1` only. A failing trip can be recorded as a scenario
([docs/scenario-format.md](docs/scenario-format.md)) so a fix is proven by replaying the exact walk.

## Ground rules for the code

* **Keep it an overlay.** Nothing here modifies `server.jar`; add-ons hook in through
  `StartupListener`, `Pulse` and the command mapping. If a change needs the jar patched, put the
  patched source under `deployment/overlay-src/` with a note on what it fixes.
* **Three rules every bot follows** (see [docs/bot-behaviour.md](docs/bot-behaviour.md) section
  0): coins only come from selling something, bots avoid deaths they can see coming, and if a
  player can watch it, it should look like a person.
* **Wrap every tick** in `try/catch (Throwable)` and log `[Component] ...: exception`. One bot's
  failure must never stop the others.
* **Bank and inventory changes only on the game thread.** Worker threads queue a `Pulse(1)`.
* **Count the coins.** If a feature spends or mints coins, give it a cap and a log line that adds
  up what it spent, so the next person can check it.
* **Document the switch.** A new switch gets a row in `docs/bot-behaviour.md` section 14, and
  goes into `deployment/recommended-flags.txt` only after it has passed a paired test.

Licensed under the AGPL v3, like 2009scape itself. By contributing you agree your contribution is
released under the same license.
