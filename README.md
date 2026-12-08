<p align="center">
  <img src="./modules/bootstrap/src/main/resources/assets/xelautototem/icon.png" width="152" height="152">
</p>
<h1 align="center">XelAutoTotem</h1>

A client-side Fabric mod that keeps a Totem of Undying in your off hand. When one pops, it puts the next one in, using the same inputs you would: a hotbar key and swap-hands, or the inventory with a cursor that moves like a hand moves a mouse.

One jar runs on every Minecraft release from **1.17.1 to 26.3**.

<p align="center">
  <img src="./project/docs/demo.gif" width="640" alt="Eight end crystals go off next to a player: three at an easy pace, then five in quick succession. Each time the totem in the off hand pops and the mod puts in the next one: the first from the hotbar, the other seven by opening the inventory, moving the cursor onto a totem and pressing swap-hands.">
</p>

Eight end crystals in a row on hard difficulty. The first totem is replaced from the hotbar; after that there is none there, so each of the other seven is fetched from the inventory with the cursor. The first three crystals go off at an easy pace, with the settings the mod ships with, except that *Keep totems on the hotbar* is off, which would otherwise fetch a spare on every visit to the inventory. The last five use the *Quick* preset with *Longest refill* at 150 ms, and each goes off as soon as the off hand is full again: a totem every 0.65 seconds. The game itself ignores a second hit within half a second of the first, so totems cannot be popped much faster than that. This is the game itself, recorded by [`demo.py`](project/scripts/demo.py); the pointer is drawn in afterwards, because the recording runs in the background where the real one is left alone.

> ⚠️ Automating inputs is against the rules of many servers. Check before you use this anywhere but your own world. You are responsible for where you use it; the software is provided for educational purposes.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.16 or newer and [Fabric API](https://modrinth.com/mod/fabric-api) for your Minecraft version.
2. Download `XelAutoTotem-<version>.jar` from [Releases](https://github.com/owengregson/XelAutoTotem/releases/latest).
3. Put it in your `mods` folder. The same file works on every supported version.

[Mod Menu](https://modrinth.com/mod/modmenu) is optional. If it is installed, its configure button opens the settings screen.

## Using it

Press **K** in game to open the settings. A second key, unbound by default, switches the mod on and off. Both are under *Controls → XelAutoTotem*.

<p align="center">
  <img src="./project/docs/settings-screen.png" width="720" alt="The settings screen on its Timing page">
</p>

Out of the box the mod uses the **Legit** preset and does one thing: when your off hand is empty and you are carrying a totem, it refills the off hand.

### How a totem gets to your off hand

| Technique | What happens | Opens the inventory |
| --- | --- | --- |
| Hotbar | Holds the totem's hotbar slot, presses swap-hands, goes back to the slot you were holding | No |
| Hover + swap key | Opens the inventory, moves the cursor onto a totem, presses swap-hands, closes | Yes |
| Click and place | Opens the inventory, picks the totem up, drops it on the off-hand slot, puts down whatever was there | Yes |
| Through the hotbar | Opens the inventory, number-keys the totem onto the hotbar, closes, then does the hotbar technique | Yes |
| Silent | Sends the swap as a single container click with no screen | No |

A hotbar totem is used first when *Prefer hotbar totems* is on. *Inventory totems* picks the technique for the rest.

Every step checks the game before it acts. If the inventory was closed, the totem is gone, a chest opened, or the server did not accept the swap, the attempt stops and the mod tries again a few times before giving up until something changes.

### Presets

| Preset | Technique | Timing |
| --- | --- | --- |
| **Legit** | Hotbar, else hover + swap key | Reaction about 175 ms, human-shaped delays, full cursor model |
| **Quick** | The same | Reaction about 95 ms, faster cursor |
| **Blatant** | Silent | No delays |

A preset sets method, timing and mouse options. It leaves triggers, hotbar slots and the display alone. Changing any governed option afterwards shows the preset as *Custom*.

### Settings

**General.** Master switch, technique, whether to return to your held slot, whether to close an inventory the mod opened, and what to do when a screen is already open (work inside it if it shows your inventory, wait, or go silent). The cursor is never moved while the game window is in the background.

**Triggers.** By default only an empty off hand is refilled, so a shield you put there stays. *Replace other items* can be set to *Always*, or to *In danger*: the item is swapped for a totem while your health is low, you are falling far, gliding, or near an end crystal, lit TNT or a creeper, and is put back after things have been calm for a few seconds.

**Timing.** Each of the five delays is one number, the delay you want on average: reaction, between keys, inventory opens, hover, before closing. *Spread* says how far a single delay may stray from its number (none, tight, natural or loose), and the screen shows the range each delay then lands in. *Shape* picks how delays fall inside that range (skewed like real reaction times, bell, or flat). Delays inside one refill share a tempo, so a quick refill is quick throughout, and that tempo drifts between refills instead of jumping. *Slow moments* adds an occasional lapse. *Longest refill* scales all the delays of a refill down to fit a budget.

To change a number, press − or +, scroll over it, or click it and type. A settings file that still stores a delay as a minimum and a maximum is read as their midpoint.

**Mouse.** See below.

**Hotbar.** Keeps a chosen number of spare totems on the hotbar, in the slots you allow, moving them up from the inventory after a pop once a calm period has passed. When the inventory is open for a refill anyway, the restock happens in the same visit.

**Display.** A totem counter (seven positions), an activity marker, a low-totem colour and warning sound.

**Advanced.** How long to wait for the server to confirm a swap, retries, whether any death-protecting item counts as a totem (1.21.2 and later), the update check, and a debug overlay that shows what the engine is doing.

Point at any option in the settings screen to read what it does at the bottom of the window. The preview on the right moves a cursor across an inventory with the settings as they are. Settings are saved to `config/xelautototem.json`. A settings file from XelAutoTotem 1.x is converted on first launch and kept as `xelautototem.json.v1`.

## The mouse

The cursor movement is planned for one job: pointing at an inventory slot of known size, starting from wherever the cursor is (the middle of the window, when the game has just opened the inventory).

- **Where it lands.** Not the centre. The aim point is scattered around it and pulled slightly toward the side the hand arrives from, and always stays clear of the slot's edge.
- **How long it takes.** Fitts's law: time grows with the logarithm of distance over slot size. A far slot costs a little more than a near one, and a larger GUI scale makes every slot quicker to hit.
- **How it gets there.** A fast first movement that covers most of the distance and usually stops slightly short, sometimes past, then a brief hesitation and a small correction. Short hops are a single movement. Speed follows a bell curve that peaks a little before the midpoint.
- **The line it draws.** A gentle arc, bent by a different random amount each time, with a small tremor that fades as the cursor settles.
- **Your hand.** By default your own mouse is shut out while the mod is moving the cursor: movement, clicks and the wheel are not passed to the game, so nothing can knock the cursor off course. The keyboard still works, and the mouse is yours again the moment the mod is done. Turn *Ignore my mouse meanwhile* off and you choose what your movement does instead: blended in (the cursor takes the knock and steers back), ignored, or treated as you taking over, in which case the mod lets go.

- **The pointer on screen.** *Move the real pointer* decides whether the pointer you see travels along. With it off the game is still told where the cursor is, so slots highlight and the swap happens, but your pointer stays where it is.

The path is a function of time, sampled once per frame, so it takes the same time and follows the same line at 40 fps as at 400. Before pressing anything the mod asks the game which slot it considers hovered, and corrects if that is not the one it aimed for.

The Mouse tab has a live preview that runs the real planner with your current settings.

## Compatibility

| Minecraft | Java |
| --- | --- |
| 1.17.1 | 16+ |
| 1.18 – 1.20.4 | 17+ |
| 1.20.5 – 1.21.11 | 21+ |
| 26.1 – 26.3 | 25+ |

The mod is compiled against each of the 33 releases in that range separately. See [verification](project/docs/verification.md) for which of them have also been played through the in-game self-test, and what that test covers.

Built and tested with Fabric Loader 0.20.1. Older loaders back to 0.16 are accepted but have not been tried.

On a Minecraft version the jar does not know (a new release, a snapshot), the mod logs one line and stays off. It never loads code built for a different game.

**Other mods.** The mod's mixins only add a call at the start of a few methods and read a few fields. Any number of mods can do that to the same method, and the build refuses anything that could collide with another mod (the rules are in [architecture](project/docs/architecture.md#mixins)). If another mod removes a place the mod hooks into, the game still starts, the log says which hook is missing, and the mod carries on without it.

Known limits:

- On Wayland the compositor does not let a program move the pointer. The game is still told where the cursor is, so hovering and the swap work, but the pointer you see does not travel.
- Creative and spectator mode are ignored.

## Building

You need JDK 25. Older Minecraft versions are compiled by the same JDK.

```
./gradlew build
```

runs the unit tests and writes `build/libs/XelAutoTotem-<version>.jar`. The first build downloads and prepares all 33 game versions and takes a while; `-Pxat.versions=1.21.11,26.3` limits it to the ones you name.

```
./gradlew :mc-1.21.11:runClient -Pxat.versions=1.21.11     # dev client for one version
python project/scripts/matrix.py                           # play the self-test on one real client per major version
python project/scripts/matrix.py 1.21.11 --cursor          # one version, including the cursor scenarios
python project/scripts/demo.py                             # record the animation at the top of this page again
```

On Windows the self-test runs in the background: no window appears and your pointer is not touched. Add `--visible` to watch it.

How the code is organised, and how to add a Minecraft version, is in [architecture](project/docs/architecture.md).

## License

[MIT](LICENSE)

The settings screen is set in [Manrope](https://github.com/googlefonts/manrope), which ships inside the jar under the [SIL Open Font License](modules/kernel/src/main/resources/assets/xelautototem/fonts/Manrope-OFL.txt).
