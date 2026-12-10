<img src="docs/icon.png" alt="Hypixel Slayer icon" width="96" align="right">

# Hypixel Slayer

**An all-in-one companion for Slayer on Hypixel SkyBlock.** It helps you during the boss fight, tracks every kill and every
coin, and keeps a full history of your grinding. Everything is set up in an in-game GUI, so you never need a command.
The mod is available in English and German.

![Home screen of Hypixel Slayer](docs/screenshots/home.png)

## Highlights

### Boss helpers for every slayer
The mod watches the fight and tells you what to do next: a marked target, a clear alert in the middle of the screen,
a line below your crosshair that always shows the current phase, and a phase display in the HUD.
- **Sven Packmaster T5:** marks the Alpha Chief the boss is possessing in green (the others in red), can draw a line
  to the right chief and hide the other chiefs, warns you when you kill the wrong one and tells you when the boss is
  vulnerable. In T1–T4 it highlights the pups and shows how much they protect the boss.
- **Voidgloom Seraph:** "SHIELD BREAK · 56 hits", "MELEE / DPS" or "LASER PHASE · 5.2 s" below your crosshair (the
  laser countdown adapts to server lag), plus your own beacons and skulls.
- **Inferno Demonlord:** "SPIRIT · Deathripper Dagger · 4 hits": the matching dagger from your inventory, whether it
  is in the wrong mode and the hits until the next switch, also for the demons Quazii and Typhoeus.
- **Tarantula Broodfather:** your own eggs, highlighted through walls
- **Revenant Horror:** Thermonuclear, TNT, Enrage and an early warning a few seconds before it enrages
- **Riftstalker Bloodfiend (Beta):** Twinclaws, Steak Stake, Ichor and Mania. Not tested in game yet, so feedback is
  very welcome.
- **Mob marking:** your boss and slayer minibosses get a green outline, a filled colour or both, visible through walls.
- **Boss and miniboss sounds:** mute the sounds of each boss and miniboss separately, including what they summon.
- Works for your party members' and carry customers' bosses too.

### Time analysis: where do you lose time?
Every boss fight is split into phases: damage, **no damage** (the boss can be hit, but its health is not dropping)
and the phases in which the boss is protected (hit shield, laser, pups, chiefs, eggs, demons, thermonuclear). The
"Time Analysis" tab on the kill times page compares your last 50 kills with your 10 fastest and shows where you lose
the most time, plus your damage per second. An optional chat line after every kill shows the split right away.

### Kill times and personal bests
Every boss kill is timed, from spawn to death. For each slayer and tier you get your personal best, average, median and
your last 50 kills. A new record gets a message on screen and in chat.

![Kill times with personal best, average and the last 50 kills](docs/screenshots/kill-times.png)

### Profit history, not just a live tracker
The profit tracker counts drops, coins and spawn costs per slayer and tier and shows profit per hour. Every session is
also **saved to a history**, so you can look back at earlier grinding sessions and compare them.

![Profit history with the last sessions per slayer](docs/screenshots/profit-history.png)

### Cocoon balance
Tracks how many bosses you cocoon with the Primordial Belt, and how much money and time that saves you, since a
cocooned boss needs no spawn cost and no mob phase.

![Cocoon balance: saved coins and time](docs/screenshots/cocoon-balance.png)

### Luck meter
Compares the rare drops you actually got with the number you should have got from your drop chances and Magic Find.
It shows whether you are lucky or unlucky and how long your dry streak is. Drops guaranteed by the RNG meter are kept
separate.

![Luck meter: expected vs. actual drops](docs/screenshots/luck-meter.png)

### Carry tracker
For players who sell carries: customers, orders, prices per tier, payments and reminders for unpaid orders. Kills are
**counted automatically**, including for bosses that give no LOOT SHARE message.

| Overview | Customer |
|---|---|
| ![Carry tracker overview](docs/screenshots/carries-overview.png) | ![Carry tracker customer page](docs/screenshots/carries-customer.png) |

### During your quest
- **Boss ETA:** how long until your boss spawns, e.g. "Boss in ~0:12", based on your last 10 quests of that tier
- **Session goals:** set a number of bosses, a profit or a slayer level for your session and follow your progress
  in the HUD, with the time left at your current pace
- **Buff reminder:** warns before God Potion, Booster Cookie, Wisp's Ice-Flavored Water or Gummy Polar Bear run out
- **Mayor:** shows the slayer perks of the current mayor or minister (Aatrox) and includes them in the level forecast

### More tools
- **RNG meter planner:** progress, bosses left and cost until your selected drop
- **Level forecast:** XP, bosses, time and coins until your next slayer level
- **Sell assistant:** the best place to sell each slayer item (Bazaar instant sell, sell offer, auction house or NPC),
  after taxes, shown in the tooltip and on its own page
- **Bank guard:** watches how much Auto-Slayer takes from your bank per session, day and week, and warns you at a limit
  you set
- **Price drop warning:** a chat message when the price of a slayer drop in your inventory falls sharply
- **Rare drop effects:** an animation with the item and its value for rare slayer drops
- **CSV export:** all of your statistics as spreadsheets

### Settings your way
Every setting is in the in-game GUI. Sections can be collapsed, every alert can be shown in chat, as a popup, both or
not at all, every popup has its own text colour, and every sound the mod plays has a ▶ button to listen to it first.

| Level forecast | Selling |
|---|---|
| ![Level forecast](docs/screenshots/level-forecast.png) | ![Sell assistant](docs/screenshots/selling.png) |

| Bank guard | Price drop warning |
|---|---|
| ![Bank guard](docs/screenshots/bank-guard.png) | ![Price drop warning in chat](docs/screenshots/price-drop-warning.png) |

## Download

- **[Modrinth](https://modrinth.com/mod/hypixel-slayer)** (recommended): the Modrinth app installs updates for you.
- **[GitHub Releases](https://github.com/VirtualPlaygroundV1/HypixelSlayer/releases)**: the same jar file to download
  yourself. Put it in your `mods` folder together with Fabric API.

| Minecraft | Version |
|---|---|
| 26.2 | [1.0.1](https://github.com/VirtualPlaygroundV1/HypixelSlayer/releases/tag/v1.0.1) |
| 26.3 | [1.0.2-beta](https://github.com/VirtualPlaygroundV1/HypixelSlayer/releases/tag/v1.0.2-beta) (same features, beta for the new Minecraft version) |

## Requirements

- Minecraft 26.2 (or 26.3 with the beta)
- [Fabric Loader](https://fabricmc.net/) 0.20.1 or newer
- [Fabric API](https://modrinth.com/mod/fabric-api)
- Java 25
- Optional: [Mod Menu](https://modrinth.com/mod/modmenu)

## Opening the menu

Pick whichever way you like:
- type `/slayer` in chat
- press a key of your choice: set it under *Options → Controls → Key Binds → Hypixel Slayer → Open menu*
  (no key is set by default, so it never clashes with other mods)
- with Mod Menu: *Mods → Hypixel Slayer → Configure*

## Online services

To show prices and item data, the mod downloads public data from these services:

- Hypixel API: bazaar, item list and the current mayor
- EliteSkyblock: lowest BIN prices
- GitHub: SkyHanni-REPO and NotEnoughUpdates-REPO

No account data, player names or other personal data is sent.

## Building

```
./gradlew build
```

The finished jar is written to `build/libs/`. To have each build copied straight into a mods folder,
add `modrinth_mods_dir=<path to your mods folder>` to your own `~/.gradle/gradle.properties`.

## License

Hypixel Slayer is licensed under the **GNU Lesser General Public License v2.1** (see [LICENSE](LICENSE)).

## Credits and third-party code

- **[SkyHanni](https://github.com/SkyHanniStudios/SkyHanni)** (LGPL-2.1): the profit tracker, price lookups, item
  detection, purse tracking, slayer quest and area detection, number formatting and stopwatch were translated from
  SkyHanni's Kotlin code to Java and modified. Each of these files notes where it came from.
- **[SBO – SkyblockOverhaul](https://github.com/SkyblockOverhaul/SBO)** (Apache-2.0): the design of the whole GUI
  (menus, settings, HUD and alerts) is modeled on SBO, and the way used items are subtracted from profit follows
  SBO's Diana tracker. The code is our own implementation.
- **[Skyblocker](https://github.com/SkyblockerMod/Skyblocker)** (LGPL-3.0): the idea for the rare drop effects and the
  list of rare drop items. The code was written from scratch.
- **[SkyHanni-REPO](https://github.com/SkyHanniStudios/SkyHanni-REPO)** (MIT): the list of slayer items, downloaded at
  runtime.
- **[NotEnoughUpdates-REPO](https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO)** (MIT): bazaar name mapping,
  downloaded at runtime, and the slayer XP tables.
- **[Inter](https://github.com/rsms/inter)** font (SIL Open Font License 1.1, see
  `src/client/resources/assets/hypixelslayer/font/inter-license.txt`).

## Disclaimer

This mod is not affiliated with or endorsed by Hypixel Inc. or Mojang Studios. Use it at your own risk and follow the
[Hypixel rules](https://hypixel.net/rules) on allowed modifications.
