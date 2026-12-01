package me.vexmc.xelautototem.kernel.config;

import java.util.function.Predicate;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import me.vexmc.xelautototem.kernel.util.Maths;

/**
 * One configurable value: its storage key, default, limits and the text shown
 * for it. Options are declared once, in {@link Options}; the settings file,
 * the presets and the in-game screen are all driven by that list, so adding an
 * option there is the whole job.
 *
 * @param <T> the immutable value type
 */
public abstract class Option<T> {
	private final Section section;
	private final String key;
	private final String label;
	private final String description;
	private final T fallback;
	private Predicate<Settings> relevant = settings -> true;
	int ordinal = -1;

	Option(Section section, String key, String label, String description, T fallback) {
		this.section = section;
		this.key = key;
		this.label = label;
		this.description = description;
		this.fallback = fallback;
	}

	public Section section() {
		return section;
	}

	/** Name inside the section's object in the settings file. */
	public String key() {
		return key;
	}

	public String label() {
		return label;
	}

	public String description() {
		return description;
	}

	public T fallback() {
		return fallback;
	}

	/** Whether this option has any effect under the given settings. Irrelevant options are greyed out. */
	public boolean relevant(Settings settings) {
		return relevant.test(settings);
	}

	Option<T> when(Predicate<Settings> condition) {
		this.relevant = condition;
		return this;
	}

	/** Brings any value of the right type back inside this option's limits. */
	public abstract T sanitize(T value);

	abstract JsonElement encode(T value);

	/** Reads a value, or returns null when the element cannot be understood. */
	abstract T decode(JsonElement element);

	/** The value as shown to the player. */
	public abstract String display(T value);

	@Override
	public String toString() {
		return section.id() + "." + key;
	}

	// ---- concrete kinds ------------------------------------------------------

	public static final class Toggle extends Option<Boolean> {
		Toggle(Section section, String key, String label, String description, boolean fallback) {
			super(section, key, label, description, fallback);
		}

		@Override
		public Boolean sanitize(Boolean value) {
			return value;
		}

		@Override
		JsonElement encode(Boolean value) {
			return new JsonPrimitive(value);
		}

		@Override
		Boolean decode(JsonElement element) {
			return element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean() ? element.getAsBoolean() : null;
		}

		@Override
		public String display(Boolean value) {
			return value ? "On" : "Off";
		}
	}

	public static final class Number extends Option<Integer> {
		private final int min;
		private final int max;
		private final int step;
		private final String unit;
		private final String zeroLabel;

		Number(Section section, String key, String label, String description, int fallback, int min, int max, int step,
				String unit, String zeroLabel) {
			super(section, key, label, description, fallback);
			this.min = min;
			this.max = max;
			this.step = step;
			this.unit = unit;
			this.zeroLabel = zeroLabel;
		}

		public int min() {
			return min;
		}

		public int max() {
			return max;
		}

		public int step() {
			return step;
		}

		@Override
		public Integer sanitize(Integer value) {
			int clamped = Maths.clamp(value, min, max);
			return min + Math.round((clamped - min) / (float) step) * step;
		}

		@Override
		JsonElement encode(Integer value) {
			return new JsonPrimitive(value);
		}

		@Override
		Integer decode(JsonElement element) {
			if (isNumber(element)) {
				return (int) Math.round(element.getAsDouble());
			}
			// Settings written before delays became a single typical value stored a
			// {min, max} pair here. Its middle is the closest equivalent.
			if (element.isJsonObject()) {
				JsonObject pair = element.getAsJsonObject();
				if (isNumber(pair.get("min")) && isNumber(pair.get("max"))) {
					return (int) Math.round((pair.get("min").getAsDouble() + pair.get("max").getAsDouble()) / 2);
				}
			}
			return null;
		}

		public String unit() {
			return unit;
		}

		/** Text shown in place of the number when the value is zero, or null. */
		public String zeroLabel() {
			return zeroLabel;
		}

		@Override
		public String display(Integer value) {
			if (value == 0 && zeroLabel != null) {
				return zeroLabel;
			}
			return value + unit;
		}
	}

	public static final class Choice<E extends Enum<E> & Labeled> extends Option<E> {
		private final E[] values;

		Choice(Section section, String key, String label, String description, E fallback) {
			super(section, key, label, description, fallback);
			this.values = fallback.getDeclaringClass().getEnumConstants();
		}

		public E[] values() {
			return values;
		}

		public E next(E current, int direction) {
			int index = Math.floorMod(current.ordinal() + direction, values.length);
			return values[index];
		}

		@Override
		public E sanitize(E value) {
			return value;
		}

		@Override
		JsonElement encode(E value) {
			return new JsonPrimitive(value.name().toLowerCase(java.util.Locale.ROOT));
		}

		@Override
		E decode(JsonElement element) {
			if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
				return null;
			}
			String name = element.getAsString();
			for (E value : values) {
				if (value.name().equalsIgnoreCase(name)) {
					return value;
				}
			}
			return null;
		}

		@Override
		public String display(E value) {
			return value.label();
		}
	}

	/** A set of hotbar slots, stored as nine bits (bit 0 is the leftmost slot). */
	public static final class Slots extends Option<Integer> {
		public static final int ALL = 0x1FF;

		Slots(Section section, String key, String label, String description, int fallback) {
			super(section, key, label, description, fallback);
		}

		@Override
		public Integer sanitize(Integer value) {
			return value & ALL;
		}

		@Override
		JsonElement encode(Integer value) {
			com.google.gson.JsonArray array = new com.google.gson.JsonArray();
			for (int slot = 0; slot < 9; slot++) {
				if ((value & (1 << slot)) != 0) {
					array.add(new JsonPrimitive(slot + 1));
				}
			}
			return array;
		}

		@Override
		Integer decode(JsonElement element) {
			if (!element.isJsonArray()) {
				return null;
			}
			int mask = 0;
			for (JsonElement entry : element.getAsJsonArray()) {
				if (!isNumber(entry)) {
					return null;
				}
				int slot = entry.getAsInt();
				if (slot >= 1 && slot <= 9) {
					mask |= 1 << (slot - 1);
				}
			}
			return mask;
		}

		@Override
		public String display(Integer value) {
			if (value == ALL) {
				return "All";
			}
			if (value == 0) {
				return "None";
			}
			StringBuilder out = new StringBuilder();
			for (int slot = 0; slot < 9; slot++) {
				if ((value & (1 << slot)) != 0) {
					out.append(slot + 1);
				}
			}
			return out.toString();
		}
	}

	private static boolean isNumber(JsonElement element) {
		return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber();
	}
}
