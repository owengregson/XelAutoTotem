# Verification

What has been checked, how, and what has not. Last updated 2026-12-06 for 2.0.1; the sections from "Results for 2.0.0" on describe 2.0.0 and are kept as they were.

## What each layer proves

| Layer | Command | Proves |
| --- | --- | --- |
| Kernel tests | `./gradlew :kernel:check` | The engine, timing, mouse model, settings and both settings screens behave as specified against a simulated game. 138 tests. |
| Compilation | `./gradlew build` | The adapter compiles against every one of the 33 supported versions and their Fabric API, and every mixin keeps to the rules that stop it colliding with other mods (`MixinPolicy`, see [architecture](architecture.md#mixins)). |
| In-game self-test | `python project/scripts/matrix.py` | On a real client with the shipped jar: the right adapter loads, the mixins apply, the settings screen draws, Mod Menu reaches it, and the scenarios below end the way they should. |

## The in-game scenarios

Each one arranges the inventory with server commands in a freshly created single-player world, switches the mod on with particular settings, and waits for the outcome.

| Scenario | What it checks |
| --- | --- |
| `pop-hotbar` | A real lethal hit pops the off-hand totem; the pop is detected; a hotbar totem is swapped in; the held slot is restored |
| `pop-silent` | The same pop, answered with a silent container click |
| `restock-silent` | A spare totem is moved from the inventory to the hotbar |
| `danger-swap` | A shield is traded for a totem while in danger and lands where the totem was |
| `hover-swap` | Inventory opens, cursor travels to the totem, swap key, inventory closes |
| `click-and-place` | Totem carried to the off-hand slot, displaced shield put down |
| `through-hotbar` | Totem number-keyed to the hotbar, inventory closed, swapped in by hand |
| `capture-holds` | With the mouse capture on, cursor events injected as if from the player's hand do not disturb the refill |
| `yield-lets-go` | With the capture off and the yield policy, the same events make the mod let go |
| `restock-cursor` | Inventory opens and a spare totem is number-keyed onto the hotbar |

The last six move the real pointer and only run with `--cursor`.

Every run, boot-only ones included, also ends with two checks that are not scenarios:

| Check | What it checks |
| --- | --- |
| `neighbours` | The two do-nothing mods the runner installs are loaded. Each has a mixin config, one sorting before this mod's and one after, so this mod's config is neither the first nor the last one Mixin handles. A run without them fails. |
| `mixins` | Every mixin whose target class has been loaded was applied, the game class really calls every hook (`MixinReport`), and the frame hook was called. |

## Results for 2.0.1

2.0.1 changes how the mixins reach Mixin and nothing about what the mod does (see [What went wrong in 2.0.0](architecture.md#what-went-wrong-in-200)). Same machine as below, all runs in the background, with the final jar, on 2026-12-06.

| What was run | Result |
| --- | --- |
| The 2.0.0 code with the two neighbour mods, on 26.3 | Crashed before the window opened with the `ConcurrentModificationException` of issue #3, same stack trace |
| All ten scenarios, on 1.17.1, 1.18.2, 1.19.4, 1.20.6, 1.21.11 and 26.3 | All pass, `neighbours` and `mixins` included |
| Boot-only (settings screen, a click, Mod Menu, `neighbours`, `mixins`), on all 33 versions | All pass |
| A hook written to target a method that does not exist, on 26.3 | The game started, the log named the hook, and the run failed on `mixins` as it should |
| A mixin written to break the rules (a redirect, an injection inside a method body, a field, an unprefixed name) | The build refused it and listed each broken rule |

The last two were temporary files, removed again.

Not checked for 2.0.1:

- Real mods as neighbours. The neighbours are empty configs; they reproduce the crash of issue #3 exactly, but nothing was run next to Sodium, ModernFix or the reporter's 80-mod instance.
- What the mod does when a hook is really missing. That the game starts and the log says so was seen; the stand-in for the frame hook (`Hooks.tick`) has never run, because the frame hook has never been missing.
- Fabric Loader older than 0.20.1, as before.
- The dev run (`runClient`), as before. It reads its list of mixins from a different file than the shipped jar does.

## Results for 2.0.0

Machine: Windows 11, RTX 4090, Fabric Loader 0.20.1. Java 17 for 1.17.1 to 1.20.4, 21 for 1.20.5 to 1.21.11, 25 for 26.x.

| Minecraft | Compiled | Played in game |
| --- | --- | --- |
| 1.17.1 | yes | all scenarios pass, with the final build |
| 1.18 – 1.21.5 (21 versions) | yes | all scenarios pass, with the build before the mouse capture was added |
| 1.21.6 – 1.21.10 | yes | not played |
| 1.21.11 | yes | all scenarios pass, with the final build |
| 26.1, 26.1.1, 26.1.2, 26.2 | yes | not played |
| 26.3 | yes | all scenarios pass, with the final build (see the note on launch crashes) |

"The build before the mouse capture was added" means those versions ran every scenario except `capture-holds` and `yield-lets-go`. The capture is one shared mixin plus a two-variant seam, both of which the three final-build versions cover (1.17.1 and 1.21.11 take one variant each; 26.3 takes the newer one).

## The painted settings screen

Added after the table above was filled in, and checked separately on 2026-11-30.

The screen is painted in the kernel and shown by the game as one texture, so there are two things to check: that the picture is right, and that each version shows it unchanged.

- **The picture.** `./gradlew :kernel:cardPreview` writes it to PNG for every section and at six window sizes from 640×360 to 3840×2160. `CardUiTest` (19 tests) clicks through it: steppers, holding a stepper, typing a number, Escape and click-away during typing, the wheel, presets, the rail, a switch, a dropdown list, Reset, Done, and the fall-back to the plain screen when showing the picture throws.
- **Each version showing it.** The self-test now opens the screen, waits for it to settle, and has the game save a screenshot with its own screenshot code. It fails if the plain screen was shown instead. Five variants of the drawing call exist (`blits` seam) and two of texture creation (`textures` seam); one version of each was run and its screenshot looked at:

| Minecraft | Drawing variant | Texture variant | Screenshot correct |
| --- | --- | --- | --- |
| 1.17.1, 1.19.4 | PoseStack | old | yes |
| 1.20.6 | GuiGraphics | old | yes |
| 1.21.4 | GuiGraphics with a render type | old | yes |
| 1.21.5 | GuiGraphics with a render type | labelled | yes |
| 1.21.11 | GuiGraphics, 2D matrices | labelled | yes |
| 26.3 | GuiGraphicsExtractor | labelled | yes |

The same change replaced each delay's minimum and maximum with one typical value and a shared spread. With the final jar the full run, cursor scenarios included, passed on 26.3 (all ten scenarios). The other versions in this table ran boot-only with it, so on them the new timing has only the kernel tests behind it.

"Correct" means the same as the kernel's own PNG: colours (a red/blue swap would turn the gold blue), sharp text (no scaling), and the window where it should be. These were boot-only runs at 854×480. Nothing was checked by hand with a real mouse, and no other window size was run in game.

Not checked: macOS and Linux (the painting uses `java.awt` in headless mode, which Minecraft switches on at start-up, but only Windows was run), and a Java runtime without the desktop module, where the plain screen should take over.

## Running it without being disturbed

On Windows the matrix runs in the background unless `--visible` is given. Three things together make that work, and each was found to be necessary the hard way:

1. **A hidden desktop** (`project/scripts/background.py`). The game is started on a second Windows desktop, so its window is never drawn and never takes focus. Gradle is run with `--no-daemon` so that the game inherits that desktop.
2. **The real pointer is left alone.** There is one pointer per session, and a program on a hidden desktop can still move it. Background runs switch the mod's *Move the real pointer* setting off; the mod then only tells the game where the cursor is.
3. **The game never grabs the mouse.** In a world with no screen open the game confines the pointer to its window and recentres it every frame, and that too acts on the whole session. A self-test mixin cancels the grab in background runs.

With all three in place a full cursor run on 1.21.11 was sampled ten times a second for pointer confinement: 0 of 346 samples.

A background run does not exercise the operating-system call that moves the visible pointer. `--visible` does.

## Bugs the self-test missed at first, and why

Recorded because each one changed what the test does.

- **Clicks did nothing in the settings screen on 26.3.** 26.3 renumbered the mouse buttons (left is 1, not 0). The test had been switching tabs by calling the kernel, not by clicking. It now moves the cursor onto Done and delivers a real left-button event for the running version (`settings-click`).
- **Mod Menu rejected the mod's entry.** The loader checks the declared type of the entrypoint field, which was `Object`. The test had asked the loader for the entry as a plain object, which succeeds regardless. It now asks for it typed as `ModMenuApi`, exactly as Mod Menu does.
- **The game crashed at launch next to other mods (2.0.0, issue #3).** The mod added a mixin config while Mixin was walking its list of configs, which only fails when another mod's config comes later in that list. The test instance held Fabric API and Mod Menu, whose ids all sort before `xelautototem`, so ours was always last. The instance now always holds a mod on either side, and the test fails without them.

## Things to know about these results

**The cursor scenarios ran on a locked desktop.** The machine was on the Windows lock screen for the whole session. In that state the operating system does not deliver mouse-move events to any window, so the game never hears back about a cursor warp. That is how it was found that the adapter must tell the game about each move itself (the `mousefeed` seam), and it means the runs above exercised that path. The ordinary case, where the operating system also echoes each move back a frame or two later, is covered in the kernel tests (reporting delays of 0 to 5 frames, at 30 to 500 fps) but has not been watched on a live, unlocked desktop. Run `python project/scripts/matrix.py 1.21.11 --cursor` once with the game window focused to see it.

**26.3 crashes at launch on this machine without any mods.** 26.3 is the first release built on SDL instead of GLFW. Here it dies with a native access violation (0xC0000005, no JVM crash log) about a second after the window appears, during the first resource load. Measured over 15 launches:

| Configuration | Crashed |
| --- | --- |
| Fabric API only, this mod not installed | 4 of 5 |
| This mod installed and active | 1 of 5 |
| This mod installed but switched off (`-Dxelautototem.disabled=true`) | 5 of 5 |

The crash does not depend on the mod, and it was not the game's fault either. Mojang's launcher metadata for 26.3 lists JVM arguments that earlier versions did not need, among them `-XX:StackShadowPages=32`, which reserves more stack for native code. Loom's run tasks do not pass a version's JVM arguments, so every launch counted above ran without it and overflowed its stack inside native code. Windows' crash records agree: each fault was in `jvm.dll` or in JIT-compiled code, at a different address every time. Switching off GraalVM's compiler made no difference (4 of 5 still crashed), which ruled the runtime out.

`gradle/adapter.gradle` now reads each version's JVM arguments from the cached metadata and passes them to `prodClient` and `runClient`. The first launch after that change started normally. That is one launch against a crash rate of about four in five before, so it is strong support, not proof.

The matrix runner still retries a launch that dies with a native access violation before the self-test has written anything, and says in its report how many launches it took. The 26.3 result in the table above came from the fourth launch, before this fix.

**Not verified at all:**

- Fabric Loader versions older than 0.20.1.
- Lunar Client. The mod uses few mixins and only standard Fabric API events, but it has not been run there.
- macOS and Linux. On Wayland the pointer cannot be warped by any program; the game is still told where the cursor is.
- Multiplayer servers. Every scenario ran against the integrated server, which has no latency and no plugins.
- The dev run (`runClient`). Only production runs were launched.
