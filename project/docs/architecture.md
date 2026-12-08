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
  scripts/              matrix runner, API explorer, matrix updater, demo recorder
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

The adapter implements `GamePort` and `Canvas` against Minecraft, forwards the game's events to the kernel, and comes with the mixins (see [Mixins](#mixins) for the rules they follow).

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

A seam folder can hold a mixin as well as a helper class (see `click`). Mixins go in the package `me.vexmc.xelautototem.mixin`, next to `mc`, not inside it. The list of mixins of each version is generated from the mixin classes that ended up in its sources.

### Bootstrap

Fabric Loader knows three things about the mod, all in the bootstrap: the client entrypoint, the Mod Menu entrypoint, and one mixin config, `xelautototem.mixins.json`, which names a plugin and no mixins.

At launch `AdapterResolver` reads the game version from the loader and looks it up in `xelautototem.adapters.properties`, an index written by the build. That gives an adapter id and the names of that adapter's mixins.

- `MixinGate`, the plugin of the mixin config, hands Mixin those names when Mixin asks the plugin for additional mixins. The mixins of the other adapters are never named, so Mixin never reads them.
- `Bootstrap` loads `me.vexmc.xelautototem.mc.<id>.McEntry` and starts it.

If the version is not in the index the mod logs one line and does nothing. If the adapter throws while starting, that is logged and the mod stays off. It never takes the game down.

## Mixins

Mixins from every installed mod are merged into the same game classes, so this is where mods break each other. The mod is built so that it cannot be either side of such a break, and the build checks it.

### What went wrong in 2.0.0

2.0.0 had one mixin config per adapter and registered the right one at run time, by calling `Mixins.addConfiguration` from the plugin's `onLoad`. Mixin calls `onLoad` while it is walking its list of configs, and adding to a list that is being walked makes Java throw. It only throws if there is a next element, that is, if some other mod's config comes after this one. Fabric Loader orders configs by mod id, and in every test nothing sorted after `xelautototem`, so everything passed. With any mod installed whose id sorts later and which has mixins of its own, the game died before the window opened, and the crash report named whichever class happened to be loading ([issue #3](https://github.com/owengregson/XelAutoTotem/issues/3)).

The fix is not to reach into Mixin at all. A config plugin has a method for exactly this job, `getMixins()`, and that is all `MixinGate` uses.

### The rules

`buildSrc/…/MixinPolicy.groovy` checks these against the compiled classes whenever the jar is assembled, and the build fails with the list of what broke them.

1. **Only `@Inject`, `@Accessor` and `@Invoker`.** Any number of mods can inject at the same place. A redirect, an overwrite or a modified constant or argument claims a piece of a method for one mod, and the second mod to claim it fails.
2. **Injections only at `HEAD`, `RETURN` or `TAIL`.** Every method has those, whatever another mod has done to its body. A point inside the body (a particular call, a field access) is gone as soon as someone redirects or removes it.
3. **No captured locals, and no injection is demanded.** The config has `"required": false` and `defaultRequire: 0`. If a hook cannot be installed the game starts anyway.
4. **Nothing added to a game class can clash by name.** Every member is called `xelautototem$…`, hooks are private, and mixins add no fields, no interfaces and no static initialiser.
5. **A hook is a one-line call into the mod.** It touches nothing but the mod's own classes (see `Hooks`), so what the mod does never runs as part of somebody else's rewritten method body.
6. **Mixins live in a package of their own.** Mixin refuses to load an ordinary class from a mixin package, so `me.vexmc.xelautototem.mixin` holds mixins only, and each adapter lists exactly the ones it has.
7. **Outside the mixins, the only Mixin API used is the config plugin interface.** No configs registered at run time, no global Mixin settings changed. Both act on every mod's mixins, not just this mod's.
8. **One config, with its own refmap.** A config that names no refmap makes Mixin read `mixin.refmap.json`, which can be another mod's file. Ours names `xelautototem.refmap.json`, which is empty because Loom writes the remapped names into the classes.

To allow something the rules forbid, change the rule in `MixinPolicy` and write down why it cannot collide.

### When a hook is missing

Rule 3 means a hook can be missing without anything crashing, so the mod has to notice by itself.

- `MixinReport` (bootstrap) is told by `MixinGate` each time one of the mixins has been applied. It then looks through the game class for a call to each hook the mixin should have added. A hook nobody calls is a problem, and the adapter logs it: `could not install the hook 'frame' of MinecraftMixin in net.minecraft.client.Minecraft; another mod has probably changed that part of the game`.
- The frame hook is the one the cursor movement depends on. If no frame has been reported for a second of ticks, `Hooks.tick()` (driven by Fabric API's tick event, which is not one of our mixins) treats each tick as a frame.
- Without the pop hook the engine still sees the off hand empty a moment later. Without the mouse hooks the capture does not hold the player's mouse off.
- If Mixin never loaded the config at all, `Bootstrap` does not start the adapter.

### Testing it

Two do-nothing mods, `aaa-xat-neighbour` and `zzz-xat-neighbour` (`buildSrc/…/NeighbourMod.groovy`), are installed in every self-test instance. Each has a mixin config, so ours is never the first or the last one Mixin handles. The self-test fails if they are missing, if any mixin whose target is loaded was not applied, if `MixinReport` has a problem, or if the frame hook was never called.

## The universal jar

Each entry of `project/support-matrix.json` becomes a Gradle project, `:mc-<version>`, which compiles `shared/` plus its selection of seams against exactly that version of Minecraft and Fabric API. Every one of them produces the same package, `me.vexmc.xelautototem.mc`.

`./gradlew universalJar` (`buildSrc/…/UniversalJar.groovy`) then:

1. takes the kernel and bootstrap jars as they are;
2. takes each version's adapter jar, already remapped by Loom where needed;
3. groups versions whose adapter came out byte-for-byte identical, which is most patch releases;
4. checks every class against the mixin rules (see [Mixins](#mixins)) and stops if any is broken;
5. relocates each distinct adapter to `me.vexmc.xelautototem.mc.<id>` with ASM, and its mixins to `me.vexmc.xelautototem.mixin.<id>`, marking the mixin classes as Java 16 class files (the one mixin config declares one compatibility level, `JAVA_16`, and the rules keep mixins to code that is the same bytes at any level);
6. writes the index: which adapter serves which version, and which mixins each adapter has.

33 versions currently come out as 16 adapters in about 650 KiB.

Compiling against every version means there are no compatibility claims to get wrong: if 1.20.3 needs something 1.20.2 does not, the 1.20.3 project fails to compile. Deduplicating afterwards is safe by construction, because it only ever merges identical bytes.

`./gradlew selfTestJar` builds the same jar with the tester left in. The release jar has it stripped, classes and mixin names both.

## Verifying

Three layers, cheapest first.

1. **Kernel tests** (`./gradlew :kernel:check`). The engine against the simulated game, the mouse model's statistics, timing distributions, settings round trips, and both settings screens driven with clicks and keys through a recording canvas.
2. **Compilation of every version** (`./gradlew build`).
3. **The in-game matrix** (`python project/scripts/matrix.py`). By default it covers the newest release of each major line (1.17.1, 1.18.2, 1.19.4, 1.20.6, 1.21.11, 26.3); `--all` covers every version. It launches the real game for each version through Loom's production run (plain Fabric Loader, the universal jar in the mods folder), where the tester opens the settings screen, creates a world, arranges inventories with server commands, pops real totems, and checks what the mod did. Results are written with a nonce the runner generated for that launch, and only a result carrying that nonce counts.

`--cursor` adds the scenarios that move the real mouse pointer. They need the game window to stay focused.

See [verification.md](verification.md) for the current results.

The animation in the README is made the same way. `python project/scripts/demo.py` launches the game as the matrix does, and the tester plays one staged scene in place of the scenarios (class `Demo`: eight end crystals going off next to the player, a totem popped by each; three at an easy pace with the settings as shipped, then five as fast as the mod refills on the Quick preset) and saves the frame on screen about thirty times a second. `DemoGif.java` then writes the GIF. It is not a test: it passes when eight totems popped and eight were replaced, and what it is for is the picture. It needs Minecraft 1.19.4 or later, for the command that sets a crystal off.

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
