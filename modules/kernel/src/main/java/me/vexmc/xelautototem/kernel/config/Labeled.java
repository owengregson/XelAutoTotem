package me.vexmc.xelautototem.kernel.config;

/** An enum constant that knows how to present itself in the settings screen. */
public interface Labeled {
	String label();

	/** One line explaining this particular choice. */
	String hint();
}
