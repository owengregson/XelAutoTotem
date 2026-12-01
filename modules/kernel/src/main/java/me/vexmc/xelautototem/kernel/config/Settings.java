package me.vexmc.xelautototem.kernel.config;

import java.util.Arrays;
import java.util.List;

/**
 * An immutable snapshot of every option's value.
 *
 * The engine reads one snapshot for the whole of a tick, and the settings
 * screen replaces the snapshot by reference, so nothing ever observes a
 * half-applied change.
 */
public final class Settings {
	private static final Settings DEFAULTS = buildDefaults();

	private final Object[] values;

	private Settings(Object[] values) {
		this.values = values;
	}

	public static Settings defaults() {
		return DEFAULTS;
	}

	private static Settings buildDefaults() {
		List<Option<?>> options = Options.all();
		Object[] values = new Object[options.size()];
		for (Option<?> option : options) {
			values[option.ordinal] = option.fallback();
		}
		return new Settings(values);
	}

	@SuppressWarnings("unchecked")
	public <T> T get(Option<T> option) {
		return (T) values[option.ordinal];
	}

	/** A copy with one option changed. The value is brought within the option's limits. */
	public <T> Settings with(Option<T> option, T value) {
		T clean = option.sanitize(value);
		if (clean.equals(values[option.ordinal])) {
			return this;
		}
		Object[] copy = values.clone();
		copy[option.ordinal] = clean;
		return new Settings(copy);
	}

	/** A copy with one option back at its default. */
	public <T> Settings reset(Option<T> option) {
		return with(option, option.fallback());
	}

	public <T> boolean isDefault(Option<T> option) {
		return option.fallback().equals(values[option.ordinal]);
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof Settings && Arrays.equals(values, ((Settings) other).values);
	}

	@Override
	public int hashCode() {
		return Arrays.hashCode(values);
	}
}
