package me.vexmc.xelautototem.mc.selftest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import me.vexmc.xelautototem.kernel.XatCore;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Preset;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.engine.TotemEngine.Phase;
import me.vexmc.xelautototem.kernel.port.GamePort;
import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.port.GamePort.Screen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Stages a short scene and records it, for the animation in the README.
 *
 * Runs in place of the scenarios when the self-test is started with
 * {@code -Dxelautototem.selftest.demo=true} (see project/scripts/demo.py). In
 * the world the self-test has just created it:
 *
 * <ol>
 * <li>lays an obsidian floor in front of the player and gives them a kit with
 * a totem in the off hand, one on the hotbar and eight more spread over the
 * inventory, and switches the mod on with the settings it ships with, except
 * that it does not put spare totems back on the hotbar. (With that left on,
 * a visit to the inventory also fetches a spare, and every second refill is
 * a hotbar swap again.);</li>
 * <li>sets an end crystal down next to the player and sets it off, eight
 * times over. The explosions are the game's own, on hard difficulty, and each
 * kills the player but for the totem. The first refill takes the totem on the
 * hotbar. Every one after that goes the long way: open the inventory, move
 * the cursor onto a totem, press swap-hands, close. The first three crystals
 * come unhurried, each a moment after the refill before it. For the last five
 * the mod is put on the Quick preset with the delays of a refill capped, the
 * next crystal is set down while the mod is still busy, and it goes off as
 * soon as the off hand is full and the game will let the player be hurt
 * again;</li>
 * <li>saves the frame on screen about thirty times a second until the last
 * refill is done.</li>
 * </ol>
 *
 * Two things are arranged for the sake of the picture. The player stands
 * between barrier blocks, which cannot be seen, so the blasts do not throw
 * the camera across the floor. And in a background run, where the game never
 * grabs the mouse and so never lets go of it either, the cursor is put in the
 * middle of the window while no screen is open and when one opens. That is
 * where the game's own grab keeps it and where letting go leaves it, so the
 * mod's cursor sets out from where it would in a game somebody is playing.
 *
 * The frames go to the instance's screenshots folder. {@code xat-demo.txt}
 * next to it lists them with the time each was taken and where the cursor
 * was, because the pointer is drawn by the operating system and is in no
 * screenshot; the script that assembles the animation draws it back in.
 *
 * The crystals are set off with the {@code damage} command, so this needs
 * Minecraft 1.19.4 or later.
 */
public final class Demo {
	static final boolean REQUESTED = Boolean.getBoolean("xelautototem.selftest.demo");

	private static final int TICKS_PER_SECOND = 20;
	private static final String TOTEM = "minecraft:totem_of_undying";
	private static final int OFF = GamePort.OFFHAND;
	/** Long enough for the toasts and the chat line that giving items and an advancement cause to fade. */
	private static final int SETTLE_TICKS = 16 * TICKS_PER_SECOND;
	/** Recorded ticks before the first crystal, between a refill and the next crystal, and after the last refill. */
	private static final int LEAD_TICKS = 14;
	private static final int GAP_TICKS = 7;
	private static final int TAIL_TICKS = 36;
	/** A crystal stands this long before it goes off: long enough to be seen. */
	private static final int FUSE_TICKS = 9;
	/** At least this long between two saved frames: every fourth frame of a game running at 120 a second. */
	private static final long FRAME_NANOS = 30_000_000L;
	/** The lawn reaches this many blocks to either side of the player, and this many ahead. */
	private static final int LAWN_ASIDE = 24;
	private static final int LAWN_AHEAD = 44;
	/** And lies this many blocks above where the player was put into the world. */
	private static final int LAWN_LIFT = 4;
	/**
	 * Where the crystals stand, relative to the player, who looks along +z. All
	 * in front, and none more than a block to the side: the barriers shield
	 * the other sides, and a blast from two blocks aside was seen to be
	 * shadowed by the barrier next to the player and do nothing.
	 */
	private static final String[] CRYSTALS = {"~1 ~ ~2", "~-1 ~ ~2", "~ ~ ~3", "~-1 ~ ~3", "~1 ~ ~3", "~ ~ ~2", "~-1 ~ ~2", "~1 ~ ~2"};
	/** The first so many go off unhurried, with the settings as shipped. The rest come as fast as the mod can take them. */
	private static final int SLOW_CRYSTALS = 3;
	/** A rapid crystal stands at least this long, and until the off hand is full again. */
	private static final int RAPID_FUSE_TICKS = 3;
	/**
	 * After a hit the game ignores further damage to a player for ten ticks, so
	 * nothing can pop totems faster than that. Two more here, because the hit
	 * is timed from when this client heard of it and ten was seen to be too few.
	 */
	private static final int HURT_IMMUNITY_TICKS = 12;
	/** The cap on the delays of one refill, in milliseconds, while the rapid crystals go off. */
	private static final int RAPID_BUDGET = 150;
	/** Inventory slots that get a totem: one more than the crystals will use up, at different distances from the middle. */
	private static final int[] TOTEM_SLOTS = {13, 6, 10, 25, 8, 18, 20, 3};

	/** The one being recorded, for {@link #frame()}. */
	private static Demo active;

	private final XatCore core;
	private final GamePort game;
	private final Minecraft mc;
	private final Consumer<String> command;
	private final Settings settings;
	private final List<String> frames = new ArrayList<>();

	private int step;
	private int ticks;
	private boolean recording;
	private long recordingSince;
	private long lastFrame;
	private int popsAtStart;
	private int refillsAtStart;
	private boolean screenWasOpen;

	private int round;
	private int readyTicks;
	private int placedAt = -1;
	private int poppedAt = -HURT_IMMUNITY_TICKS;
	private boolean detonated;
	private int detonatedAt;
	private boolean fastSettings;
	private final List<Long> popMillis = new ArrayList<>();

	Demo(XatCore core, GamePort game, Minecraft mc, Consumer<String> command, Settings base) {
		this.core = core;
		this.game = game;
		this.mc = mc;
		this.command = command;
		// What a new install does, minus the two things that reach outside the
		// scene, and without restocking the hotbar (see the class comment).
		this.settings = base.with(Options.UPDATE_CHECK, false).with(Options.ALERT_SOUND, false).with(Options.RESTOCK, false);
		active = this;
	}

	/** One client tick. Returns null while the scene is running, then "PASS ..." or "FAIL ...". */
	String tick() {
		ticks++;
		switch (step) {
			case 0:
				stage();
				next();
				return null;
			case 1: // the client has seen the kit, and the screen is clear of toasts
				if (ticks > SETTLE_TICKS && is(OFF, Item.TOTEM) && is(8, Item.TOTEM) && is(9 + TOTEM_SLOTS[0], Item.TOTEM) && calm()) {
					// Whatever wandered onto the floor meanwhile.
					command.accept("execute as @e[type=!minecraft:player] at @s run tp @s ~ -300 ~");
					popsAtStart = core.engine().stats().pops();
					refillsAtStart = core.engine().stats().refills();
					recording = true;
					next();
				} else if (ticks > 40 * TICKS_PER_SECOND) {
					return "FAIL the scene never settled: " + describe();
				}
				return null;
			case 2: // a crystal, a pop, a refill; and again
				boolean fast = round >= SLOW_CRYSTALS;
				// The crystals before this one have all been dealt with, for this many ticks.
				readyTicks = refills() >= round && is(OFF, Item.TOTEM) && calm() ? readyTicks + 1 : 0;
				if (fast && !fastSettings && readyTicks > 0) {
					// Only once the last unhurried refill is over.
					fastSettings = true;
					core.settings().set(fastOnes().with(Options.ENABLED, true));
				}
				if (round == CRYSTALS.length) {
					// None left to set off: only the last refill to wait for.
				} else if (placedAt < 0) {
					// Unhurried: a pause after the refill. Rapid: the next crystal is
					// set down while the mod is still busy with the last one.
					boolean due = fast ? round > SLOW_CRYSTALS || readyTicks >= GAP_TICKS
							: readyTicks >= (round == 0 ? LEAD_TICKS : GAP_TICKS);
					if (due) {
						command.accept("execute at @a run summon minecraft:end_crystal " + CRYSTALS[round] + " {ShowBottom:0b}");
						placedAt = ticks;
					}
				} else if (!detonated) {
					// Never before the off hand is full again: that would simply kill
					// the player. And never within half a second of the last hit: for
					// that long the game lets nothing hurt a player twice, and a blast
					// that came sooner was seen to do nothing at all.
					if (ticks - placedAt >= (fast ? RAPID_FUSE_TICKS : FUSE_TICKS) && readyTicks > 0
							&& ticks - poppedAt >= HURT_IMMUNITY_TICKS) {
						command.accept("execute at @a run damage @e[type=minecraft:end_crystal,distance=..8,limit=1,sort=nearest] 1");
						detonated = true;
						detonatedAt = ticks;
					}
				} else if (pops() == round && ticks - detonatedAt > TICKS_PER_SECOND) {
					// It went off and the totem did not pop. Another one.
					placedAt = -1;
					detonated = false;
				} else if (pops() > round) {
					popMillis.add((System.nanoTime() - recordingSince) / 1_000_000);
					poppedAt = ticks;
					round++;
					placedAt = -1;
					detonated = false;
					readyTicks = 0;
				}
				if (round == CRYSTALS.length && readyTicks > 0) {
					next();
				} else if (ticks > 30 * TICKS_PER_SECOND) {
					return "FAIL expected " + CRYSTALS.length + " pops and as many refills: " + describe();
				}
				return null;
			case 3: // a moment of the player alive and well
				if (ticks > TAIL_TICKS) {
					recording = false;
					next();
				}
				return null;
			case 4: // let the last screenshots reach the disk
			default:
				if (ticks < 2 * TICKS_PER_SECOND) {
					return null;
				}
				try {
					writeIndex();
				} catch (IOException e) {
					return "FAIL could not write the frame index: " + e;
				}
				return "PASS " + frames.size() + " frames, " + pops() + " pops, " + refills() + " refills, a pop every "
						+ pace(0, SLOW_CRYSTALS - 1) + " ms at first and every " + pace(SLOW_CRYSTALS, CRYSTALS.length - 1)
						+ " ms at the end";
		}
	}

	private void next() {
		step++;
		ticks = 0;
	}

	/**
	 * The settings for the rapid crystals: the Quick preset, with the delays of
	 * a refill capped. At the pace the mod ships with a refill through the
	 * inventory takes three quarters of a second, and the crystals could come
	 * no faster than that.
	 */
	private Settings fastOnes() {
		return Preset.QUICK.apply(settings).with(Options.BUDGET, RAPID_BUDGET);
	}

	/** Mean time between pops, in milliseconds, from pop number {@code from} to pop number {@code to}. */
	private long pace(int from, int to) {
		return (popMillis.get(to) - popMillis.get(from)) / (to - from);
	}

	// ---- the scene ------------------------------------------------------------------

	private void stage() {
		core.settings().set(settings.with(Options.ENABLED, false));

		// Square to the world, looking south and slightly down, and a little
		// above the ground: a floor cut into a hillside has a cliff around it,
		// one laid over the land has the land behind it.
		run("execute as @a at @s align xyz run tp @s ~0.5 ~" + LAWN_LIFT + " ~0.5 0 5");
		run("execute as @e[type=!minecraft:player] at @s run tp @s ~ -300 ~");
		run("difficulty hard");

		// A lawn, with whatever was there cleared away: wide enough that the
		// edges of the cut are far off. One command may change 32768 blocks,
		// so the air goes in slices.
		for (int z = -8; z <= LAWN_AHEAD; z += 8) {
			run("execute at @a run fill ~-" + LAWN_ASIDE + " ~ ~" + z + " ~" + LAWN_ASIDE + " ~30 ~" + Math.min(z + 7, LAWN_AHEAD)
					+ " minecraft:air");
		}
		run("execute at @a run fill ~-" + LAWN_ASIDE + " ~-2 ~-8 ~" + LAWN_ASIDE + " ~-2 ~" + LAWN_AHEAD + " minecraft:dirt");
		run("execute at @a run fill ~-" + LAWN_ASIDE + " ~-1 ~-8 ~" + LAWN_ASIDE + " ~-1 ~" + LAWN_AHEAD + " minecraft:grass_block");
		// Obsidian where the crystals go off, as far as a blast reaches: an end
		// crystal digs up anything softer, whatever the game rules say.
		run("execute at @a run fill ~-16 ~-1 ~-8 ~16 ~-1 ~20 minecraft:obsidian");
		// Behind, beside and above the player; the front is open.
		run("execute at @a run fill ~-1 ~ ~-1 ~1 ~1 ~-1 minecraft:barrier");
		run("execute at @a run fill ~-1 ~ ~ ~-1 ~1 ~ minecraft:barrier");
		run("execute at @a run fill ~1 ~ ~ ~1 ~1 ~ minecraft:barrier");
		run("execute at @a run fill ~-1 ~2 ~-1 ~1 ~2 ~ minecraft:barrier");

		run("clear @a");
		give("weapon.offhand", TOTEM);
		give("hotbar.0", "minecraft:netherite_sword");
		give("hotbar.1", "minecraft:end_crystal 64");
		give("hotbar.2", "minecraft:obsidian 64");
		give("hotbar.3", "minecraft:golden_apple 16");
		give("hotbar.4", "minecraft:ender_pearl 16");
		give("hotbar.5", "minecraft:experience_bottle 64");
		give("hotbar.6", "minecraft:netherite_pickaxe");
		give("hotbar.7", "minecraft:respawn_anchor 16");
		give("hotbar.8", TOTEM);
		give("inventory.0", "minecraft:end_crystal 64");
		give("inventory.1", "minecraft:obsidian 64");
		give("inventory.9", "minecraft:ender_pearl 16");
		give("inventory.17", "minecraft:experience_bottle 64");
		give("inventory.22", "minecraft:golden_apple 9");
		for (int slot : TOTEM_SLOTS) {
			give("inventory." + slot, TOTEM);
		}

		run("effect clear @a");
		run("effect give @a minecraft:instant_health 1 10 true");
		// The first totem a player ever uses earns an advancement, with a toast
		// and a line in chat. Granted now, both are gone before the recording starts.
		run("advancement grant @a only minecraft:adventure/totem_of_undying");

		core.settings().set(settings.with(Options.ENABLED, true));
	}

	private void run(String line) {
		command.accept(line);
	}

	private void give(String slot, String item) {
		command.accept("item replace entity @a " + slot + " with " + item);
	}

	// ---- recording --------------------------------------------------------------------

	/** Called at the top of every frame, by DemoFrameMixin. The picture of the frame before is complete then. */
	public static void frame() {
		Demo demo = active;
		if (demo != null && demo.recording) {
			demo.capture();
		}
	}

	private void capture() {
		long now = System.nanoTime();
		if (!frames.isEmpty() && now - lastFrame < FRAME_NANOS) {
			return;
		}
		lastFrame = now;
		Screen screen = game.screen();
		boolean open = screen != Screen.NONE;
		// See the class comment. A screen that has just opened counts too: that
		// is the moment the game lets go of the mouse and leaves it in the middle.
		if (SelfTest.BACKGROUND && (open ? !screenWasOpen : core.engine().phase() == Phase.IDLE)) {
			game.moveCursor(mc.getWindow().getScreenWidth() / 2.0, mc.getWindow().getScreenHeight() / 2.0);
		}
		screenWasOpen = open;
		if (frames.isEmpty()) {
			recordingSince = now;
		}
		String name = String.format(Locale.ROOT, "xat-demo-%04d.png", frames.size());
		TestShots.take(mc, name);
		long millis = (now - recordingSince) / 1_000_000;
		frames.add(String.format(Locale.ROOT, "frame=%s %d %s %.1f %.1f", name, millis, screen, game.cursorX(), game.cursorY()));
	}

	private void writeIndex() throws IOException {
		List<String> lines = new ArrayList<>();
		lines.add("window=" + mc.getWindow().getScreenWidth() + "x" + mc.getWindow().getScreenHeight());
		lines.addAll(frames);
		Path file = FabricLoader.getInstance().getGameDir().resolve("xat-demo.txt");
		Files.write(file, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
	}

	// ---- what the client sees -----------------------------------------------------------

	private boolean is(int index, Item item) {
		return game.itemAt(index) == item;
	}

	private boolean calm() {
		return core.engine().phase() == Phase.IDLE && game.screen() == Screen.NONE && game.carried() == Item.EMPTY;
	}

	private int pops() {
		return core.engine().stats().pops() - popsAtStart;
	}

	private int refills() {
		return core.engine().stats().refills() - refillsAtStart;
	}

	private String describe() {
		return "step=" + step + " round=" + round + " pops=" + pops() + " refills=" + refills() + " phase=" + core.engine().phase()
				+ " detail='" + core.engine().detail() + "' screen=" + game.screen() + " offhand=" + game.itemAt(OFF)
				+ " totems=" + core.engine().totems() + " health=" + (game.inWorld() ? game.effectiveHealth() : -1)
				+ " trace " + core.engine().trace();
	}
}
