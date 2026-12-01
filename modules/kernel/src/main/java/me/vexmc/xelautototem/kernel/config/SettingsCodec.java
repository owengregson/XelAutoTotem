package me.vexmc.xelautototem.kernel.config;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import me.vexmc.xelautototem.kernel.config.Choices.BusyPolicy;
import me.vexmc.xelautototem.kernel.config.Choices.InventoryMethod;
import me.vexmc.xelautototem.kernel.config.Choices.Variation;

/**
 * Settings to JSON and back.
 *
 * Reading never fails on content: an option that is missing, of the wrong
 * type or out of range falls back to its default (or is clamped) and the
 * problem is reported in {@link Decoded#notes()}. The only hard failure is
 * text that is not JSON at all.
 *
 * Only Gson calls that exist in 2.8.0 are used, because that is what
 * Minecraft 1.17 ships.
 */
public final class SettingsCodec {
	/** Bumped when the file layout changes in a way that needs migrating. */
	public static final int SCHEMA = 2;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private SettingsCodec() {
	}

	/** The result of reading a settings file. */
	public static final class Decoded {
		private final Settings settings;
		private final List<String> notes;
		private final boolean migrated;

		Decoded(Settings settings, List<String> notes, boolean migrated) {
			this.settings = settings;
			this.notes = notes;
			this.migrated = migrated;
		}

		public Settings settings() {
			return settings;
		}

		/** Human-readable remarks about anything that was repaired or converted. */
		public List<String> notes() {
			return notes;
		}

		/** True when the text was a 1.x settings file and has been converted. */
		public boolean migrated() {
			return migrated;
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static String encode(Settings settings) {
		JsonObject root = new JsonObject();
		root.addProperty("schema", SCHEMA);
		for (Section section : Section.values()) {
			JsonObject object = new JsonObject();
			for (Option option : Options.in(section)) {
				object.add(option.key(), option.encode(settings.get(option)));
			}
			root.add(section.id(), object);
		}
		return GSON.toJson(root) + "\n";
	}

	/**
	 * @throws IllegalArgumentException when the text is not a JSON object
	 */
	@SuppressWarnings("deprecation") // the static JsonParser methods need Gson 2.8.6
	public static Decoded decode(String text) {
		JsonElement parsed;
		try {
			parsed = new JsonParser().parse(text);
		} catch (RuntimeException e) {
			throw new IllegalArgumentException("not valid JSON: " + e.getMessage(), e);
		}
		if (parsed == null || !parsed.isJsonObject()) {
			throw new IllegalArgumentException("expected a JSON object");
		}
		JsonObject root = parsed.getAsJsonObject();
		if (!root.has("schema") && looksLegacy(root)) {
			return fromLegacy(root);
		}
		return fromCurrent(root);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Decoded fromCurrent(JsonObject root) {
		List<String> notes = new ArrayList<>();
		Settings settings = Settings.defaults();
		for (Option option : Options.all()) {
			JsonElement sectionElement = root.get(option.section().id());
			if (sectionElement == null || !sectionElement.isJsonObject()) {
				continue;
			}
			JsonElement raw = sectionElement.getAsJsonObject().get(option.key());
			if (raw == null || raw.isJsonNull()) {
				continue;
			}
			Object value = option.decode(raw);
			if (value == null) {
				notes.add(option + ": could not read " + raw + ", using the default");
				continue;
			}
			Object clean = option.sanitize(value);
			if (!clean.equals(value)) {
				// Either outside the limits or between two steps; both are brought to the nearest allowed value.
				notes.add(option + ": " + option.display(value) + " is not a value this option takes, using "
						+ option.display(clean));
			}
			settings = settings.with(option, clean);
		}
		return new Decoded(settings, notes, false);
	}

	// ---- XelAutoTotem 1.x ----------------------------------------------------
	//
	// The old file was six flat keys:
	//   enabled, legitSwap, checkPotionEffects,
	//   delayInMilliseconds, addRandomDelay, maxRandomDelay

	private static boolean looksLegacy(JsonObject root) {
		return root.has("legitSwap") || root.has("delayInMilliseconds") || root.has("maxRandomDelay");
	}

	private static Decoded fromLegacy(JsonObject root) {
		List<String> notes = new ArrayList<>();
		boolean legit = bool(root, "legitSwap", true);
		Settings settings = (legit ? Preset.LEGIT : Preset.BLATANT).apply(Settings.defaults());
		settings = settings.with(Options.ENABLED, bool(root, "enabled", true));

		// 1.x had one delay for the whole swap: a base plus up to a random extra.
		// The closest equivalent now is a reaction whose typical value is the
		// middle of that.
		int base = Math.max(0, integer(root, "delayInMilliseconds", 0));
		int random = bool(root, "addRandomDelay", true) ? Math.max(0, integer(root, "maxRandomDelay", 0)) : 0;
		int typical = base + random / 2;
		if (legit) {
			if (base > 0 || random > 0) {
				settings = settings.with(Options.REACTION, typical);
				notes.add("delay " + base + " ms + up to " + random + " ms random became a reaction of about "
						+ settings.get(Options.REACTION) + " ms");
			}
		} else {
			settings = settings.with(Options.INVENTORY_METHOD, InventoryMethod.SILENT);
			settings = settings.with(Options.WHEN_BUSY, BusyPolicy.SILENT);
			settings = settings.with(Options.REACTION, typical);
			settings = settings.with(Options.VARIATION, random > 0 ? Variation.NATURAL : Variation.NONE);
		}
		if (root.has("checkPotionEffects")) {
			notes.add("'checkPotionEffects' no longer exists: a pop is now detected directly");
		}
		notes.add(0, "converted settings from XelAutoTotem 1.x (" + (legit ? "Legit" : "Blatant") + " preset)");
		return new Decoded(settings, notes, true);
	}

	private static boolean bool(JsonObject object, String key, boolean fallback) {
		JsonElement element = object.get(key);
		return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()
				? element.getAsBoolean()
				: fallback;
	}

	private static int integer(JsonObject object, String key, int fallback) {
		JsonElement element = object.get(key);
		return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()
				? (int) Math.round(element.getAsDouble())
				: fallback;
	}
}
