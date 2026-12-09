# Install

Everything below was run on Linux and on Windows (Git Bash). Paths use `/`; on Windows the
classpath separator is `;` instead of `:`.

## 1. What you need

* A built 2009scape server. The add-ons were written against the commit pinned in
  [sources.json](sources.json) (`upstream-server` revision). Newer servers will probably work, but
  the overlay replaces `core.game.ge.GrandExchange` and `core.game.ge.BotPrices`, so if those
  classes changed upstream you will see a compile error or odd Exchange behaviour and will need to
  re-port those two files.
* JDK 11 or newer (`javac`). Tested with 21.
* Your server's `server.jar` and its `data/` folder.

### Server size

Measured on the test world this was developed on, with the recommended switches on and about
100 bots (90 adventurers and 12 high tier, plus 11 artisans, 4 travelling traders and 8 town
locals), after several hours of uptime:

| | Test world | What it used |
| --- | --- | --- |
| CPU | 2 virtual cores (older Intel Xeon class) | about 17% of one core on average; load average under 0.2 |
| Memory | 4 GB | the Java process held about 2.5 GB with `-Xmx2g` |
| Game tick | 600 ms budget | slowest step the server logged in a typical hour: 150 to 470 ms; none over 1 second |
| Disk | 38 GB | about 5.5 GB used in total, including the operating system |

So a small 2-core, 4 GB virtual server is enough for the default population. 4 GB is close to the
floor: the Java process alone takes about 2.5 GB, so do not share the box with anything heavy.

**More than about 100 bots has not been tested.** The count is set with `-Dsmartbots.count`
(default 90) and `-Dsmartbots.high` (default 10). If you raise them, treat this as a starting
point, not a promise:

* **Memory first.** Give the server more heap through `JAVA_OPTS` (for example `-Xmx3g` for around
  150 bots, `-Xmx4g` for around 200) and have about 2 GB of RAM free on top of the heap.
* **Then the tick.** Each bot does its thinking inside the 600 ms game tick. Watch the console for
  the server's `took N ms` lines; if they regularly pass 600 ms the world will feel laggy for players and
  you have too many bots for the CPU. A faster core helps more than more cores.
* **The money values assume about 100 bots.** The tuned numbers at the end of
  [deployment/recommended-flags.txt](deployment/recommended-flags.txt) (`coinwatch.ref`,
  `clerk.roundCap` and the rest) were set for that population. With more bots the coin alarm will
  read high and the clerk's budget will be thin, so raise them in proportion and watch the
  `[CoinWatch]` lines for a day.
* **Crowding.** Training spots, shops and the Grand Exchange were balanced by watching about 100
  bots. More bots means more competition for the same rocks, trees and monsters, so expect more
  idle walking before you see more activity.

Add bots in steps (for example 25 at a time) and give each step a day before the next.

## 2. Build the overlay

From the repo root:

```bash
cd deployment/addons-src
javac --release 11 -nowarn -encoding UTF-8 -cp /path/to/server.jar -d ../../overlay content/custom/*.java core/game/ge/*.java
cp content/custom/*.json ../../overlay/content/custom/
```

You should end with an `overlay/` folder holding `content/custom/*.class`, `core/game/ge/*.class`
and five JSON files (`artisan-recipes.json`, `afk-spells.json`, `bargain-lines.json`, `hubs.json`,
`price-base-repair.json`). About 630 classes is normal.

Optional: `core/integrations/sqlite/SQLiteProvider.java` (in the same `addons-src` folder) replaces
the server's database class with one that can run SQLite in WAL mode behind `-Dsqlite.wal=true`.
Add `core/integrations/sqlite/*.java` to the `javac` line if you want it; with the switch unset it
behaves like the stock class.

Optional: `deployment/overlay-src/` holds two patched networking classes (see its README). Compile
them the same way into the same `overlay/` folder only if you need them.

## 3. Seed data

Copy the seed folder into your server's `data/` directory **before the first boot with the overlay**:

```bash
cp -r deployment/seed/data/* /path/to/server/data/
```

This gives you 24 remembered adventurers, the artisan and trader roster, the price base, the ledger,
the quest book, and the learned map (`data/survey/`: the route map with nearly 10,000 cells and
over five million recorded crossings, gates, heat, doors, stairs, shortcuts and the planner grid). Everything
else (the rest of the adventurers, the raw survey legs) is created on the first boot and saved as
the bots play. If you skip the seeds the bots still spawn, but the economy starts from zero, nobody
is remembered, and the bots walk in straight lines until the route map has learned the world.

Bot names come from the server's own name pool, so they look like ordinary player names. Do not
reuse these files on a server where a real player already owns one of those names.

## 4. Server config

In `server.conf`:

```
enable_bots = true
max_adv_bots = 0
```

`max_adv_bots = 0` turns off the stock adventurer bots so the smart ones replace them. If you like
the stock ones as background filler, leave a few.

Start the server with the overlay first on the classpath:

```bash
java -Xmx2g -cp overlay:server.jar core.Server
```

On Windows: `java -Xmx2g -cp "overlay;server.jar" core.Server`. Keep `-Xmx2g` or more; the
economy and route data live in memory.

## 5. What a good boot looks like

```
[RouteMap] trained/loaded ...
[Gates] 51 shortcut objects ... 25 gates
[SmartAdv] N adventurers and M high-tier remembered
[Artisans] 472 recipes, 11 artisans scheduled
[Watchdog] stuck bots are rescued after 20 min
[Deals] bank callouts, hub deals and refining splits on
[PlayerTrades] idle bots buy ...
[AfkTasks] ::afk disabled (start with -Dafk.owners=name1,name2 to enable it)
```

Every add-on tick is wrapped in a `try/catch`, so one bot's failure is logged as
`[Component] ...: exception` and never stops the game loop. The only expected exception is
`Major Update Worker ... InterruptedException` at shutdown.

## 6. Flags

All switches are `-D` system properties on the `java` command line. The defaults suit a small server.

| Flag | Default | Meaning |
|---|---|---|
| `smartbots.count`, `smartbots.high` | 90, 10 | adventurers, and how many are high tier (remembered high profiles can exceed `high`) |
| `smartbots.tripMax` | 56 | units gathered per trip |
| `smartbots.shiftSec`, `smartbots.awaySec` | 0 (= 2 to 5 h, 1 to 4 h) | fixed shift and break lengths, for trials |
| `tele.min` | 320 | tiles below which trips are walked instead of teleported |
| `deals`, `deals.min` | true, 20 | bank callouts on; haul size that triggers one |
| `playertrades` | true | idle bots accept a player's trade |
| `watchdog`, `watchdog.min` | true, 20 | stuck rescue after N minutes |
| `routemap`, `gates` | true | learned routes; requirement rules |
| `nav` | false | the grid planner instead of the learned route map (`data/survey/nav.on` toggles it at runtime) |
| `alch.cap` | 150000 | High Alchemy minted margin per day |
| `botrun` | true | run energy for bots a player can see |
| `survey.count`, `survey.clones`, `survey.cloneOf` | 0, 0, (empty) | map surveyors (off; the route map is already trained); clones copy the named player's levels |
| `survey.step/stairs/doors/tunnels` | 48/6/6/4 | surveyor lattice and special surveyors |
| `prices.drift`, `prices.driftDaily` | true, 2 | price drift towards shortages, percent per day |
| `scenes`, `scenes.greet/crews/show/rescueTalk` | true | scenes near players; `data/scenes.off` is a kill switch without a restart |
| `reach` | false | (in the recommended set) reach fixes: Mort Myre needs Nature Spirit, Shilo closed to bots, drawbridge deck, built-in gate record, same-side shops. Parts: `reach.myre/bridge/shilo/gates` follow `reach`; `reach.sea` is separate and off |
| `bots.casualChat` | false | some replies lower-case or shortened, with a typing delay; price lines unchanged |
| `bounty.exemptDeals` | false | items bought from bots do not earn the bounty premium |
| `afk.owners` | (empty) | accounts allowed to use `::afk` (comma-separated). Empty = the command is off |
| `world.website` | (empty) | a site bots mention when asked for guides or prices. Empty = they say there is none |
| `quests.share`, `quests.coinCap`, `quests.off` | 0.15, 100000, (none) | share of bots allowed to quest, daily quest coins, scripts to ship switched off |
| Trial-only | | `traders.fast`, `afk.debug`, `jobs.debug`, `botchat.debug`, `smartbots.testAgility`, `spectacle.test`, `routemap.test`, `gates.test`, `watchdog.test`, `bounty.test`, `quests.test`, `xp.debug` |

### The recommended switches

The newer behaviour (names starting `bots.`, `artisans.`, `clerk.`, `coinwatch.`, `market.`, `nav.`
or `quest.`) is all off by default.

Why off by default: the add-ons are meant to drop onto someone's existing 2009scape world, so on
their own they change nothing until you choose to. Each switch was also built and tested as a
separate experiment (paired runs with the switch on and off, then a live trial), and some still
had to be turned back off after going live. Keeping each one separate means that if a behaviour
misbehaves on your world, you turn just that switch off instead of losing the rest. The start
script below is the one-step way to get the whole recommended set.

[deployment/recommended-flags.txt](deployment/recommended-flags.txt) lists the 190 recommended
switches in two parts: 38 base switches the rest build on (for example `reach`, `bots.slayer` and
the quest fixes) and 152 feature switches. Pass them as a set, because many build on each other.
The easiest way is the start script, run from the server folder (the one with `server.jar` and
`overlay/`). It passes the whole set plus the tuned values below:

```bash
bash /path/to/repo/deployment/start-server.sh            # recommended set (Linux, macOS, Git Bash)
bash /path/to/repo/deployment/start-server.sh --plain    # every switch off
```

On Windows use `deployment\start-server.bat` the same way (`--plain` and `--no-tuned` work there
too). Set `JAVA_OPTS` to change the memory (default `-Xmx2g`). To build the command yourself on
Linux or macOS:

```bash
java -Xmx2g $(sed -n 's/^\([a-z][A-Za-z0-9.]*\)$/-D\1=true/p' deployment/recommended-flags.txt) -cp overlay:server.jar core.Server
```

On Windows, run the same line from Git Bash with `"overlay;server.jar"` as the classpath. The end
of the file lists a few tuned number values that were used with the set on a world of about 100
bots; they are optional. [docs/CHANGELOG.md](docs/CHANGELOG.md) says what each group of switches
does.

Hundreds of other switches exist in the code. The ones not in the file were still being tested
when development paused, and [research/README.md](research/README.md) says where each stands. Try
them on a test world first. Never pass `smartbots.seed.*`, `scen.*` or `test.*` on a real server:
they are for the test harness and refuse to run anywhere else.

The full list with what each one changes is in [docs/bot-behaviour.md](docs/bot-behaviour.md)
section 14 and [docs/TECHNICAL-REFERENCE.md](docs/TECHNICAL-REFERENCE.md) section 12.

## 7. Client plugins (optional)

`deployment/client-plugins/src-adapted/<Name>/` are source folders for the 2009scape client's
plugin system (Kotlin, compiled by the client at startup). Copy a folder into your client's
`plugins/` directory. Plugins that fetch prices or hiscores read the base URL from
`-Dlivingworld.pricesUrl` on the client JVM and fail quietly if it is unset. See
[deployment/client-plugins/README.md](deployment/client-plugins/README.md) for the list and credits.

## 8. Updating

Rebuild `overlay/`, stop the server when nobody is on, swap the folder, start it again. Bots,
ledger and quest state are saved every few minutes and at shutdown; a restart with the same
`data/` folder brings every remembered bot back under the same name.
