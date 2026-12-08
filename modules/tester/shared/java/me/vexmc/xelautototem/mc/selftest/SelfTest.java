package me.vexmc.xelautototem.mc.selftest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import me.vexmc.xelautototem.kernel.XatCore;
import me.vexmc.xelautototem.kernel.config.Choices.InventoryMethod;
import me.vexmc.xelautototem.kernel.config.Choices.ReplacePolicy;
import me.vexmc.xelautototem.kernel.config.Choices.UserInput;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Preset;
import me.vexmc.xelautototem.kernel.config.Section;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.engine.TotemEngine.Phase;
import me.vexmc.xelautototem.kernel.port.GamePort;
import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.port.GamePort.Screen;
import me.vexmc.xelautototem.kernel.ui.ConfigUi;
import me.vexmc.xelautototem.bootstrap.MixinReport;
import me.vexmc.xelautototem.mc.Hooks;
import me.vexmc.xelautototem.mc.XatScreen;
import me.vexmc.xelautototem.mixin.selftest.CreateWorldScreenInvoker;
import me.vexmc.xelautototem.mc.seam.MouseFeed;
import me.vexmc.xelautototem.mc.seam.Screens;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.server.IntegratedServer;

/**
 * Plays the game to check the mod, then quits.
 *
 * Started only when the JVM is given {@code -Dxelautototem.selftest=<nonce>},
 * and only present in the verification build of the jar. It:
 *
 * <ol>
 * <li>waits for the title screen, opens the settings screen and draws every
 * tab of it;</li>
 * <li>creates a new single-player world through the game's own create-world
 * screen;</li>
 * <li>runs a series of scenarios in it. Each one arranges the inventory with
 * server commands, switches the mod on with particular settings, provokes a
 * need for a totem (usually a real, lethal hit that pops one) and waits for
 * the mod to have dealt with it;</li>
 * <li>writes every result, with the nonce it was started with, to
 * {@code xat-selftest.txt} in the game directory.</li>
 * </ol>
 *
 * The nonce is what makes a result trustworthy: whoever launched the game
 * accepts the file only if it carries the nonce of that launch, so a file
 * left over from an earlier run can never pass for this one.
 */
public final class SelfTest {
	private static final Logger LOGGER = LogManager.getLogger("XelAutoTotem/SelfTest");
	private static final int TICKS_PER_SECOND = 20;
	/** True for a run that must not disturb whoever is at the computer. Also read by MouseGrabMixin. */
	public static final boolean BACKGROUND = Boolean.getBoolean("xelautototem.selftest.background");
	/** The do-nothing mods the runner installs on either side of this one (see xat.NeighbourMod in the build). */
	private static final String[] NEIGHBOURS = {"aaa-xat-neighbour", "zzz-xat-neighbour"};

	private final XatCore core;
	private final GamePort game;
	private final String nonce;
	private final boolean withCursor = Boolean.getBoolean("xelautototem.selftest.cursor");
	private final boolean bootOnly = Boolean.getBoolean("xelautototem.selftest.bootOnly");
	/**
	 * False for a background run. The pointer is shared by the whole session, so
	 * a test that must not disturb whoever is at the computer leaves it alone
	 * and relies on the game being told where the cursor is.
	 */
	private final boolean movePointer = !BACKGROUND;
	private final Minecraft mc = Minecraft.getInstance();
	private final List<String> results = new ArrayList<>();
	private final Settings original;

	private enum Stage {
		WAIT_TITLE, CONFIG_SCREEN, CONFIG_CLICK, OPEN_CREATE, WAIT_CREATE, WAIT_WORLD, PREPARE_WORLD, SCENARIOS, DONE
	}

	private Stage stage = Stage.WAIT_TITLE;
	private int ticks;
	private int stageTicks;
	private int inWorldTicks;
	private boolean failed;
	private boolean finished;
	private boolean joinedWorld;

	private XatScreen configScreen;
	private int tabIndex;
	private int framesAtTabSwitch;
	private boolean pictureAsked;
	private boolean pictureTaken;
	private int pictureTick;

	private final List<Scenario> scenarios = new ArrayList<>();
	private int scenarioIndex;
	private int scenarioStep;
	private int scenarioTicks;
	private long scenarioStarted;
	private boolean sawInventory;
	private boolean reportedAbort;
	private int popsBefore;
	private int refillsBefore;
	private Demo demo;

	private SelfTest(XatCore core, GamePort game, String nonce) {
		this.core = core;
		this.game = game;
		this.nonce = nonce;
		this.original = core.settings().get().with(Options.MOUSE_POINTER, movePointer);
		core.settings().set(original);
	}

	/** Called by the adapter, by name. */
	public static void start(XatCore core, GamePort game, String nonce) {
		SelfTest test = new SelfTest(core, game, nonce);
		test.defineScenarios();
		ClientTickEvents.END_CLIENT_TICK.register(client -> test.tick());
		LOGGER.info("self-test armed, nonce {}", nonce);
	}

	// ---- driver ------------------------------------------------------------------

	private void tick() {
		if (finished) {
			return;
		}
		ticks++;
		stageTicks++;
		try {
			if (ticks > 240 * TICKS_PER_SECOND) {
				fail("overall", "timed out in stage " + stage);
				finish();
				return;
			}
			step();
		} catch (Throwable t) {
			LOGGER.error("self-test crashed", t);
			fail("overall", "exception in stage " + stage + ": " + t);
			finish();
		}
	}

	private void go(Stage next) {
		stage = next;
		stageTicks = 0;
	}

	private void step() {
		switch (stage) {
			case WAIT_TITLE:
				// The title screen has to have been up for a second, so the loading
				// overlay is gone and the first frames have been drawn.
				if (Screens.current(mc) instanceof TitleScreen) {
					if (stageTicks > TICKS_PER_SECOND) {
						configScreen = new XatScreen(Screens.current(mc), core);
						Screens.show(mc, configScreen);
						go(Stage.CONFIG_SCREEN);
					}
				} else {
					stageTicks = 0;
				}
				break;
			case CONFIG_SCREEN:
				configScreen();
				break;
			case CONFIG_CLICK:
				configClick();
				break;
			case OPEN_CREATE:
				TestWorlds.openCreateScreen(mc);
				go(Stage.WAIT_CREATE);
				break;
			case WAIT_CREATE:
				if (Screens.current(mc) instanceof CreateWorldScreen) {
					if (stageTicks > TICKS_PER_SECOND) {
						((CreateWorldScreenInvoker) Screens.current(mc)).xelautototem$onCreate();
						go(Stage.WAIT_WORLD);
					}
				} else if (stageTicks > 60 * TICKS_PER_SECOND) {
					fail("world", "the create-world screen never appeared");
					finish();
				}
				break;
			case WAIT_WORLD:
				// In the world for two solid seconds with no screen up, so chunk
				// loading and the "loading terrain" screen are behind us.
				boolean inWorld = game.inWorld() && mc.getSingleplayerServer() != null && Screens.current(mc) == null;
				inWorldTicks = inWorld ? inWorldTicks + 1 : 0;
				if (inWorldTicks > 2 * TICKS_PER_SECOND) {
					command("difficulty peaceful");
					command("gamemode survival @a");
					command("time set noon");
					command("weather clear");
					go(Stage.PREPARE_WORLD);
				} else if (stageTicks > 150 * TICKS_PER_SECOND) {
					fail("world", "never got into the world; screen=" + Screens.current(mc));
					finish();
				}
				break;
			case PREPARE_WORLD:
				if (stageTicks > TICKS_PER_SECOND) {
					joinedWorld = true;
					pass("world", "created and joined, survival=" + game.survivalLike());
					go(Stage.SCENARIOS);
				}
				break;
			case SCENARIOS:
				if (Demo.REQUESTED) {
					demo();
				} else {
					scenarios();
				}
				break;
			case DONE:
			default:
				finish();
				break;
		}
	}

	// ---- stage: the settings screen ------------------------------------------------

	private void configScreen() {
		ConfigUi ui = configScreen.ui();
		Section[] sections = Section.values();
		int frames = ui.framesDrawn();
		// Move on to the next tab only once this one has really been drawn a few
		// times. Counting ticks would not do: on a first launch the game's
		// loading overlay can still be covering the screen, and nothing behind
		// it is drawn until it fades.
		boolean drawn = frames - framesAtTabSwitch >= 3;
		if (tabIndex == 0 || (drawn && tabIndex < sections.length)) {
			ui.selectTab(sections[tabIndex++]);
			framesAtTabSwitch = frames;
			return;
		}
		boolean timedOut = stageTicks > 90 * TICKS_PER_SECOND;
		if (!(drawn && tabIndex == sections.length) && !timedOut) {
			return;
		}
		// Every tab has been drawn. Go back to one and let it settle, then have
		// the game save a screenshot the ordinary way. Counting frames shows the
		// screen ran; only a picture shows what it looked like.
		if (!timedOut && !pictureTaken) {
			if (!pictureAsked) {
				pictureAsked = true;
				ui.selectTab(Section.TIMING);
				framesAtTabSwitch = frames;
				return;
			}
			if (frames - framesAtTabSwitch < 40) {
				return;
			}
			TestShots.take(mc);
			pictureTaken = true;
			pictureTick = stageTicks;
			return;
		}
		if (!timedOut && stageTicks - pictureTick < 10) {
			// Give the screenshot time to be read back and written.
			return;
		}
		boolean showing = Screens.current(mc) == configScreen;
		if (timedOut) {
			fail("settings-screen", "only " + frames + " frames were drawn in 90 seconds, on tab " + tabIndex);
		} else if (!showing) {
			fail("settings-screen", "the screen was replaced while open");
		} else if (core.failures() > 0) {
			fail("settings-screen", core.failures() + " internal errors while drawing");
		} else if (!ui.painted()) {
			// The plain screen is a safety net. On a normal client, landing in it is a fault.
			fail("settings-screen", "the painted screen was not used; the plain one was shown instead");
		} else {
			pass("settings-screen", frames + " frames across " + sections.length + " tabs, painted");
		}
		if (showing && !timedOut) {
			// Drawing is not using. Put the pointer on the Done button, as a hand
			// would, and then click it through the game's own input path.
			double scaleX = mc.getWindow().getScreenWidth() / (double) mc.getWindow().getGuiScaledWidth();
			double scaleY = mc.getWindow().getScreenHeight() / (double) mc.getWindow().getGuiScaledHeight();
			game.moveCursor(ui.doneButtonX() * scaleX, ui.doneButtonY() * scaleY);
			go(Stage.CONFIG_CLICK);
			return;
		}
		Screens.show(mc, new TitleScreen());
		modMenu();
		go(bootOnly ? Stage.DONE : Stage.OPEN_CREATE);
	}

	/**
	 * A real left click on Done must close the settings screen.
	 *
	 * The click goes in as the game's own mouse-button event for this version,
	 * so it also checks that the screen reads the button the way this version
	 * numbers it. (26.3 renumbered the mouse buttons; a screen comparing
	 * against the old numbers draws perfectly and ignores every click.)
	 */
	private void configClick() {
		ConfigUi ui = configScreen.ui();
		if (stageTicks == 5) {
			// A few ticks after moving the pointer, so a frame has seen it there.
			TestInput.leftClick(configScreen, ui.doneButtonX(), ui.doneButtonY());
			return;
		}
		if (stageTicks < 5) {
			return;
		}
		boolean closed = Screens.current(mc) != configScreen;
		if (!closed && stageTicks < 4 * TICKS_PER_SECOND) {
			return;
		}
		if (closed) {
			pass("settings-click", "a left click on Done closed the screen");
		} else {
			fail("settings-click", "a left click on Done did nothing: closeRequested=" + ui.closeRequested()
					+ " frames=" + ui.framesDrawn() + " done=(" + ui.doneButtonX() + "," + ui.doneButtonY() + ")"
					+ " screen=" + Screens.current(mc).getClass().getSimpleName());
			Screens.show(mc, new TitleScreen());
		}
		modMenu();
		go(bootOnly ? Stage.DONE : Stage.OPEN_CREATE);
	}

	/**
	 * With Mod Menu installed, asks it for this mod's settings screen the way
	 * its "configure" button does. The code that names Mod Menu's types lives in
	 * {@link ModMenuProbe}, which is only loaded when Mod Menu is there.
	 */
	private void modMenu() {
		if (!FabricLoader.getInstance().isModLoaded("modmenu")) {
			results.add("modmenu=SKIP Mod Menu is not installed");
			return;
		}
		try {
			Object screen = ModMenuProbe.settingsScreen(Screens.current(mc));
			if (screen instanceof XatScreen) {
				pass("modmenu", "the configure button opens the settings screen");
			} else {
				fail("modmenu", "the factory returned " + screen);
			}
		} catch (Throwable t) {
			fail("modmenu", "asking for the settings screen threw " + t);
		}
	}

	// ---- stage: scenarios -----------------------------------------------------------

	/** One arrangement of the inventory, one provocation, one expected outcome. */
	private static final class Scenario {
		final String name;
		final boolean cursor;
		final UnaryOperator<Settings> settings;
		final String[] setup;
		final BooleanSupplier ready;
		final String[] trigger;
		final BooleanSupplier success;
		final String expectation;
		/** Whether a stand-in for the player's hand throws the mouse around while the inventory is open. */
		boolean unrulyHand;

		Scenario unrulyHand() {
			this.unrulyHand = true;
			return this;
		}

		Scenario(String name, boolean cursor, UnaryOperator<Settings> settings, String[] setup, BooleanSupplier ready,
				String[] trigger, BooleanSupplier success, String expectation) {
			this.name = name;
			this.cursor = cursor;
			this.settings = settings;
			this.setup = setup;
			this.ready = ready;
			this.trigger = trigger;
			this.success = success;
			this.expectation = expectation;
		}
	}

	private static final String TOTEM = "minecraft:totem_of_undying";
	private static final String POP = "effect give @a minecraft:instant_damage 1 5 true";
	private static final int OFF = GamePort.OFFHAND;

	private static String put(String slot, String item) {
		return "item replace entity @a " + slot + " with " + item;
	}

	private boolean is(int index, Item item) {
		return game.itemAt(index) == item;
	}

	private boolean settled() {
		return core.engine().phase() == Phase.IDLE && game.screen() == Screen.NONE && game.carried() == Item.EMPTY;
	}

	private void defineScenarios() {
		Settings base = Settings.defaults().with(Options.UPDATE_CHECK, false).with(Options.RESTOCK, false)
				.with(Options.ALERT_SOUND, false).with(Options.MOUSE_POINTER, movePointer);
		Settings quick = Preset.QUICK.apply(base);
		Settings blatant = Preset.BLATANT.apply(base);
		String[] none = {};

		// A real pop, answered from the hotbar: select, swap hands, go back.
		scenarios.add(new Scenario("pop-hotbar", false, s -> quick,
				new String[] {"clear @a", put("weapon.offhand", TOTEM), put("hotbar.4", TOTEM)},
				() -> is(OFF, Item.TOTEM) && is(4, Item.TOTEM) && game.selectedSlot() != 4,
				new String[] {POP},
				() -> core.engine().stats().pops() > popsBefore && core.engine().stats().refills() > refillsBefore
						&& is(OFF, Item.TOTEM) && is(4, Item.EMPTY) && game.selectedSlot() != 4 && settled(),
				"popped, hotbar totem moved to the off hand, held slot restored"));

		// A real pop, answered with a silent container click.
		scenarios.add(new Scenario("pop-silent", false, s -> blatant,
				new String[] {"clear @a", put("weapon.offhand", TOTEM), put("inventory.13", TOTEM)},
				() -> is(OFF, Item.TOTEM) && is(22, Item.TOTEM),
				new String[] {POP},
				() -> core.engine().stats().pops() > popsBefore && is(OFF, Item.TOTEM) && is(22, Item.EMPTY) && settled(),
				"popped, inventory totem swapped in with no screen"));

		// Restocking: a spare totem is moved onto the hotbar.
		scenarios.add(new Scenario("restock-silent", false,
				s -> blatant.with(Options.RESTOCK, true).with(Options.RESTOCK_CALM, 0),
				new String[] {"clear @a", put("weapon.offhand", TOTEM), put("inventory.5", TOTEM)},
				() -> is(OFF, Item.TOTEM) && is(14, Item.TOTEM),
				none,
				() -> core.engine().hotbarTotems() == 1 && is(14, Item.EMPTY) && is(OFF, Item.TOTEM) && settled(),
				"spare totem moved from the rows to the hotbar"));

		// Danger: a shield is traded for a totem, and lands where the totem was.
		scenarios.add(new Scenario("danger-swap", false,
				s -> blatant.with(Options.REPLACE, ReplacePolicy.IN_DANGER).with(Options.DANGER_HEALTH, 40),
				new String[] {"clear @a", put("weapon.offhand", "minecraft:shield"), put("inventory.9", TOTEM)},
				() -> is(OFF, Item.OTHER) && is(18, Item.TOTEM),
				none,
				() -> is(OFF, Item.TOTEM) && game.itemKey(18).contains("shield") && settled(),
				"shield swapped out for a totem while in danger"));

		// The cursor techniques. These move the real mouse pointer, so they only
		// run when asked for and need the game window to be focused.
		scenarios.add(new Scenario("hover-swap", true,
				s -> quick.with(Options.HOTBAR_FIRST, false),
				new String[] {"clear @a", put("inventory.13", TOTEM)},
				() -> is(OFF, Item.EMPTY) && is(22, Item.TOTEM),
				none,
				() -> sawInventory && is(OFF, Item.TOTEM) && is(22, Item.EMPTY) && settled(),
				"inventory opened, cursor hovered the totem, swap key pressed, inventory closed"));

		scenarios.add(new Scenario("click-and-place", true,
				s -> quick.with(Options.HOTBAR_FIRST, false).with(Options.INVENTORY_METHOD, InventoryMethod.PICK_AND_PLACE)
						.with(Options.REPLACE, ReplacePolicy.ALWAYS),
				new String[] {"clear @a", put("weapon.offhand", "minecraft:shield"), put("inventory.20", TOTEM)},
				() -> is(OFF, Item.OTHER) && is(29, Item.TOTEM),
				none,
				() -> sawInventory && is(OFF, Item.TOTEM) && game.itemKey(29).contains("shield") && settled(),
				"totem carried to the off-hand slot, shield put down where it was"));

		scenarios.add(new Scenario("through-hotbar", true,
				s -> quick.with(Options.HOTBAR_FIRST, false).with(Options.INVENTORY_METHOD, InventoryMethod.VIA_HOTBAR),
				new String[] {"clear @a", put("inventory.2", TOTEM)},
				() -> is(OFF, Item.EMPTY) && is(11, Item.TOTEM),
				none,
				() -> sawInventory && is(OFF, Item.TOTEM) && is(11, Item.EMPTY) && settled(),
				"totem number-keyed to the hotbar, then swapped in by hand"));

		// A hand fighting for the mouse. Cursor events are delivered to the game
		// exactly as the windowing library delivers real ones. With the capture
		// on (the default) none of them may get through, even under the policy
		// that would give up at the first twitch.
		scenarios.add(new Scenario("capture-holds", true,
				s -> quick.with(Options.HOTBAR_FIRST, false).with(Options.MOUSE_USER, UserInput.YIELD),
				new String[] {"clear @a", put("inventory.24", TOTEM)},
				() -> is(OFF, Item.EMPTY) && is(33, Item.TOTEM),
				none,
				() -> sawInventory && is(OFF, Item.TOTEM) && is(33, Item.EMPTY) && settled(),
				"refilled on the first attempt while the mouse was being thrown around").unrulyHand());

		// The same hand with the capture off: now the mod must notice and let go.
		scenarios.add(new Scenario("yield-lets-go", true,
				s -> quick.with(Options.HOTBAR_FIRST, false).with(Options.MOUSE_CAPTURE, false)
						.with(Options.MOUSE_USER, UserInput.YIELD).with(Options.RETRIES, 0),
				new String[] {"clear @a", put("inventory.24", TOTEM)},
				() -> is(OFF, Item.EMPTY) && is(33, Item.TOTEM),
				none,
				() -> sawInventory && is(OFF, Item.EMPTY) && is(33, Item.TOTEM)
						&& core.engine().trace().stream().anyMatch(line -> line.contains("you took the mouse")),
				"the mod gave the mouse up and left the refill to the player").unrulyHand());

		scenarios.add(new Scenario("restock-cursor", true,
				s -> quick.with(Options.RESTOCK, true).with(Options.RESTOCK_CALM, 0),
				new String[] {"clear @a", put("weapon.offhand", TOTEM), put("inventory.7", TOTEM)},
				() -> is(OFF, Item.TOTEM) && is(16, Item.TOTEM),
				none,
				() -> sawInventory && core.engine().hotbarTotems() == 1 && is(16, Item.EMPTY) && settled(),
				"inventory opened and the spare totem number-keyed onto the hotbar"));
	}

	private void scenarios() {
		if (scenarioIndex >= scenarios.size()) {
			if (core.hudFrames() > 0) {
				pass("hud", core.hudFrames() + " overlay frames drawn");
			} else {
				fail("hud", "the overlay hook never fired");
			}
			if (core.failures() > 0) {
				fail("errors", core.failures() + " internal errors were logged");
			}
			go(Stage.DONE);
			return;
		}
		Scenario scenario = scenarios.get(scenarioIndex);
		scenarioTicks++;
		switch (scenarioStep) {
			case 0: // disarm and arrange
				if (scenario.cursor && !withCursor) {
					results.add("scenario." + scenario.name + "=SKIP cursor scenarios were not requested");
					nextScenario();
					return;
				}
				core.settings().set(original.with(Options.ENABLED, false));
				command("effect clear @a");
				command("effect give @a minecraft:instant_health 1 10 true");
				for (String line : scenario.setup) {
					command(line);
				}
				scenarioStep = 1;
				scenarioTicks = 0;
				break;
			case 1: // wait for the client to see the arrangement
				if (scenario.ready.getAsBoolean() && scenarioTicks > 10) {
					if (scenario.cursor && !game.windowFocused()) {
						fail("scenario." + scenario.name, "the game window is not focused");
						nextScenario();
						return;
					}
					popsBefore = core.engine().stats().pops();
					refillsBefore = core.engine().stats().refills();
					sawInventory = false;
					core.settings().set(scenario.settings.apply(original).with(Options.ENABLED, true));
					for (String line : scenario.trigger) {
						command(line);
					}
					scenarioStarted = System.nanoTime();
					scenarioStep = 2;
					scenarioTicks = 0;
				} else if (scenarioTicks > 10 * TICKS_PER_SECOND) {
					fail("scenario." + scenario.name, "setup never became visible: " + describe());
					nextScenario();
				}
				break;
			case 2: // wait for the outcome
			default:
				if (game.screen() == Screen.INVENTORY) {
					sawInventory = true;
					if (scenario.unrulyHand) {
						// Not flagged as the mod's own move, so it is treated exactly
						// like the player's hand.
						MouseFeed.moved(mc, scenarioTicks % 2 == 0 ? 40 : 700, scenarioTicks % 3 == 0 ? 30 : 420);
					}
				}
				if (scenario.success.getAsBoolean()) {
					long millis = (System.nanoTime() - scenarioStarted) / 1_000_000;
					pass("scenario." + scenario.name, millis + " ms, " + scenario.expectation);
					nextScenario();
				} else if (scenarioTicks > 15 * TICKS_PER_SECOND) {
					fail("scenario." + scenario.name, "expected " + scenario.expectation + "; got " + describe()
							+ "; trace " + core.engine().trace());
					nextScenario();
				} else if (scenario.name.equals("capture-holds")
						&& core.engine().trace().stream().anyMatch(line -> line.contains("aborted"))
						&& !reportedAbort) {
					reportedAbort = true;
					fail("scenario." + scenario.name, "an attempt was aborted, so something got through the capture; trace "
							+ core.engine().trace());
					nextScenario();
				}
				break;
		}
	}

	/** In place of the scenarios: the scene recorded for the README. See {@link Demo}. */
	private void demo() {
		if (demo == null) {
			demo = new Demo(core, game, mc, this::command, original);
		}
		String outcome = demo.tick();
		if (outcome == null) {
			return;
		}
		if (outcome.startsWith("PASS ")) {
			pass("demo", outcome.substring(5));
		} else {
			fail("demo", outcome.substring(5));
		}
		go(Stage.DONE);
	}

	private void nextScenario() {
		core.settings().set(original.with(Options.ENABLED, false));
		if (game.inWorld() && game.screen() != Screen.NONE) {
			game.closeScreen();
		}
		scenarioIndex++;
		scenarioStep = 0;
		scenarioTicks = 0;
	}

	private String describe() {
		StringBuilder out = new StringBuilder();
		out.append("phase=").append(core.engine().phase()).append(" detail='").append(core.engine().detail()).append("'");
		out.append(" screen=").append(game.screen()).append(" carried=").append(game.carried());
		out.append(" held=").append(game.selectedSlot()).append(" offhand=").append(game.itemAt(OFF)).append(" totems@");
		for (int i = 0; i < GamePort.STORAGE_SIZE; i++) {
			if (game.itemAt(i) == Item.TOTEM) {
				out.append(i).append(',');
			}
		}
		out.append(" pops=").append(core.engine().stats().pops()).append(" focused=").append(game.windowFocused());
		return out.toString();
	}

	// ---- living next to other mods ----------------------------------------------------

	/**
	 * The test only means something for mod compatibility if this mod's mixin
	 * config is neither the first nor the last one Mixin handles. The runner
	 * installs a mod with a mixin config on either side to make sure of that,
	 * and a run without them does not pass.
	 */
	private void neighbours() {
		List<String> missing = new ArrayList<>();
		for (String id : NEIGHBOURS) {
			if (!FabricLoader.getInstance().isModLoaded(id)) {
				missing.add(id);
			}
		}
		if (missing.isEmpty()) {
			pass("neighbours", "mods with mixin configs sorted before and after this one are loaded");
		} else {
			fail("neighbours", "not installed: " + missing);
		}
	}

	/**
	 * Every mixin whose target class is certainly loaded by now must have been
	 * applied, every hook must have found its place, and the frame hook must
	 * really have been called.
	 */
	private void mixins() {
		List<String> expected = new ArrayList<>(Arrays.asList(
				"MinecraftMixin", "MouseHandlerMixin", "MouseButtonMixin", "NativeImageAccessor"));
		if (joinedWorld) {
			expected.add("ClientPacketListenerMixin");
			expected.add("CreateWorldScreenInvoker");
		}
		if (BACKGROUND) {
			expected.add("MouseGrabMixin");
		}
		List<String> absent = new ArrayList<>();
		for (String mixin : expected) {
			if (!MixinReport.applied(mixin)) {
				absent.add(mixin);
			}
		}
		List<String> problems = MixinReport.problems();
		if (!problems.isEmpty()) {
			fail("mixins", String.join("; ", problems));
		} else if (!absent.isEmpty()) {
			fail("mixins", "not applied: " + absent);
		} else if (Hooks.frames() == 0) {
			fail("mixins", "the frame hook was never called");
		} else {
			pass("mixins", MixinReport.appliedCount() + " applied, every hook installed, " + Hooks.frames() + " frames seen");
		}
	}

	// ---- plumbing ---------------------------------------------------------------------

	private void command(String line) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (server != null) {
			server.execute(() -> TestCommands.run(server, line));
		}
	}

	private void pass(String name, String detail) {
		results.add(name + "=PASS " + detail);
		LOGGER.info("PASS {}: {}", name, detail);
	}

	private void fail(String name, String detail) {
		failed = true;
		results.add(name + "=FAIL " + detail);
		LOGGER.error("FAIL {}: {}", name, detail);
	}

	private void finish() {
		if (finished) {
			return;
		}
		finished = true;
		core.settings().set(original);
		neighbours();
		mixins();
		List<String> lines = new ArrayList<>();
		lines.add("nonce=" + nonce);
		lines.add("minecraft=" + FabricLoader.getInstance().getModContainer("minecraft")
				.map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?"));
		lines.add("mod=" + core.version());
		lines.add("java=" + System.getProperty("java.version"));
		lines.add("cursor=" + withCursor);
		lines.add("movedRealPointer=" + movePointer);
		lines.addAll(results);
		lines.add("result=" + (failed ? "FAIL" : "PASS"));
		Path file = FabricLoader.getInstance().getGameDir().resolve("xat-selftest.txt");
		try {
			Files.write(file, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
		} catch (IOException e) {
			LOGGER.error("could not write {}", file, e);
		}
		LOGGER.info("self-test {}; stopping the game", failed ? "FAILED" : "passed");
		mc.stop();
	}
}
