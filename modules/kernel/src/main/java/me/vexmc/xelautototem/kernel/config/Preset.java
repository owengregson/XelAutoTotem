package me.vexmc.xelautototem.kernel.config;

import java.util.LinkedHashMap;
import java.util.Map;

import me.vexmc.xelautototem.kernel.config.Choices.BusyPolicy;
import me.vexmc.xelautototem.kernel.config.Choices.InventoryMethod;
import me.vexmc.xelautototem.kernel.config.Choices.MouseStyle;
import me.vexmc.xelautototem.kernel.config.Choices.Spread;
import me.vexmc.xelautototem.kernel.config.Choices.UserInput;
import me.vexmc.xelautototem.kernel.config.Choices.Variation;

/**
 * Ready-made answers to "how fast and how visible".
 *
 * A preset only sets the options that decide method, timing and cursor
 * behaviour. Triggers, hotbar slots and the display are left as the player
 * has them.
 */
public enum Preset implements Labeled {
	LEGIT("Legit", "Plays like a practised hand: human reaction times and a real cursor path through the inventory.") {
		@Override
		void define(Builder b) {
			b.set(Options.HOTBAR_FIRST, true);
			b.set(Options.INVENTORY_METHOD, InventoryMethod.HOVER_SWAP);
			b.set(Options.WHEN_BUSY, BusyPolicy.TAKE_OVER);
			b.set(Options.REACTION, 175);
			b.set(Options.KEY_GAP, 80);
			b.set(Options.INVENTORY_OPEN, 115);
			b.set(Options.DWELL, 75);
			b.set(Options.CLOSE, 135);
			b.set(Options.VARIATION, Variation.NATURAL);
			b.set(Options.SPREAD, Spread.HUMAN);
			b.set(Options.LAPSE, 4);
			b.set(Options.BUDGET, 0);
			b.set(Options.MOUSE_STYLE, MouseStyle.HUMAN);
			b.set(Options.MOUSE_SPEED, 100);
			b.set(Options.MOUSE_CURVE, 100);
			b.set(Options.MOUSE_TREMOR, 100);
			b.set(Options.MOUSE_OVERSHOOT, 18);
			b.set(Options.MOUSE_SCATTER, 55);
			b.set(Options.MOUSE_CAPTURE, true);
			b.set(Options.MOUSE_USER, UserInput.BLEND);
			b.set(Options.RESTOCK_CALM, 3);
		}
	},
	QUICK("Quick", "The same techniques at the pace of a very fast player. Still nothing a hand could not do.") {
		@Override
		void define(Builder b) {
			b.set(Options.HOTBAR_FIRST, true);
			b.set(Options.INVENTORY_METHOD, InventoryMethod.HOVER_SWAP);
			b.set(Options.WHEN_BUSY, BusyPolicy.TAKE_OVER);
			b.set(Options.REACTION, 95);
			b.set(Options.KEY_GAP, 65);
			b.set(Options.INVENTORY_OPEN, 60);
			b.set(Options.DWELL, 40);
			b.set(Options.CLOSE, 70);
			b.set(Options.VARIATION, Variation.NATURAL);
			b.set(Options.SPREAD, Spread.HUMAN);
			b.set(Options.LAPSE, 1);
			b.set(Options.BUDGET, 0);
			b.set(Options.MOUSE_STYLE, MouseStyle.HUMAN);
			b.set(Options.MOUSE_SPEED, 160);
			b.set(Options.MOUSE_CURVE, 80);
			b.set(Options.MOUSE_TREMOR, 80);
			b.set(Options.MOUSE_OVERSHOOT, 10);
			b.set(Options.MOUSE_SCATTER, 45);
			b.set(Options.MOUSE_CAPTURE, true);
			b.set(Options.MOUSE_USER, UserInput.BLEND);
			b.set(Options.RESTOCK_CALM, 2);
		}
	},
	BLATANT("Blatant", "No delays and no inventory screen. As fast as the game allows, and obviously not a person.") {
		@Override
		void define(Builder b) {
			b.set(Options.HOTBAR_FIRST, false);
			b.set(Options.INVENTORY_METHOD, InventoryMethod.SILENT);
			b.set(Options.WHEN_BUSY, BusyPolicy.SILENT);
			b.set(Options.REACTION, 0);
			b.set(Options.KEY_GAP, 0);
			b.set(Options.INVENTORY_OPEN, 0);
			b.set(Options.DWELL, 0);
			b.set(Options.CLOSE, 0);
			b.set(Options.VARIATION, Variation.NONE);
			b.set(Options.SPREAD, Spread.UNIFORM);
			b.set(Options.LAPSE, 0);
			b.set(Options.BUDGET, 0);
			b.set(Options.MOUSE_STYLE, MouseStyle.INSTANT);
			b.set(Options.MOUSE_SPEED, 400);
			b.set(Options.MOUSE_CURVE, 0);
			b.set(Options.MOUSE_TREMOR, 0);
			b.set(Options.MOUSE_OVERSHOOT, 0);
			b.set(Options.MOUSE_SCATTER, 0);
			b.set(Options.MOUSE_CAPTURE, true);
			b.set(Options.MOUSE_USER, UserInput.OVERRIDE);
			b.set(Options.RESTOCK_CALM, 0);
		}
	};

	private final String label;
	private final String hint;
	private final Map<Option<?>, Object> values = new LinkedHashMap<>();

	Preset(String label, String hint) {
		this.label = label;
		this.hint = hint;
		define(new Builder(values));
	}

	abstract void define(Builder builder);

	@Override
	public String label() {
		return label;
	}

	@Override
	public String hint() {
		return hint;
	}

	/** The given settings with this preset's values laid over them. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public Settings apply(Settings settings) {
		Settings out = settings;
		for (Map.Entry<Option<?>, Object> entry : values.entrySet()) {
			out = out.with((Option) entry.getKey(), entry.getValue());
		}
		return out;
	}

	/** Whether every option this preset governs currently has the preset's value. */
	public boolean matches(Settings settings) {
		for (Map.Entry<Option<?>, Object> entry : values.entrySet()) {
			if (!entry.getValue().equals(settings.get(entry.getKey()))) {
				return false;
			}
		}
		return true;
	}

	/** The preset the settings currently equal, or null when they have been customised. */
	public static Preset of(Settings settings) {
		for (Preset preset : values()) {
			if (preset.matches(settings)) {
				return preset;
			}
		}
		return null;
	}

	static final class Builder {
		private final Map<Option<?>, Object> target;

		Builder(Map<Option<?>, Object> target) {
			this.target = target;
		}

		<T> void set(Option<T> option, T value) {
			target.put(option, option.sanitize(value));
		}
	}
}
