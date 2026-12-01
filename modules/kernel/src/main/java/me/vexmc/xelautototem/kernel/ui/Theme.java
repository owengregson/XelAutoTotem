package me.vexmc.xelautototem.kernel.ui;

/** Colours of the mod's own interface, 0xAARRGGBB. */
final class Theme {
	private Theme() {
	}

	/** Dims the game behind the settings screen. */
	static final int SCRIM = 0xB0080A0C;
	static final int PANEL = 0xF0111417;
	static final int PANEL_EDGE = 0xFF2A3036;
	static final int ROW_HOVER = 0x18FFFFFF;
	static final int DIVIDER = 0xFF22272C;

	/** The gold of a Totem of Undying. */
	static final int ACCENT = 0xFFE9C46A;
	static final int ACCENT_DIM = 0xFF8C7436;
	/** The green of its eyes. */
	static final int LIVE = 0xFF5CD68D;
	static final int WARN = 0xFFF2A65A;
	static final int BAD = 0xFFE5604D;

	static final int TEXT = 0xFFECEFF1;
	static final int TEXT_SOFT = 0xFF9AA4AD;
	static final int TEXT_OFF = 0xFF5B646C;

	static final int TRACK = 0xFF262C32;
	static final int TRACK_OFF = 0xFF1B1F23;
	static final int KNOB = 0xFFECEFF1;
	static final int BUTTON = 0xFF1C2126;
	static final int BUTTON_HOVER = 0xFF2A3138;

	/** The same colour with another opacity, 0 to 255. */
	static int alpha(int argb, int alpha) {
		return (argb & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
	}
}
