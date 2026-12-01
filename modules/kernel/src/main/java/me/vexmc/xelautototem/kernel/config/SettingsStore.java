package me.vexmc.xelautototem.kernel.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Holds the live {@link Settings} snapshot and keeps it on disk.
 *
 * The snapshot is swapped by reference: readers take {@link #get()} once and
 * work with that. Saving writes a temporary file and moves it into place, so
 * a crash mid-save cannot leave a truncated settings file behind.
 */
public final class SettingsStore {
	private final Path file;
	private final Consumer<String> log;
	private final List<Runnable> listeners = new ArrayList<>();
	private volatile Settings current = Settings.defaults();

	/**
	 * @param file where the settings live, normally {@code config/xelautototem.json}
	 * @param log  receives one line per noteworthy event
	 */
	public SettingsStore(Path file, Consumer<String> log) {
		this.file = file;
		this.log = log;
	}

	public Settings get() {
		return current;
	}

	public Path file() {
		return file;
	}

	/** Replaces the snapshot without touching the disk. Call {@link #save()} when the edit is done. */
	public void set(Settings settings) {
		if (!settings.equals(current)) {
			current = settings;
			for (Runnable listener : listeners) {
				listener.run();
			}
		}
	}

	/** Runs after every change to the snapshot. */
	public void onChange(Runnable listener) {
		listeners.add(listener);
	}

	/** Reads the file, creating it with defaults when it does not exist. Never throws. */
	public void load() {
		if (!Files.isRegularFile(file)) {
			current = Settings.defaults();
			save();
			return;
		}
		try {
			String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
			SettingsCodec.Decoded decoded = SettingsCodec.decode(text);
			for (String note : decoded.notes()) {
				log.accept("settings: " + note);
			}
			if (decoded.migrated()) {
				backup("v1");
			}
			set(decoded.settings());
			if (decoded.migrated() || !decoded.notes().isEmpty()) {
				save();
			}
		} catch (IllegalArgumentException e) {
			log.accept("settings: " + file.getFileName() + " is " + e.getMessage()
					+ "; it was kept as a .broken copy and defaults are in use");
			backup("broken");
			current = Settings.defaults();
			save();
		} catch (IOException e) {
			log.accept("settings: could not read " + file + " (" + e + "); defaults are in use");
			current = Settings.defaults();
		}
	}

	/** Writes the current snapshot. Never throws. */
	public void save() {
		try {
			Path parent = file.toAbsolutePath().getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.write(temp, SettingsCodec.encode(current).getBytes(StandardCharsets.UTF_8));
			try {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (IOException atomicMoveUnsupported) {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			log.accept("settings: could not save " + file + " (" + e + ")");
		}
	}

	private void backup(String suffix) {
		try {
			Path target = file.resolveSibling(file.getFileName() + "." + suffix);
			Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			log.accept("settings: could not back up " + file + " (" + e + ")");
		}
	}
}
