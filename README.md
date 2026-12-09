# 2009scape Living World Add-ons

> **Taking a break.** I'm pausing updates to this project for now. It runs as it is, and
> everything I learned along the way is written down. Issues and pull requests are very welcome,
> and I'll appreciate any contribution, big or small. If you want somewhere to start, the open
> work is laid out in [research/](research/README.md) with the homework already done.

Server add-ons for [2009scape](https://2009scape.org) that fill a private world with about 100 bots
who play the way 2009 players did. They train every skill from Attack to Summoning, take Slayer
tasks, tend farm patches, gather, craft, trade on the Grand Exchange, haggle in chat, do real
quests, avoid danger, join crews, take breaks and get themselves unstuck.

The bots are plain server classes loaded ahead of an unmodified `server.jar`. There is no outside
AI service and nothing to pay for.

| At a glance | |
| --- | --- |
| Status | Paused after the December 2026 release; runs as it is |
| Bots | About 100, training all 24 skills |
| Coverage | About 37% of a real 2009 player's range on average, against a 55% goal ([chart](#how-far-along-it-is)) |
| Switches | 190 recommended; the start script turns them all on, plain `java` leaves them off |
| Needs | Stock 2009scape `server.jar`, JDK 11 or newer, no outside services |
| Server size | 2 cores and 4 GB of RAM ran about 100 bots; more is untested ([details](INSTALL.md#server-size)) |

**Jump to:** [Quick start](#quick-start) - [What the bots do](#what-the-bots-do) -
[How far along it is](#how-far-along-it-is) - [Open work](#open-work-where-to-help) -
[How it works](#how-it-works) - [Docs](#reading-on)

> **Before you start:** the newer behaviour is behind switches that are off in the code, so a
> server started with a plain `java` command runs the older, simpler bots. The start scripts (step 4
> of the [Quick start](#quick-start)) turn the recommended set on, which is everything described on
> this page.
>
> **Why off in the code?** Each switch was built and tested as its own experiment, adding the
> add-ons to an existing world changes nothing until you choose to, and if one behaviour misbehaves
> on your world you can turn just that one off.

Not affiliated with or endorsed by Jagex or the 2009scape project.

## Quick start

1. Build a 2009scape server at the commit in [sources.json](sources.json) (or try your own; the
   overlay replaces two Grand Exchange classes, so a very different server may not match).
2. Compile `deployment/addons-src` against your `server.jar` into a folder called `overlay`.
3. Copy `deployment/seed/data/*` into the server's `data/` folder.
4. Start it from the server folder with `deployment/start-server.sh` (or
   `deployment\start-server.bat` on Windows). The script puts `overlay` ahead of `server.jar` and
   turns on all 190 recommended switches in
   [deployment/recommended-flags.txt](deployment/recommended-flags.txt). Add `--plain` for the
   older, simpler bots with every switch off.
5. Watch for `[SmartAdv]`, `[Artisans]` and `[Watchdog]` lines on the console.

Every step with the exact commands and every flag is in [INSTALL.md](INSTALL.md).

## What the bots do

| Area | What players see | Main classes |
| --- | --- | --- |
| **Smart adventurers** | About 100 bots with goals, shifts, breaks, moods, crews and real gear. They roam, fight, mine, chop, fish, bank, shop on foot and buy upgrades. | `SmartAdventurers`, `AfkTasks` (the trip runner), `BotLife`, `ServiceBots`, `HuntMap`, `Preflight` |
| **Skill training** | Bots spread their time across all 24 skills. They use the Mining and Fishing Guilds, step up to better fish, cut gems, tan and work leather, spin wool and flax, mix potions, bury better bones, steal from stalls, run agility laps, and train Summoning, Farming, Hunter, Runecrafting, Construction and Magic. | `Artisans`, `MineGuild`, `RcRun`, `Bob` (beast of burden), `Farming`, and the `W*` skill classes |
| **Combat and Slayer** | Stance plans, a weapon picked for the monster, special attacks, a melee fallback for rangers, cheaper food and safe retreats. Slayer tasks from Turael, Vannaka, Chaeldar and Duradel, with points, banking first and a trip home. | `Slayer`, `W9Chaeldar`, `W13Duradel`, `HuntMap` |
| **Artisans** | A small roster of smiths, fletchers, cooks, crafters and herbalists who buy inputs, make goods and stock the Exchange. They smelt their own bars, string crossbows, make symbols and grapples, and can borrow a small capped loan to get started. | `Artisans`, `W130Rows`, `W131Craft`, `W133Herb`, `W101Ubow`, `W147Capital` |
| **Economy** | Gatherers sell hauls to artisans, bot buyers or the Exchange. Prices follow the guide, drift towards shortages and react to bounties. Coins have sinks and caps, and every coin a bot spends is counted, so nothing floods or drains. | `Ledger`, `MarketBrain`, `Economy`, `Deals`, `Bounty`, `PriceDrift`, `BotPrices`, `CoinWatch` |
| **Chat and haggling** | Bots answer directions, prices, quest hints and small talk with human timing, haggle over a stack of ore, and chime in on each other. | `BotChat`, `TradeTalk`, `Haggle`, `Bargain`, `PlayerTrades`, `TravellingTraders` |
| **Questing bots** | 18 scripted quests (Cook's Assistant to Shield of Arrav, plus Wolf Whistle for Summoning) run through the server's real dialogue, with the server's own rewards. | `QuestRunner`, `QuestScript`, `QuestSteps`, `QuestFloors`, `DialogueDriver`, `Quest*` |
| **Pathing** | Bots learn the map by walking it, remember which crossings fail, respect skill and quest gates, avoid danger, and can use a grid planner. | `RouteMap`, `Gates`, `Heat`, `NavGrid`, `NavPlanner`, `NavWalker`, `Surveyors`, `Explorers`, `Resources` |
| **Shows near players** | Arm-wrestles, dance-offs, boasts and races at hubs, a wave for newcomers, a comment when someone gets rescued. Only where a real player can see it. | `Spectacle`, `Scenes`, `Companions`, `BotRun` |
| **Safety nets** | A watchdog rescues stuck bots, stranded bots walk home, a coin-drain alarm watches the money supply, and failures are recorded so a fix can be replayed on the exact trip. | `Watchdog`, `Failures`, `Scenarios`, `EconReplayer`, `CoinWatch`, `SurveyWriter` |
| **Client plugins** (optional) | Quality-of-life plugins for the 2009scape client: borderless fullscreen, minimap zoom, no idle logout, plus adapted community plugins. | `deployment/client-plugins/` |

## How far along it is

The goal is bots that cover a real 2009 player's range in every skill. The chart is an honest
estimate of how close they are with the recommended switches on, judged from a day of server logs.
Only behaviour that was actually seen in the logs counts. The orange mark is the goal for that
skill; the gap between bar and mark is the open work.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/skills-vs-target-dark.svg">
  <img alt="Bar chart: estimated share of each skill the bots cover compared with a real 2009 player, recommended switches on, as of 8 December 2026. Highest Mining 67% (goal 75%), Hitpoints 62% (75%), Fishing 57% (70%), Attack 55% (70%). Lowest Construction 7% (25%), Hunter 8% (30%), Runecrafting 19% (45%), Herblore 21% (45%). Mean 36.8% against a 54.6% goal." src="docs/img/skills-vs-target-light.svg" width="820">
</picture>

### What's new in this release (December 2026)

This is the last update before the break. The full list is in
[docs/CHANGELOG.md](docs/CHANGELOG.md).

* **More skills trained properly:** a leather ladder and gem cutting for Crafting, low-level gold
  jewellery, wool and flax spinning, potions for Herblore, a bone ladder for Prayer, a fishing
  ladder from net to shark, Ardougne stalls for Thieving, chinchompas for Hunter, and building in
  the bot's own house for Construction.
* **Magic that pays its way:** superheat inside a spending budget, enchanting priced with the
  runes a bot already holds, and a teleport animation that looks right.
* **All four Slayer masters:** Chaeldar and Duradel join the recommended set.
* **Busier artisans:** crossbow strings and unstrung crossbows, holy symbols, grapples and
  herblore rows, shop-bought sand and soda ash, and a capped guild loan for artisans who start
  with an empty purse.
* **Coins that add up:** the places where a bot could lose or gain coins without a record were
  closed one by one.
* **Safer and more human:** stranded bots get home, chat replies have human timing, logouts are
  staggered, and a bot's look stays the same between sessions.
* **190 recommended switches**, up from 83, each tested in paired runs with the switch on and off.

## Open work: where to help

Everything that was started and not finished is written up in **[research/](research/README.md)**:
31 topic pages, each with what was found, why it is not done, what to try next and how you would
know it works. [research/how-we-test.md](research/how-we-test.md) explains the testing method in
plain terms. These eight would move the game the most:

| Topic | What is open |
| --- | --- |
| [Full-bank stuck bots](research/full-bank-stuck-bots.md) | A bot with a full bank and a full pack stops working for good. A fix is built and needs its test finished. |
| [Alchemy at scale](research/alchemy-at-scale.md) | High Alchemy almost never casts. The fix passed two tests; three small things stand between it and release. |
| [Poor bots casting magic](research/poor-bots-casting-magic.md) | Magic sits at 28% because most bots cannot afford runes. A capped allowance passed its test and was not shipped. |
| [One-coin prices](research/price-table-one-coin-items.md) | 85 items are priced at 1 coin, which blinds every value check the bots make. A repair is built and being tested. |
| [Glass chain](research/glass-chain.md) | Glassblowing would carry bots from Crafting 5 to 10. Built; it needs one six-hour test. |
| [Slayer ladder and master floor](research/slayer-ladder-and-master-floor.md) | High-combat bots end up with no master. The floor fix passed; the gear ladder is inconclusive. |
| [Runecrafting altar loop](research/runecrafting-altar-loop.md) | The rune maker never plans a batch. Two fixes passed world tests; the base loop is not on yet. |
| [Items missing from the market](research/items-missing-from-market.md) | Four in five tradeable items never move. An open question: which ones matter to players? |

Not sure where to begin? [research/items-after-the-pause.md](research/items-after-the-pause.md)
ranks the item topics by what to test first, and [CONTRIBUTING.md](CONTRIBUTING.md) covers the
ground rules and how to test a change.

## How it works

The add-ons are an **overlay**: a folder of classes placed ahead of `server.jar` on the classpath.
Everything hooks in through the server's own `StartupListener` and `Pulse` mechanisms. The jar is
never modified.

```mermaid
flowchart TB
  subgraph HOST["Your game host"]
    direction TB
    JVM["java -cp overlay:server.jar core.Server"]
    OV["overlay/<br/>content/custom/*.class<br/>core/game/ge/*.class"]
    SRV["server.jar<br/>stock 2009scape, unmodified"]
    DATA["data/<br/>smartbots.json, eco/, quests/, survey/"]
    JVM --> OV
    JVM --> SRV
    OV -. "same class name wins:<br/>BotPrices and GrandExchange<br/>come from the overlay" .-> SRV
    SRV <--> DATA
  end
  SEED["deployment/seed/data<br/>copied once before the first boot"] --> DATA
  PL["Players with the normal client<br/>plus optional client plugins"] --> JVM
```

### A bot's day

```mermaid
stateDiagram-v2
  [*] --> Spawn: restored from smartbots.json, or minted fresh
  Spawn --> ChooseJob: gear checked, crew joined
  ChooseJob --> ShopTrip: missing a tool or food
  ShopTrip --> ChooseJob
  ChooseJob --> Trip: start a Runner
  Trip --> Trip: work, bank, repeat
  Trip --> TripEnd: pack banked or target reached
  TripEnd --> Break: every 2 to 4 trips
  Break --> ChooseJob: 1 to 3 min at the Exchange or a town hangout
  TripEnd --> ChooseJob
  TripEnd --> Goodnight: shift of 2 to 5 h is over
  Goodnight --> [*]: logs out for 1 to 4 h, profile saved
  Trip --> Dead: a fight went wrong
  Dead --> GraveRun: respawn, walk back for the kit
  GraveRun --> ChooseJob
```

### Where the money goes

```mermaid
flowchart LR
  G["Gatherer banks a haul"] --> D{"buyer within reach?"}
  D -- artisan nearby --> S["Split: artisan takes it,<br/>owes a share of the product"]
  D -- a bot wants it --> C["Callout: bot buyer pays<br/>near the guide price"]
  D -- player haggles --> H["Deal at or above 96 percent,<br/>counter, or final offer"]
  D -- nobody --> L["Ledger: Exchange stock"]
  L -->|bought| CR["Wallet credits the supplier"]
  L -->|"old lot, poor supplier"| CF["Clerk fund buys below guide,<br/>daily cap"]
  L -->|stock far above target| FG["Flood guard trims slowly"]
  B["Bots buy food, tools, kit,<br/>teleports, tolls"] -->|coins leave the game| X(("sink"))
  CW["CoinWatch"] -. "alarm if the money supply<br/>drops too fast" .-> L
```

The rest of the pictures (job choice, the tick model, chat and haggling, pathing and rescue, the
quest runner) are in [docs/HOW-IT-WORKS.md](docs/HOW-IT-WORKS.md).

## Reading on

| If you want to | Read |
| --- | --- |
| Install it | [INSTALL.md](INSTALL.md): build, seed data, flags, client plugins |
| Turn on the full behaviour | [deployment/recommended-flags.txt](deployment/recommended-flags.txt) |
| See how it fits together | [docs/HOW-IT-WORKS.md](docs/HOW-IT-WORKS.md): the diagrams |
| Look up a behaviour or a flag | [docs/bot-behaviour.md](docs/bot-behaviour.md) |
| Read the code with a guide | [docs/TECHNICAL-REFERENCE.md](docs/TECHNICAL-REFERENCE.md): class by class |
| Add a quest script | [docs/questing-bots.md](docs/questing-bots.md) |
| See what changed | [docs/CHANGELOG.md](docs/CHANGELOG.md) |
| Pick up open work | [research/README.md](research/README.md) and [CONTRIBUTING.md](CONTRIBUTING.md) |
| Run the tests | [deployment/tests/README.md](deployment/tests/README.md): throwaway worlds on `127.0.0.1` |

## Credits and license

* [2009scape](https://gitlab.com/2009scape) for the server, the client and the plugin system.
* The adapted client plugins keep their original authors in each `plugin.properties`
  (Ceikry, bushtail, downthecrop, Chisato, Zerken, Edith, ipkpjersi, Pyrethus).
* The add-ons compile against and replace 2009scape classes, so they are released under the same
  license: [GNU AGPL v3](LICENSE).
