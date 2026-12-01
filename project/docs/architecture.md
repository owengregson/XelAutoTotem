# Architecture

XelAutoTotem ships as one jar that runs on every Minecraft release from 1.17.1 to 26.3. This document explains how the code is laid out to make that possible, and what to do when Minecraft changes.

## The three parts

```
modules/
  kernel/      plain Java. Everything the mod decides. No Minecraft, no Fabric.
  bootstrap/   the only code Fabric Loader is told about. Picks the adapter.
  adapter/     the Minecraft-facing half, compiled once per game version.
    shared/      code that compiles unchanged on every version
    seams/       code that differs, one folder per API change
  tester/      the in-game self-test. Built like the adapter, stripped from releases.
project/
  support-matrix.json   the list of supported versions. Everything derives from it.
  scripts/              matrix runner, API explorer, matrix updater
  docs/
versions/      generated: one Gradle project per matrix entry (git-ignored)
```

### Kernel

The kernel is the mod. It holds the settings, the timing and mouse models, the engine that decides when a totem is needed and carries the refill out, and the settings screen and HUD.

It never sees Minecraft. It sees two interfaces:

- `GamePort` is the game: what is in which inventory slot, which screen is open, where the cursor is; select a hotbar slot, press swap-hands, open the inventory, move the cursor, press a key over a slot.
- `Canvas` is a drawing surface: fill a rectangle, draw a line of text, clip, and show a picture the kernel has painted (`PixelImage`).

The settings screen is that picture. `ui/card/CardUi` paints the whole window each frame with the JDK's own 2D graphics (`java.awt`, headless), which is where its rounded corners, gradients, shadows and smooth text come from, and hands the canvas one image to show pixel for pixel. The typeface, Manrope, is in the kernel's resources. Nothing about the look depends on the Minecraft version; an adapter only uploads a texture and draws it. Painting takes about 3 ms at 1280×720 and 6 ms at 1920×1080, and is skipped for a frame that follows the last one by under 8 ms with no input.

`ui/PlainUi` is the same screen drawn with `fill` and `text` only. `ConfigUi` shows it when the canvas cannot show pictures or when painting throws (a Java runtime without the desktop classes, for one), and keeps to it for the rest of the session.

Because of that, one copy of the kernel serves all 33 versions, and it is tested without starting the game. `FakeGame` in the test sources implements `GamePort` with the rules of the vanilla client that decide whether a refill works: a held-slot change reaches the server one tick later than a swap-hands press sent in the same tick; swap-hands outside a screen is not predicted by the client; the game reports the cursor a frame or two late. It throws if the engine ever does something a player could not.

`./gradlew :kernel:check` fails if any kernel class references Minecraft, Fabric, Mixin or LWJGL.

The kernel is compiled for Java 16, the level of the oldest supported game.

### Adapter

The adapter implements `GamePort` and `Canvas` against Minecraft, forwards the game's events to the kernel, and contains the mixins.

Mojang's own names are used everywhere. For obfuscated versions (up to 1.21.11) Loom maps them; 26.1 and later are not obfuscated.

Most of the adapter is the same source on every version and lives in `shared/`. Where Minecraft's API changed, the differing code lives in a **seam**.

### Seams

A seam is a small class with one job, and a folder per version at which that job's implementation changed:

```
seams/hotbar/1.17.1/…/seam/Hotbar.java     inventory.selected is a public field
seams/hotbar/1.21.5/…/seam/Hotbar.java     getSelectedSlot() / setSelectedSlot()
```

The folder name is the first version that implementation applies to. When building for a given Minecraft version, each seam contributes the newest folder that is not newer than that version. `Hotbar` for 1.20.1 comes from `1.17.1/`; for 1.21.8 from `1.21.5/`.

Every variant of a seam declares the same class with the same methods, so shared code calls `Hotbar.selected(inventory)` and is compiled against whichever one was picked. There is no preprocessor, no reflection and no runtime version check.

The current seams:

| Seam | What it hides | Changes at |
| --- | --- | --- |
| `text` | making a chat component from a string | 1.19 |
| `canvas` | PoseStack, GuiGraphics, GuiGraphicsExtractor | 1.20, 26.1 |
| `blits` | drawing the settings-screen texture pixel for pixel | 1.20, 1.21.2, 1.21.6, 26.1 |
| `textures` | creating a texture the mod fills (a label became mandatory) | 1.21.5 |
| `screenrender` | how a screen draws, and the automatic background | 1.20, 1.20.2, 26.1 |
| `screeninput` | mouse and key callbacks of a screen | 1.20.2, 1.21.9 |
| `screens` | reading and setting the current screen | 26.2 |
| `hotbar` | the held slot | 1.21.5 |
| `totem` | what counts as a totem (death-protection component) | 1.21.2 |
| `click` | container clicks, `ClickType` vs `ContainerInput`; the screen accessor mixin | 26.1 |
| `messages` | action bar and chat messages | 26.1 |
| `threats` | the TNT minecart class | 1.21.11 |
| `ids` | `ResourceLocation` vs `Identifier` | 1.21, 1.21.11 |
| `keys` | registering key mappings and their category | 1.21.9, 26.1 |
| `hud` | `HudRenderCallback` vs `HudElementRegistry` | 1.21.6 |
| `window` | the native window handle | 1.21.9 |
| `cursor` | warping the pointer: GLFW, then SDL | 26.3 |
| `mousefeed` | telling the game the cursor moved | 26.3 |
| `mousebuttons` | the mixin that drops the player's clicks during a capture (`onPress` vs `onButton`) | 1.21.9 |

A seam folder can hold a mixin as well as a helper class (see `click`). The mixin config of each version is generated from the mixin classes that ended up in its sources.

### Bootstrap

Fabric Loader knows three things about the mod, all in the bootstrap: the client entrypoint, the Mod Menu entrypoint, and one empty mixin config with a plugin.

At launch `AdapterResolver` reads the game version from the loader and looks it up in `xelautototem.adapters.properties`, an index written by the build. That gives an adapter id.

- `MixinGate`, the plugin of the empty mixin config, registers the mixin config of that adapter. Configs for other versions are never parsed.
- `Bootstrap` loads `me.vexmc.xelautototem.mc.<id>.McEntry` and starts it.

If the version is not in the index the mod logs one line and does nothing. If the adapter throws while starting, that is logged and the mod stays off. It never takes the game down.

## The universal jar

Each entry of `project/support-matrix.json` becomes a Gradle project, `:mc-<version>`, which compiles `shared/` plus its selection of seams against exactly that version of Minecraft and Fabric API. Every one of them produces the same package, `me.vexmc.xelautototem.mc`.

`./gradlew universalJar` (`buildSrc/…/UniversalJar.groovy`) then:

1. takes the kernel and bootstrap jars as they are;
2. takes each version's adapter jar, already remapped by Loom where needed;
3. groups versions whose adapter came out byte-for-byte identical, which is most patch releases;
4. relocates each distinct adapter to `me.vexmc.xelautototem.mc.<id>` with ASM, and its mixin config with it;
5. writes the version-to-adapter index.

33 versions currently come out as 16 adapters in about 650 KiB.

Compiling against every version means there are no compatibility claims to get wrong: if 1.20.3 needs something 1.20.2 does not, the 1.20.3 project fails to compile. Deduplicating afterwards is safe by construction, because it only ever merges identical bytes.

`./gradlew selfTestJar` builds the same jar with the tester left in. The release jar has it stripped, classes and mixin entries both.

## Verifying

Three layers, cheapest first.

1. **Kernel tests** (`./gradlew :kernel:check`). The engine against the simulated game, the mouse model's statistics, timing distributions, settings round trips, and both settings screens driven with clicks and keys through a recording canvas.
2. **Compilation of every version** (`./gradlew build`).
3. **The in-game matrix** (`python project/scripts/matrix.py`). By default it covers the newest release of each major line (1.17.1, 1.18.2, 1.19.4, 1.20.6, 1.21.11, 26.3); `--all` covers every version. It launches the real game for each version through Loom's production run (plain Fabric Loader, the universal jar in the mods folder), where the tester opens the settings screen, creates a world, arranges inventories with server commands, pops real totems, and checks what the mod did. Results are written with a nonce the runner generated for that launch, and only a result carrying that nonce counts.

`--cursor` adds the scenarios that move the real mouse pointer. They need the game window to stay focused.

See [verification.md](verification.md) for the current results.

## Working on it

### Looking at Minecraft's API

Do not trust memory for what a method is called on some version. `project/scripts/mcapi.py` reads it from the jars Loom has cached:

```
python project/scripts/mcapi.py grep net.minecraft.world.entity.player.Inventory "selected|getSelectedSlot"
```

prints the matching members on every supported version, grouped by the versions that agree. The boundaries between groups are where a seam needs a new folder.

### When a new Minecraft version comes out

1. `python project/scripts/update-matrix.py` adds it to the matrix with its Java level and the current Fabric API and Mod Menu builds.
2. `./gradlew :mc-<new>:compileJava -Pxat.versions=<new>`.
3. If it compiles, run the matrix for it and you are done.
4. If not, each error names an API that changed. Find the seam that owns it (or make one, if shared code used the API directly) and add a folder named after the new version with the new implementation. Older versions keep using the older folder.

### Adding a seam

When shared code needs something that differs between versions:

1. Move the differing lines into a static method on a new class in `seams/<name>/1.17.1/…/seam/`.
2. Add a folder for each version where the implementation has to change.
3. Call it from shared code.

Keep seams narrow. A seam should hide one API difference, not a feature.

### Changing the settings screen or HUD

Both are drawn by the kernel, so they can be rendered without the game:

```
./gradlew :kernel:cardPreview
```

writes a PNG of every section of the painted settings screen to `modules/kernel/build/card-preview`, at several window sizes, and prints how long a frame took to paint. The images are what the game shows, pixel for pixel, because the game shows the same picture.

```
./gradlew :kernel:uiPreview
```

does the same for the plain screen, the HUD at each anchor and a plot of planned mouse paths, into `modules/kernel/build/ui-preview`.

Adding an option means adding it to `Options.java`. The settings file, both screens and the reset buttons pick it up from there. In the painted screen it appears in a card named *More* until it is listed in one of the groups at the top of `CardUi`.

`CardUi` works in the design's units, with the window 1040 by 576, and is scaled as a whole. `CardUiTest` clicks at those coordinates, so moving a control means moving its test.

### Useful Gradle properties

| Property | Effect |
| --- | --- |
| `-Pxat.versions=1.21.11,26.3` | only configure these versions |
| `-Pxat.selftest=<nonce>` | `prodClient` runs the self-test from the verification jar |
| `-Pxat.selftest.cursor=1` | include cursor scenarios |
| `-Pxat.baseline=1` | `prodClient` without this mod, to tell a game fault from a mod fault |
| `-Pxat.jvmArgs="…"` | extra JVM arguments for `prodClient` |

Runtime switches: `-Dxelautototem.disabled=true` keeps the mod from loading anything; `-Dxelautototem.adapter=<id>` forces an adapter on a version that is not in the index.
