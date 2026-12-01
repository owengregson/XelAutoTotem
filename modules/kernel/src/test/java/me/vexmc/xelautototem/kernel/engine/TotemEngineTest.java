package me.vexmc.xelautototem.kernel.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import me.vexmc.xelautototem.kernel.config.Choices.BusyPolicy;
import me.vexmc.xelautototem.kernel.config.Choices.InventoryMethod;
import me.vexmc.xelautototem.kernel.config.Choices.ReplacePolicy;
import me.vexmc.xelautototem.kernel.config.Choices.UserInput;
import me.vexmc.xelautototem.kernel.config.Choices.Variation;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Preset;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.engine.TotemEngine.Phase;
import me.vexmc.xelautototem.kernel.human.Timing;
import me.vexmc.xelautototem.kernel.port.GamePort;
import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.port.GamePort.Screen;
import me.vexmc.xelautototem.kernel.port.SlotBox;
import me.vexmc.xelautototem.kernel.sim.FakeGame;
import me.vexmc.xelautototem.kernel.sim.Sim;

/**
 * End-to-end behaviour of the engine against the simulated game.
 *
 * {@link FakeGame} throws if the engine ever does something a player could
 * not (a key press with the wrong screen state, moving the cursor of an
 * unfocused window), so every test here also checks that.
 */
class TotemEngineTest {
	private static final int OFFHAND = GamePort.OFFHAND;

	private static boolean hasTotem(Sim sim) {
		return sim.game.items[OFFHAND] == Item.TOTEM;
	}

	/** Restocking off, so a test sees exactly one refill and nothing after it. */
	private static Settings noRestock(Settings s) {
		return s.with(Options.RESTOCK, false);
	}

	// ---- hotbar technique ------------------------------------------------------

	@ParameterizedTest
	@ValueSource(longs = {1, 2, 3, 4, 5, 6, 7, 8})
	void hotbarTotemIsSwappedInAndTheHeldSlotRestored(long seed) {
		Sim sim = new Sim(seed);
		sim.settings = noRestock(sim.settings);
		sim.game.put(3, Item.TOTEM);
		sim.game.selected = 0;

		double took = sim.runUntil(() -> hasTotem(sim) && sim.engine.phase() == Phase.IDLE, 3000);
		sim.run(400);

		assertTrue(hasTotem(sim), "totem should reach the off hand");
		assertEquals(Item.EMPTY, sim.game.items[3]);
		assertEquals(0, sim.game.selected, "held slot should be restored");
		assertEquals(List.of("select 3", "swapHands server-slot=3", "select 0"), sim.game.log);
		assertFalse(sim.game.captured, "a technique without a cursor never touches the mouse");
		assertTrue(took >= Timing.band(sim.settings, Options.REACTION).min(), "must not act before the reaction delay");
		assertEquals(1, sim.engine.stats().refills());
	}

	@Test
	void swapIsNeverSentInTheTickTheSlotChanged() {
		// With every delay at zero the only thing separating the slot change from
		// the swap is the engine's own rule. If it were missing, the simulated
		// server would swap slot 0 (still held, as far as it knows) and the log
		// would say server-slot=0.
		Sim sim = new Sim(11);
		sim.settings = noRestock(Preset.BLATANT.apply(sim.settings))
				.with(Options.HOTBAR_FIRST, true);
		sim.game.put(5, Item.TOTEM);

		sim.runUntil(() -> hasTotem(sim), 2000);

		assertTrue(hasTotem(sim));
		assertTrue(sim.game.log.contains("swapHands server-slot=5"), sim.game.log.toString());
	}

	@Test
	void heldTotemNeedsOnlyTheSwapKey() {
		Sim sim = new Sim(5);
		sim.settings = noRestock(sim.settings);
		sim.game.put(2, Item.TOTEM);
		sim.game.selected = 2;

		sim.runUntil(() -> hasTotem(sim), 2000);

		assertEquals(List.of("swapHands server-slot=2"), sim.game.log);
	}

	@Test
	void playerScrollingAwayIsRespected() {
		Sim sim = new Sim(9);
		sim.settings = noRestock(sim.settings);
		sim.game.put(4, Item.TOTEM);
		sim.game.selected = 1;

		sim.runUntil(() -> sim.game.log.contains("swapHands server-slot=4"), 2000);
		// The player picks another slot before the mod switches back.
		sim.game.selected = 7;
		sim.run(1000);

		assertTrue(hasTotem(sim));
		assertEquals(7, sim.game.selected, "the mod must not undo the player's own slot change");
	}

	// ---- inventory techniques ----------------------------------------------------

	@ParameterizedTest
	@ValueSource(longs = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12})
	void hoverSwapWalksTheCursorToATotem(long seed) {
		Sim sim = new Sim(seed);
		sim.settings = noRestock(sim.settings);
		sim.game.put(20, Item.TOTEM);
		sim.game.put(31, Item.TOTEM);

		sim.runUntil(() -> hasTotem(sim) && sim.game.screen == Screen.NONE, 5000);

		assertTrue(hasTotem(sim), sim.engine.trace().toString());
		assertEquals(Screen.NONE, sim.game.screen, "inventory should be closed again");
		assertEquals("open", sim.game.log.get(0));
		assertEquals("release", sim.game.log.get(sim.game.log.size() - 1));
		assertEquals("close", sim.game.log.get(sim.game.log.size() - 2));
		assertEquals(1, sim.game.count("key swap"));
		assertEquals(1, sim.game.count("capture"), "the mouse is shut out once, for the whole visit");
		assertFalse(sim.game.captured, "and given back at the end");
		assertTrue(sim.game.cursorTrail.size() > 10, "the cursor should travel, not jump");
		assertNoJumps(sim.game, 60);
	}

	@ParameterizedTest
	@ValueSource(ints = {0, 1, 2, 3, 5})
	void cursorTechniqueWorksWhateverTheReportingDelay(int delayFrames) {
		// The real game reports the cursor one or two frames late. The engine
		// must neither mistake its own movement for the player's, nor press
		// before the game has noticed that the cursor arrived.
		for (UserInput policy : UserInput.values()) {
			Sim sim = new Sim(77 + delayFrames);
			sim.game.cursorDelayFrames = delayFrames;
			sim.settings = noRestock(Preset.QUICK.apply(sim.settings))
					.with(Options.HOTBAR_FIRST, false).with(Options.MOUSE_USER, policy);
			sim.game.put(33, Item.TOTEM);

			sim.runUntil(() -> hasTotem(sim) && sim.game.screen == Screen.NONE, 5000);

			assertTrue(hasTotem(sim), policy + " at delay " + delayFrames + ": " + sim.engine.trace());
			assertEquals(1, sim.game.count("plan") + sim.game.count("open"), "one attempt, no retries");
		}
	}

	@ParameterizedTest
	@ValueSource(ints = {30, 60, 144, 500})
	void cursorTechniqueWorksAtAnyFrameRate(int fps) {
		Sim sim = new Sim(91, fps);
		sim.settings = noRestock(sim.settings).with(Options.HOTBAR_FIRST, false);
		sim.game.put(10, Item.TOTEM);

		sim.runUntil(() -> hasTotem(sim) && sim.game.screen == Screen.NONE, 6000);

		assertTrue(hasTotem(sim), fps + " fps: " + sim.engine.trace());
		assertEquals(1, sim.game.count("open"));
	}

	@Test
	void instantMouseJumpsStraightToTheSlot() {
		Sim sim = new Sim(4);
		sim.settings = noRestock(sim.settings)
				.with(Options.MOUSE_STYLE, me.vexmc.xelautototem.kernel.config.Choices.MouseStyle.INSTANT);
		sim.game.put(15, Item.TOTEM);

		sim.runUntil(() -> hasTotem(sim) && sim.game.screen == Screen.NONE, 5000);

		assertTrue(hasTotem(sim));
		// The pointer is written every frame while it is held on the slot, but
		// only ever to the one place it jumped to.
		long places = sim.game.cursorTrail.stream().map(p -> p[1] + "," + p[2]).distinct().count();
		assertEquals(1, places);
	}

	@Test
	void clickAndPlacePutsTheOldItemWhereTheTotemWas() {
		Sim sim = new Sim(21);
		sim.settings = noRestock(sim.settings)
				.with(Options.INVENTORY_METHOD, InventoryMethod.PICK_AND_PLACE)
				.with(Options.REPLACE, ReplacePolicy.ALWAYS);
		sim.game.put(OFFHAND, "minecraft:shield");
		sim.game.put(22, Item.TOTEM);

		sim.runUntil(() -> hasTotem(sim) && sim.game.screen == Screen.NONE, 6000);

		assertTrue(hasTotem(sim), sim.engine.trace().toString());
		assertEquals("minecraft:shield", sim.game.keys[22]);
		assertEquals(Item.EMPTY, sim.game.carried, "nothing may be left on the cursor");
		assertEquals(3, sim.game.count("click hovered"));
	}

	@Test
	void throughTheHotbarUsesANumberKeyThenTheSwapKey() {
		Sim sim = new Sim(8);
		sim.settings = noRestock(sim.settings)
				.with(Options.INVENTORY_METHOD, InventoryMethod.VIA_HOTBAR);
		sim.game.put(18, Item.TOTEM);
		sim.game.put(0, "minecraft:diamond_sword");
		sim.game.selected = 0;

		sim.runUntil(() -> hasTotem(sim) && sim.engine.phase() == Phase.IDLE, 6000);
		sim.run(400);

		assertTrue(hasTotem(sim), sim.engine.trace().toString());
		assertEquals(1, sim.game.count("key hotbar1"), "slot 2 is the first free hotbar slot");
		assertEquals(1, sim.game.count("swapHands server-slot=1"));
		assertEquals(0, sim.game.selected);
		assertTrue(sim.game.log.indexOf("close") < sim.game.log.indexOf("select 1"));
	}

	@Test
	void silentSwapNeedsNoScreen() {
		Sim sim = new Sim(2);
		sim.settings = noRestock(Preset.BLATANT.apply(sim.settings));
		sim.game.put(30, Item.TOTEM);

		double took = sim.runUntil(() -> hasTotem(sim), 2000);

		assertTrue(hasTotem(sim));
		assertEquals(List.of("silent 30->offhand"), sim.game.log);
		assertTrue(took <= 60, "blatant should act on the first tick, took " + took);
	}

	// ---- screens in the way --------------------------------------------------------

	@Test
	void waitsForAnUnrelatedScreenThenActs() {
		Sim sim = new Sim(3);
		sim.settings = noRestock(sim.settings);
		sim.game.put(3, Item.TOTEM);
		sim.game.screen = Screen.OTHER;

		sim.run(1500);
		assertFalse(hasTotem(sim));
		assertTrue(sim.game.log.isEmpty(), "nothing may happen behind a chat or menu screen");
		assertEquals(Phase.WAITING, sim.engine.phase());

		sim.game.screen = Screen.NONE;
		sim.runUntil(() -> hasTotem(sim), 2000);
		assertTrue(hasTotem(sim));
	}

	@Test
	void usesAnInventoryThePlayerAlreadyHasOpenAndLeavesItOpen() {
		Sim sim = new Sim(6);
		sim.settings = noRestock(sim.settings);
		sim.game.put(12, Item.TOTEM);
		sim.game.screen = Screen.INVENTORY;
		sim.game.cursorX = 300;
		sim.game.cursorY = 500;

		sim.runUntil(() -> hasTotem(sim), 4000);
		sim.run(600);

		assertTrue(hasTotem(sim));
		assertEquals(Screen.INVENTORY, sim.game.screen, "a screen the player opened is theirs to close");
		assertEquals(0, sim.game.count("open"));
		assertEquals(0, sim.game.count("close"));
	}

	@Test
	void worksInsideAChestWhichHasNoOffhandSlot() {
		Sim sim = new Sim(13);
		sim.settings = noRestock(sim.settings).with(Options.INVENTORY_METHOD, InventoryMethod.PICK_AND_PLACE);
		sim.game.put(25, Item.TOTEM);
		sim.game.screen = Screen.CONTAINER;

		sim.runUntil(() -> hasTotem(sim), 4000);

		assertTrue(hasTotem(sim), "falls back to the swap key where there is no off-hand slot");
		assertEquals(1, sim.game.count("key swap"));
	}

	@Test
	void waitPolicyLeavesAnOpenInventoryAlone() {
		Sim sim = new Sim(6);
		sim.settings = noRestock(sim.settings).with(Options.WHEN_BUSY, BusyPolicy.WAIT);
		sim.game.put(12, Item.TOTEM);
		sim.game.screen = Screen.INVENTORY;

		sim.run(2000);

		assertFalse(hasTotem(sim));
		assertTrue(sim.game.cursorTrail.isEmpty());
	}

	@Test
	void neverTouchesTheCursorOfABackgroundWindow() {
		Sim sim = new Sim(6);
		sim.settings = noRestock(sim.settings);
		sim.game.put(12, Item.TOTEM);
		sim.game.focused = false;

		sim.run(2000);
		assertFalse(hasTotem(sim));
		assertTrue(sim.game.log.isEmpty());

		// Allowed to act unfocused: it must pick a technique that needs no cursor.
		sim.settings = sim.settings.with(Options.WHILE_UNFOCUSED, true);
		sim.runUntil(() -> hasTotem(sim), 2000);
		assertTrue(hasTotem(sim));
		assertTrue(sim.game.cursorTrail.isEmpty());
	}

	// ---- the player's own mouse ------------------------------------------------------

	@Test
	void yieldsWhenThePlayerTakesTheMouse() {
		Sim sim = new Sim(17);
		sim.settings = noRestock(sim.settings).with(Options.MOUSE_CAPTURE, false).with(Options.MOUSE_USER, UserInput.YIELD);
		sim.game.put(35, Item.TOTEM);

		sim.runUntil(() -> sim.game.cursorTrail.size() >= 3, 3000);
		// The player drags the cursor well away, twice.
		sim.game.cursorX += 90;
		sim.run(20);
		sim.game.cursorX += 90;
		sim.run(300);

		assertFalse(hasTotem(sim), "the refill is left to the player");
		assertEquals(Screen.INVENTORY, sim.game.screen, "the inventory stays open for them");
		assertEquals(0, sim.game.count("key swap"));
	}

	@Test
	void blendedNudgeStillEndsOnTheSlot() {
		Sim sim = new Sim(19);
		sim.settings = noRestock(sim.settings).with(Options.MOUSE_CAPTURE, false).with(Options.MOUSE_USER, UserInput.BLEND);
		sim.game.put(35, Item.TOTEM);

		sim.runUntil(() -> sim.game.cursorTrail.size() >= 4, 3000);
		sim.game.cursorX -= 40;
		sim.game.cursorY -= 25;
		sim.runUntil(() -> hasTotem(sim) && sim.game.screen == Screen.NONE, 5000);

		assertTrue(hasTotem(sim), sim.engine.trace().toString());
	}

	@ParameterizedTest
	@ValueSource(longs = {1, 2, 3, 4, 5, 6})
	void capturedMouseCannotBeKnockedOffCourse(long seed) {
		// The default. Even with the policy that would otherwise hand over at the
		// first twitch, a hand thrashing the mouse changes nothing.
		Sim sim = new Sim(seed);
		sim.settings = noRestock(sim.settings).with(Options.HOTBAR_FIRST, false).with(Options.MOUSE_USER, UserInput.YIELD);
		assertTrue(sim.settings.get(Options.MOUSE_CAPTURE), "capture is on by default");
		sim.game.put(35, Item.TOTEM);

		sim.runUntil(() -> sim.game.cursorTrail.size() >= 3, 3000);
		for (int shove = 0; shove < 40 && sim.game.screen == Screen.INVENTORY; shove++) {
			sim.game.cursorX += (shove % 2 == 0 ? 180 : -140);
			sim.game.cursorY += (shove % 3 == 0 ? -90 : 60);
			sim.run(15);
		}
		sim.runUntil(() -> hasTotem(sim) && sim.game.screen == Screen.NONE, 5000);

		assertTrue(hasTotem(sim), sim.engine.trace().toString());
		assertEquals(1, sim.game.count("open"), "first attempt, no retries");
		assertFalse(sim.game.captured);
	}

	@Test
	void theMouseIsGivenBackWhenAPlanIsCutShort() {
		Sim sim = new Sim(5);
		sim.settings = noRestock(sim.settings).with(Options.HOTBAR_FIRST, false);
		sim.game.put(35, Item.TOTEM);

		sim.runUntil(() -> sim.game.captured, 3000);
		assertTrue(sim.game.captured);
		// The player closes the inventory under the mod's feet.
		sim.game.screen = Screen.NONE;
		sim.run(60);
		assertFalse(sim.game.captured, "an aborted plan must not keep the mouse");

		// And switching the mod off mid-movement gives it back too.
		sim.runUntil(() -> sim.game.captured, 4000);
		sim.settings = sim.settings.with(Options.ENABLED, false);
		sim.run(120);
		assertFalse(sim.game.captured);
	}

	// ---- failure and recovery ----------------------------------------------------------

	@Test
	void retriesWhenTheServerIgnoresTheSwap() {
		Sim sim = new Sim(23);
		sim.settings = noRestock(sim.settings);
		sim.game.put(6, Item.TOTEM);
		sim.game.dropSwaps = 1;

		sim.runUntil(() -> hasTotem(sim), 6000);

		assertTrue(hasTotem(sim));
		assertEquals(2, sim.game.count("swapHands"));
	}

	@Test
	void givesUpAfterTheConfiguredRetriesAndTriesAgainWhenThingsChange() {
		Sim sim = new Sim(29);
		sim.settings = noRestock(sim.settings).with(Options.RETRIES, 2);
		sim.game.put(6, Item.TOTEM);
		sim.game.dropSwaps = 1000;

		sim.run(12_000);
		assertEquals(Phase.GAVE_UP, sim.engine.phase());
		assertEquals(3, sim.game.count("swapHands"), "one attempt plus two retries");

		// A new pop is a change worth reacting to.
		sim.game.dropSwaps = 0;
		sim.engine.onPop();
		sim.runUntil(() -> hasTotem(sim), 4000);
		assertTrue(hasTotem(sim));
	}

	@Test
	void doesNothingWithoutTotems() {
		Sim sim = new Sim(1);
		sim.run(2000);
		assertTrue(sim.game.log.isEmpty());
		assertEquals(Phase.IDLE, sim.engine.phase());
	}

	@Test
	void doesNothingWhenDisabledOrInCreative() {
		Sim sim = new Sim(1);
		sim.game.put(3, Item.TOTEM);
		sim.settings = sim.settings.with(Options.ENABLED, false);
		sim.run(1500);
		assertTrue(sim.game.log.isEmpty());
		assertEquals(Phase.OFF, sim.engine.phase());

		sim.settings = sim.settings.with(Options.ENABLED, true);
		sim.game.survival = false;
		sim.run(1500);
		assertTrue(sim.game.log.isEmpty());
	}

	@Test
	void anItemInTheOffhandIsLeftAloneByDefault() {
		Sim sim = new Sim(1);
		sim.game.put(3, Item.TOTEM);
		sim.game.put(OFFHAND, "minecraft:shield");
		sim.run(2000);
		assertTrue(sim.game.log.isEmpty());
	}

	// ---- restocking ---------------------------------------------------------------------

	@Test
	void restocksTheHotbarInTheSameVisit() {
		Sim sim = new Sim(31);
		sim.game.put(20, Item.TOTEM);
		sim.game.put(21, Item.TOTEM);
		sim.game.put(0, "minecraft:diamond_sword");

		sim.runUntil(() -> hasTotem(sim) && sim.game.screen == Screen.NONE, 6000);

		assertTrue(hasTotem(sim), sim.engine.trace().toString());
		assertEquals(Item.TOTEM, sim.game.items[1], "the spare should land in the first free hotbar slot");
		assertEquals(1, sim.game.count("open"), "one visit to the inventory, not two");
	}

	@Test
	void restocksOnItsOwnOnceThingsAreCalm() {
		Sim sim = new Sim(37);
		sim.settings = sim.settings.with(Options.RESTOCK_CALM, 2);
		sim.game.put(OFFHAND, Item.TOTEM);
		sim.game.put(27, Item.TOTEM);
		sim.engine.onPop();

		sim.run(1500);
		assertTrue(sim.game.log.isEmpty(), "too soon after a pop");

		sim.runUntil(() -> sim.game.items[0] == Item.TOTEM && sim.game.screen == Screen.NONE, 6000);
		assertEquals(Item.TOTEM, sim.game.items[0]);
		assertEquals(Screen.NONE, sim.game.screen);
	}

	@Test
	void restockRespectsAllowedSlots() {
		Sim sim = new Sim(41);
		sim.settings = sim.settings.with(Options.RESTOCK_CALM, 0).with(Options.RESTOCK_SLOTS, 1 << 8);
		sim.game.put(OFFHAND, Item.TOTEM);
		sim.game.put(27, Item.TOTEM);

		sim.runUntil(() -> sim.game.items[8] == Item.TOTEM, 6000);

		assertEquals(Item.TOTEM, sim.game.items[8]);
	}

	@Test
	void aPopDuringRestockingTakesPriorityAndReusesTheOpenInventory() {
		Sim sim = new Sim(43);
		sim.settings = sim.settings.with(Options.RESTOCK_CALM, 0).with(Options.HOTBAR_FIRST, false);
		sim.game.put(OFFHAND, Item.TOTEM);
		sim.game.put(27, Item.TOTEM);
		sim.game.put(28, Item.TOTEM);

		sim.runUntil(() -> sim.game.screen == Screen.INVENTORY, 3000);
		sim.game.popOffhand();
		sim.engine.onPop();
		sim.runUntil(() -> hasTotem(sim) && sim.game.screen == Screen.NONE, 6000);

		assertTrue(hasTotem(sim), sim.engine.trace().toString());
		assertEquals(1, sim.game.count("open"), "the inventory was already open");
		assertEquals(Screen.NONE, sim.game.screen, "and it is closed afterwards, because the mod opened it");
	}

	// ---- danger -------------------------------------------------------------------------

	@Test
	void swapsAShieldOutInDangerAndBackWhenCalm() {
		Sim sim = new Sim(47);
		sim.settings = noRestock(sim.settings)
				.with(Options.REPLACE, ReplacePolicy.IN_DANGER)
				.with(Options.DANGER_HEALTH, 8)
				.with(Options.RESTORE_CALM, 2);
		sim.game.put(OFFHAND, "minecraft:shield");
		sim.game.put(4, Item.TOTEM);
		sim.game.selected = 0;

		sim.run(1000);
		assertTrue(sim.game.log.isEmpty(), "healthy: the shield stays");

		sim.game.health = 6;
		sim.runUntil(() -> hasTotem(sim), 3000);
		assertTrue(hasTotem(sim));
		assertEquals("minecraft:shield", sim.game.keys[4]);
		assertTrue(sim.engine.danger());

		sim.game.health = 20;
		sim.run(1500);
		assertTrue(hasTotem(sim), "not calm for long enough yet");

		sim.runUntil(() -> "minecraft:shield".equals(sim.game.keys[OFFHAND]) && sim.engine.phase() == Phase.IDLE, 6000);
		assertEquals("minecraft:shield", sim.game.keys[OFFHAND]);
		assertEquals(Item.TOTEM, sim.game.items[4], "the totem goes back where it came from");
	}

	@Test
	void forgetsADisplacedItemThePlayerMoved() {
		Sim sim = new Sim(53);
		sim.settings = noRestock(sim.settings)
				.with(Options.REPLACE, ReplacePolicy.IN_DANGER)
				.with(Options.RESTORE_CALM, 1);
		sim.game.put(OFFHAND, "minecraft:shield");
		sim.game.put(4, Item.TOTEM);
		sim.game.health = 4;
		sim.runUntil(() -> hasTotem(sim), 3000);

		// The player moves the shield somewhere else by hand.
		sim.game.put(30, "minecraft:shield");
		sim.game.put(4, Item.EMPTY);
		sim.game.health = 20;
		int actionsBefore = sim.game.log.size();
		sim.run(4000);

		assertEquals(actionsBefore, sim.game.log.size(), "no attempt to restore an item that is no longer there");
	}

	@Test
	void eachThreatCountsAsDanger() {
		for (int which = 0; which < 4; which++) {
			Sim sim = new Sim(59 + which);
			sim.settings = noRestock(sim.settings).with(Options.REPLACE, ReplacePolicy.IN_DANGER);
			sim.game.put(OFFHAND, "minecraft:shield");
			sim.game.put(4, Item.TOTEM);
			switch (which) {
				case 0:
					sim.game.fall = 30;
					break;
				case 1:
					sim.game.gliding = true;
					break;
				case 2:
					sim.game.crystalDistance = 3;
					break;
				default:
					sim.game.explosiveDistance = 2;
					break;
			}
			sim.runUntil(() -> hasTotem(sim), 3000);
			assertTrue(hasTotem(sim), "threat " + which);
		}
	}

	// ---- timing ---------------------------------------------------------------------------

	@Test
	void reactionIsMeasuredFromThePop() {
		// The off hand shows empty a couple of ticks after the pop event. The
		// reaction delay must run from the pop, not from that later tick.
		Sim sim = new Sim(61);
		sim.settings = noRestock(sim.settings).with(Options.REACTION, 300).with(Options.VARIATION, Variation.NONE)
				.with(Options.LAPSE, 0);
		sim.game.put(OFFHAND, Item.TOTEM);
		sim.game.put(2, Item.TOTEM);
		sim.game.selected = 2;
		sim.run(200);

		sim.engine.onPop();
		double popAt = sim.millis();
		sim.run(120);
		sim.game.popOffhand();
		sim.runUntil(() -> sim.game.count("swapHands") == 1, 2000);
		double pressedAfter = sim.millis() - popAt;

		assertTrue(pressedAfter >= 300 && pressedAfter < 300 + 60,
				"pressed " + pressedAfter + " ms after the pop; expected 300 ms plus at most one tick");
	}

	@Test
	void budgetCapsTheDelaysOfARefill() {
		Sim slow = new Sim(67);
		slow.settings = noRestock(slow.settings).with(Options.KEY_GAP, 400).with(Options.VARIATION, Variation.NONE)
				.with(Options.REACTION, 0);
		slow.game.put(5, Item.TOTEM);
		double unlimited = slow.runUntil(() -> slow.game.count("select 0") == 1, 5000);

		Sim capped = new Sim(67);
		capped.settings = slow.settings.with(Options.BUDGET, 200);
		capped.game.put(5, Item.TOTEM);
		double limited = capped.runUntil(() -> capped.game.count("select 0") == 1, 5000);

		assertTrue(unlimited >= 800, "two 400 ms gaps, got " + unlimited);
		assertTrue(limited <= 200 + 150, "the same gaps squeezed into 200 ms, got " + limited);
	}

	@Test
	void pausedGameFreezesTheEngine() {
		Sim sim = new Sim(71);
		sim.settings = noRestock(sim.settings);
		sim.game.put(3, Item.TOTEM);
		sim.game.paused = true;
		sim.run(2000);
		assertTrue(sim.game.log.isEmpty());
		sim.game.paused = false;
		sim.runUntil(() -> hasTotem(sim), 3000);
		assertTrue(hasTotem(sim));
	}

	// ---- helpers ---------------------------------------------------------------------------

	/** The cursor must never move farther in one frame than a hand plausibly could. */
	private static void assertNoJumps(FakeGame game, double maxPixelsPerFrame) {
		double[] previous = null;
		for (double[] point : game.cursorTrail) {
			if (previous != null) {
				double step = Math.hypot(point[1] - previous[1], point[2] - previous[2]);
				assertTrue(step <= maxPixelsPerFrame, "cursor jumped " + step + " px in one frame");
			}
			previous = point;
		}
		// And it must have ended inside a slot that the game then reported as hovered.
		double[] last = game.cursorTrail.get(game.cursorTrail.size() - 1);
		boolean insideSomeSlot = false;
		game.screen = Screen.INVENTORY;
		for (SlotBox box : game.slots()) {
			insideSomeSlot |= box.bounds().contains(last[1], last[2]);
		}
		game.screen = Screen.NONE;
		assertTrue(insideSomeSlot, "the cursor should come to rest inside a slot");
	}
}
