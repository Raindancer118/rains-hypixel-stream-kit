# Rain's Hypixel Stream Kit

A client-side Fabric mod for Minecraft 26.3 that keeps stats on your Hypixel Zombies games and puts
them on your stream. Zombies is the first module; more Hypixel games can follow.

Everything looks like Minecraft draws it: live stats as a scoreboard sidebar, the finished game as an
item tooltip with a rarity from Common to Mythic.

## What it tracks

- Accuracy and headshots, in total and per gun
- Round times, with the gap to your best run on that map and difficulty
- Gold earned and spent, split by source
- Downs, revives, time spent down, damage taken
- Lucky Chest rolls, power-ups, doors, windows repaired
- Bests per map and difficulty, every past game, and tonight's totals

`/sk` opens all of it in game: the last game (or the running one) next to every detail, the map,
your history, your bests and tonight.

## Strat map

While you play, the mod draws each Zombies map from above with the real block textures of your resource
pack, from the chunks your client has loaded. Roofs off cuts the map open above your storey, roofs on
shows it as seen from the sky. Machines, the Lucky Chest, shops and doors come from their floating name tags.
Every window of Dead End, Bad Blood and Alien Arcadium is known from the start, and every room carries its name, yours in yellow. On
Prison, spawns are learned from where zombies first appear and get sharper over a few games. The view
fits the area you have walked. Maps are kept in `rainsstreamkit/maps/`. Scroll to zoom in where the mouse is, drag to move.

## 3D guns

In a Zombies game every gun is drawn as its own 3D model instead of the hoe, shovel or shears Hypixel
hands out: Pistol, Rifle, Shotgun, Double Barrel, Sniper, Rocket Launcher, Flamethrower, Blow Dart,
Zombie Soaker, Zombie Zapper, Elder Gun, Gold Digger and Rainbow Rifle. Players aim them where they look,
yours kicks back on every shot and tilts over while it reloads. Pistol, Rifle, Sniper, Shotgun and Double Barrel
throw a spent casing out of the right side with every shot, which tumbles, clinks on the floor and lies there for a
few seconds.

Hypixel plays the same blast for every gun. With "Gun sounds" on, each shot and reload sounds like the gun
that made it, also for teammates. The Rocket Launcher keeps Hypixel's own reload sound. The sounds are CC0 recordings from freesound.org, credited in
`assets/rainsstreamkit/licenses/gun-sounds-CREDITS.md`.

Each part has its own switch under Settings, Guns: the models, recoil, reload tilt, casings (yours and teammates',
plus their size), shot, reload and casing sounds, teammates' sounds, and the volume of guns and casings. A sound that is off stays
Hypixel's own.

The models are Java block models (open them in Blockbench); `tools/weapons/generate.py` builds them with
their textures, so change a gun there and run it from the repo root.

## On stream

The mod runs a small web server on your own machine (`127.0.0.1`, nothing leaves your PC). Add the
overlays in OBS as Browser Sources. `/sk url` prints the address. The page lists every overlay with a
live preview:

| Overlay | Shows |
|---|---|
| `stats` | Round, timer, accuracy, headshots, gold, downs, revives |
| `splits` | Round times against your best |
| `weapons` | Accuracy per gun |
| `recap` | The finished game as a tooltip, for 30 s (`?hold=0` keeps it) |
| `session` | Tonight so far |
| `map` | The whole map from above (`?size=120`, `?roofs=1`, `?follow=40` to follow you) |
| `clips` | A toast when a clip is saved |

`?scale=1.5` makes an overlay bigger, `?demo` fills it with a sample game while you place it.
After each game a PNG of the recap lands in `rainsstreamkit/recaps/`.

### Auto-clips

With OBS's WebSocket server and replay buffer on, the mod saves a clip on clutch revives, close calls,
a new best and a win. F9 saves one by hand. Each trigger can be switched off, and there is a gap
between clips. The mod only saves and starts the replay buffer; it never switches scenes.

## Commands

| | |
|---|---|
| `/sk` | Stats screen (`/rsk` works too) |
| `/sk settings` | Settings (also in Mod Menu) |
| `/sk clip` | Save a clip now |
| `/sk hud` | In-game sidebar on or off (off by default) |
| `/sk url` | Overlay address |
| `/sk recap` | Open the latest recap PNG |
| `/sk reset` | Start tonight's totals over |

## Fair play

The mod reads what the game already shows you: chat, titles, the action bar, the sidebar, your own
held item and which mobs flash red when hit. It sends nothing to Hypixel, changes nothing in the
world and draws nothing that helps you aim or find zombies. The map shows fixed things, you, and
teammates while they are on your screen; never live zombies. Accuracy and headshots are estimated from
the look direction at the shot and the mob that took damage, so they are close, not exact.

## Requirements

Minecraft 26.3, Fabric Loader, Fabric API and the
[Hypixel Mod API](https://modrinth.com/mod/hypixel-mod-api). Mod Menu is optional.

## Building

```
./gradlew build                                   # jar and unit tests
xvfb-run -a ./gradlew runClientGameTest           # real client, staged game, screenshots
```

## Licence

MIT. Bundles [Monocraft](https://github.com/IdreesInc/Monocraft) under the SIL Open Font License and the
window positions from [zombies-utils](https://github.com/Stachelbeere1248/zombies-utils) by
Stachelbeere1248 under the MIT License.
