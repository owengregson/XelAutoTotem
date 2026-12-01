package me.vexmc.xelautototem.kernel.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import me.vexmc.xelautototem.kernel.config.Choices.BusyPolicy;
import me.vexmc.xelautototem.kernel.config.Choices.InventoryMethod;
import me.vexmc.xelautototem.kernel.config.Choices.MouseStyle;

class SettingsTest {
	@Test
	void defaultsAreTheLegitPreset() {
		assertSame(Preset.LEGIT, Preset.of(Settings.defaults()));
	}

	@Test
	void optionKeysAreUniqueWithinTheirSection() {
		Set<String> seen = new HashSet<>();
		for (Option<?> option : Options.all()) {
			assertTrue(seen.add(option.toString()), "duplicate key " + option);
			assertFalse(option.label().isEmpty());
			assertFalse(option.description().isEmpty());
		}
	}

	@Test
	void everyOptionSurvivesARoundTrip() {
		Settings changed = Preset.BLATANT.apply(Settings.defaults())
				.with(Options.RESTOCK_SLOTS, 0b101000001)
				.with(Options.REACTION, 410)
				.with(Options.HUD_LOW, 5)
				.with(Options.ENABLED, false);
		SettingsCodec.Decoded decoded = SettingsCodec.decode(SettingsCodec.encode(changed));
		assertEquals(changed, decoded.settings());
		assertTrue(decoded.notes().isEmpty());
		assertFalse(decoded.migrated());
	}

	@Test
	void withClampsAndSnaps() {
		Settings s = Settings.defaults()
				.with(Options.MOUSE_SPEED, 9999)
				.with(Options.REACTION, -50)
				.with(Options.DWELL, 73)
				.with(Options.BUDGET, 130);
		assertEquals(400, s.get(Options.MOUSE_SPEED));
		assertEquals(0, s.get(Options.REACTION), "clamped to the option's minimum");
		assertEquals(75, s.get(Options.DWELL), "snapped to the option's step of 5");
		assertEquals(150, s.get(Options.BUDGET), "snapped to the option's step of 50");
	}

	@Test
	void badValuesFallBackOneByOne() {
		String text = "{\"schema\":2,"
				+ "\"general\":{\"enabled\":\"yes\",\"inventoryMethod\":\"teleport\",\"hotbarFirst\":false},"
				+ "\"mouse\":{\"speed\":100000,\"style\":\"instant\"},"
				+ "\"timing\":\"oops\"}";
		SettingsCodec.Decoded decoded = SettingsCodec.decode(text);
		Settings s = decoded.settings();
		assertTrue(s.get(Options.ENABLED), "unreadable -> default");
		assertEquals(InventoryMethod.HOVER_SWAP, s.get(Options.INVENTORY_METHOD), "unknown choice -> default");
		assertFalse(s.get(Options.HOTBAR_FIRST), "a good value next to bad ones is kept");
		assertEquals(400, s.get(Options.MOUSE_SPEED), "out of range -> clamped");
		assertEquals(MouseStyle.INSTANT, s.get(Options.MOUSE_STYLE));
		assertEquals(Options.REACTION.fallback(), s.get(Options.REACTION), "a section of the wrong type is skipped");
		assertEquals(3, decoded.notes().size(), decoded.notes().toString());
	}

	@Test
	void notJsonIsRejected() {
		assertThrows(IllegalArgumentException.class, () -> SettingsCodec.decode("legitSwap = true"));
		assertThrows(IllegalArgumentException.class, () -> SettingsCodec.decode("[1,2,3]"));
	}

	@Test
	void legacyLegitFileBecomesTheLegitPresetWithItsDelays() {
		String v1 = "{\"legitSwap\":true,\"enabled\":true,\"checkPotionEffects\":true,"
				+ "\"delayInMilliseconds\":40,\"addRandomDelay\":true,\"maxRandomDelay\":220}";
		SettingsCodec.Decoded decoded = SettingsCodec.decode(v1);
		assertTrue(decoded.migrated());
		Settings s = decoded.settings();
		assertEquals(InventoryMethod.HOVER_SWAP, s.get(Options.INVENTORY_METHOD));
		assertEquals(150, s.get(Options.REACTION), "40 ms plus up to 220 ms is 150 ms on average");
		assertTrue(s.get(Options.ENABLED));
	}

	@Test
	void aDelayStoredAsARangeBecomesItsMiddle() {
		// Before delays were one typical value each, the file held a pair.
		String text = "{\"schema\":2,\"timing\":{\"reaction\":{\"min\":110,\"max\":240},"
				+ "\"keyGap\":{\"min\":50,\"max\":110},\"dwell\":{\"min\":\"x\",\"max\":110}}}";
		SettingsCodec.Decoded decoded = SettingsCodec.decode(text);
		Settings s = decoded.settings();
		assertEquals(175, s.get(Options.REACTION));
		assertEquals(80, s.get(Options.KEY_GAP));
		assertEquals(Options.DWELL.fallback(), s.get(Options.DWELL), "a pair that cannot be read -> default");
		assertEquals(Options.VARIATION.fallback(), s.get(Options.VARIATION), "absent from an old file -> default");
	}

	@Test
	void everyPresetSurvivesAnOldFile() {
		// A file written with the Legit ranges must still be recognised as Legit.
		String text = "{\"schema\":2,\"timing\":{\"reaction\":{\"min\":110,\"max\":240},"
				+ "\"keyGap\":{\"min\":50,\"max\":110},\"inventoryOpen\":{\"min\":70,\"max\":160},"
				+ "\"dwell\":{\"min\":40,\"max\":110},\"close\":{\"min\":80,\"max\":190}}}";
		assertSame(Preset.LEGIT, Preset.of(SettingsCodec.decode(text).settings()));
	}

	@Test
	void legacyPacketFileBecomesSilent() {
		String v1 = "{\"legitSwap\":false,\"enabled\":false,\"delayInMilliseconds\":0,"
				+ "\"addRandomDelay\":false,\"maxRandomDelay\":500}";
		Settings s = SettingsCodec.decode(v1).settings();
		assertEquals(InventoryMethod.SILENT, s.get(Options.INVENTORY_METHOD));
		assertEquals(BusyPolicy.SILENT, s.get(Options.WHEN_BUSY));
		assertEquals(0, s.get(Options.REACTION), "random delay was switched off in the old file");
		assertFalse(s.get(Options.ENABLED));
	}

	@Test
	void presetsOnlyTouchMethodAndTiming() {
		Settings mine = Settings.defaults()
				.with(Options.HUD_LOW, 7)
				.with(Options.RESTOCK_COUNT, 4)
				.with(Options.DANGER_HEALTH, 12);
		for (Preset preset : Preset.values()) {
			Settings applied = preset.apply(mine);
			assertEquals(7, applied.get(Options.HUD_LOW));
			assertEquals(4, applied.get(Options.RESTOCK_COUNT));
			assertEquals(12, applied.get(Options.DANGER_HEALTH));
			assertSame(preset, Preset.of(applied));
		}
		assertNull(Preset.of(Settings.defaults().with(Options.MOUSE_SPEED, 135)), "an edited preset is 'custom'");
	}

	@Test
	void storeCreatesLoadsAndRepairsItsFile(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("config").resolve("xelautototem.json");
		List<String> log = new ArrayList<>();

		SettingsStore store = new SettingsStore(file, log::add);
		store.load();
		assertTrue(Files.isRegularFile(file), "a missing file is created with defaults");
		assertEquals(Settings.defaults(), store.get());

		store.set(store.get().with(Options.MOUSE_SPEED, 180));
		store.save();
		SettingsStore reopened = new SettingsStore(file, log::add);
		reopened.load();
		assertEquals(180, reopened.get().get(Options.MOUSE_SPEED));

		Files.write(file, "{ this is not json".getBytes(StandardCharsets.UTF_8));
		SettingsStore broken = new SettingsStore(file, log::add);
		broken.load();
		assertEquals(Settings.defaults(), broken.get());
		assertTrue(Files.isRegularFile(file.resolveSibling("xelautototem.json.broken")), "the bad file is kept for the player");
		assertEquals(Settings.defaults(), SettingsCodec.decode(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).settings());
	}

	@Test
	void storeMigratesAVersionOneFileInPlace(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("xelautototem.json");
		Files.write(file, "{\"legitSwap\":false,\"enabled\":true,\"delayInMilliseconds\":10,\"addRandomDelay\":true,\"maxRandomDelay\":90}"
				.getBytes(StandardCharsets.UTF_8));
		List<String> log = new ArrayList<>();
		SettingsStore store = new SettingsStore(file, log::add);
		store.load();

		assertEquals(55, store.get().get(Options.REACTION));
		assertTrue(Files.isRegularFile(file.resolveSibling("xelautototem.json.v1")), "the old file is kept");
		String rewritten = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
		assertTrue(rewritten.contains("\"schema\": 2"), rewritten);
		assertFalse(log.isEmpty());
	}

	@Test
	void changeListenersFireOnlyOnRealChanges(@TempDir Path dir) {
		SettingsStore store = new SettingsStore(dir.resolve("x.json"), line -> { });
		int[] calls = {0};
		store.onChange(() -> calls[0]++);
		store.set(store.get());
		assertEquals(0, calls[0]);
		store.set(store.get().with(Options.ENABLED, false));
		assertEquals(1, calls[0]);
	}
}
