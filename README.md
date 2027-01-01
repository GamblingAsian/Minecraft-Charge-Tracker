# Charge Tracker

A client-side Fabric mod for **Minecraft 26.4.1** that shows the remaining charges of special items on a
small HUD. It is made for servers with custom items, where charges are written in the lore, name or custom data.

![Inventory tracking mode](docs/inventory.png)

## Features

- Current charges, capacity, colour-coded bar, item icon and optional percentage
- Held item mode and inventory mode (hotbar, inventory, armour and offhand)
- Updates within one tick when charges change, and briefly shows the difference (`-1`, `+5`)
- Warns with a sound when an item gets low or runs out, and flashes its row until it is recharged
- Shows **BROKEN** with the repair price in red, with a sound, when an item has to be repaired (Minebounds)
- Counts the refill items you carry and the charges they are worth
- Estimates how long the charges last at your recent pace
- Settings screen, also available from [Mod Menu](https://modrinth.com/mod/modmenu)
- Four screen corners, scale, text size, opacity, item filters; settings are saved
- Never guesses: when the charge count is missing or contradictory, nothing is shown
- Updates itself from this repository's releases (can be turned off)
- Client only. It sends nothing to the Minecraft server and never changes items

| Charges left | Bar colour |
| --- | --- |
| 70–100% | Green |
| 30–69% | Yellow |
| 1–29% | Red |
| 0 | Gray |

If an item does not state its capacity, the bar uses the fill level from the item's own tooltip bar (supported
for Minebounds). Without that, only the count is shown, in white and without a bar.

## Installation

You need Minecraft 26.4.1, Java 25 (Minecraft 26.4.1 requires it, and the official launcher includes it),
[Fabric Loader](https://fabricmc.net/use/installer/) 0.20.1 or newer and
[Fabric API](https://modrinth.com/mod/fabric-api) for 26.4.1.

1. Run the Fabric installer and choose Minecraft 26.4.1.
2. Download `charge-tracker-<version>.jar` from the [releases](../../releases) page (not the `-sources` file).
3. Put it in the `mods` folder together with Fabric API. On Windows this is `%APPDATA%\.minecraft\mods`.
4. Start the Fabric profile and hold an item that has charges.

## Commands

| Command | Effect |
| --- | --- |
| `/chargeinfo` | Read all items again and list their charges in chat |
| `/chargeinfo toggle` | Turn the HUD on or off |
| `/chargeinfo mode [held\|inventory]` | Switch mode, or choose one |
| `/chargeinfo move` | Drag the HUD with the mouse. Press Esc when done |
| `/chargeinfo settings` | Open the settings screen |
| `/chargeinfo reset` | Reset the HUD settings. Filters, detection rules and the update setting are kept |
| `/chargeinfo set <option> <value>` | Change a setting, see below |
| `/chargeinfo filter all\|only_listed\|except_listed` | Choose which items are tracked |
| `/chargeinfo filter add\|remove <item>`, `filter clear` | Edit the list: part of a name, or an ID such as `minecraft:stick` |
| `/chargeinfo inspect` | Show what the mod can read on the held item, with full details in `latest.log` |
| `/chargeinfo update` | Look for a new version now and install it |
| `/chargeinfo reload` | Load the config file again after editing it |
| `/updateallmods` | Look for new versions of all installed GamblingAsian mods and install them |

## Configuration

Use `/chargeinfo settings`, `/chargeinfo set`, or edit `config/chargetracker.json` and run `/chargeinfo reload`.

| Option | Values | Default | JSON key |
| --- | --- | --- | --- |
| `position` | `top_left`, `top_right`, `bottom_left`, `bottom_right` | `top_left` | `position` (upper case) |
| `offset_x`, `offset_y` | 0–4000 | 4 | `offsetX`, `offsetY` |
| `scale` | 0.5–3 | 1 | `scale` |
| `text_size` | 0.5–2 | 1 | `textSize` |
| `opacity` | 0.1–1 (item icons are always opaque) | 0.8 | `opacity` |
| `background` (dark panel with border) | true, false | false | `showBackground` |
| `title` | true, false | true | `showTitle` |
| `bar` | true, false | true | `showBar` |
| `icon` | true, false | true | `showIcon` |
| `percentage` | true, false | false | `showPercentage` |
| `zero_charges` | true, false | true | `showZeroCharges` |
| `max_items` | 1–41 | 8 | `maxItems` |
| `refill` | true, false | true | `showRefill` |
| `time_left` | true, false | true | `showTimeLeft` |
| `low_warning` | true, false | true | `lowWarning` |
| `warn_percent` | 1–50 | 10 | `warnPercent` |
| `warning_sound` | true, false | true | `warningSound` |
| `auto_update` | `install`, `notify`, `off` | `install` | `autoUpdate` (upper case) |

Two more settings exist only in the file: `chargeKeywords` (words that mean "charges", default `charges`,
`charge`, `uses`) and `customPatterns` (see below).

## Automatic updates

When the game starts, the mod asks GitHub for the latest release of this repository. A newer version is
downloaded to the `mods` folder, and a chat message tells you to restart. The new version then deletes the old
file. Use `/chargeinfo set auto_update notify` to be told without a download, or `off` for no requests at all.

A download is only kept if it comes from this repository, matches the SHA-256 checksum published by GitHub, and
supports your Minecraft, Fabric Loader, Fabric API and Java versions. The checksum protects against damaged
downloads. It cannot protect against someone who controls this GitHub account.

All settings are also in the [MineBounds Mod Menu](https://github.com/GamblingAsian/minebounds-mod-menu) (F8), if you have that mod.

### All mods at once

This command now belongs to the [MineBounds Mod Menu](https://github.com/GamblingAsian/minebounds-mod-menu). Charge
Tracker only adds it when that mod is not installed.

`/updateallmods` runs the update command of every installed GamblingAsian mod. Each mod answers in chat and installs
its own update. A new mod is included when its `fabric.mod.json` names its update command, without the slash:

```json
"custom": { "gamblingasian:update_command": "updatemymod" }
```

## How charge detection works

Each source is tried in this order:

1. **Your custom patterns**, matched against the lore and then the name.
2. **Lore**: lines such as `Charges: 20 / 25`, `899/999 Charges`, `3 uses left`, or `Charges: 20` with a separate
   `Max Charges: 25`. Colour codes, thousands separators, symbols and small-caps lettering are handled.
3. **Item name**: such as `Splashdown Staff [899/999 Charges]`.
4. **Custom data**: whole numbers under keys such as `charges`, `max_charges` or `uses_left`, including Bukkit
   plugin values.

The whole line has to be a charge statement. `Restores 5 charges`, `Charge: 50%` and `Charges: 1.5k` are
ignored, and so are items whose lines disagree with each other. Vanilla durability is not treated as charges.

**Refill items** are read from lore such as `Use 1 Mystic Ash to Gain 50 Charges`, then counted by name in your
inventory. Items in bags or chests are not counted. **Time left** appears after a few uses and means time of
continued use: breaks of more than ten seconds are left out. **Low warnings** need a capacity or a bar level;
without one, only the warning for an empty item works.

**Broken items** are read from a lore line such as `BROKEN (25,000 GEMS TO REPAIR)`. They are shown even if they have
no charges, like a sword. The row flashes until the item is repaired, and the sound plays once each time it breaks.
Turning `low_warning` off stops both, but the item still says BROKEN. In held item mode only the item in your hand is
checked.

Once per tick the mod checks whether an item or its text was replaced, which is a cheap reference comparison.
Only changed items are parsed. Drawing uses a finished snapshot and never reads the inventory.

## Custom server troubleshooting

**An item is not detected.** Hold it and run `/chargeinfo inspect`.

- *The number is in the lore or name, but in unusual wording.* Add a regular expression to `customPatterns` with a
  `current` group and optionally a `max` group, then run `/chargeinfo reload`. For `Energy » 5 | 9`:

  ```json
  "customPatterns": ["Energy » (?<current>\\d+) \\| (?<max>\\d+)"]
  ```

  Colour codes are removed before matching. Invalid patterns are skipped with a warning in `latest.log`.
- *The number is nowhere in the output.* The server does not send it with the item, for example because it is only
  stored on the server or shown in the action bar. A client mod cannot read it, and this one will not guess.

**The number is wrong or late.** The HUD shows what the server last sent. Some servers refresh the lore only
occasionally; the tooltip then shows the same old number.

**An item is detected by mistake.** Use `/chargeinfo filter`, or remove a word from `chargeKeywords`.

**The HUD is missing.** Run `/chargeinfo`. The panel is hidden while there is nothing to show, with F1, and while
the F3 screen is open.

**The game does not start.** Check for Fabric API and Minecraft 26.4.1. Other versions are not supported.

## Development

Install [JDK 25](https://adoptium.net/) and Git, clone the repository and open it as a Gradle project
(IntelliJ IDEA works well). Gradle downloads everything else.

```sh
./gradlew build                # compile, run unit tests, create build/libs/charge-tracker-<version>.jar
./gradlew runClient            # start the game with the mod
./gradlew runClientGameTest    # test the mod in a real game client, with screenshots
./gradlew runProductionClient  # start the game as players do, with the JARs in run/production/mods
```

On Windows use `gradlew.bat`. GitHub Actions builds every push, runs the unit and in-game tests, and stores the
JAR and the test screenshots as artifacts. Raising `version` in `gradle.properties` on `main` also publishes a
release if all tests pass.

| Package | Job |
| --- | --- |
| `detect` | Finds charge counts in text and custom data |
| `track` | Notices changed items and keeps the snapshot |
| `hud` | Draws the snapshot |
| `command` | `/chargeinfo` and `/updateallmods` |
| `config` | Settings file |
| `update` | Finds, checks and installs new releases |
