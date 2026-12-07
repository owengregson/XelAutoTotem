package me.vexmc.xelautototem.mc;

import java.nio.file.Path;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.mojang.blaze3d.platform.InputConstants;

import me.vexmc.xelautototem.bootstrap.AdapterEntry;
import me.vexmc.xelautototem.bootstrap.MixinReport;
import me.vexmc.xelautototem.kernel.XatCore;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.mc.seam.Huds;
import me.vexmc.xelautototem.mc.seam.Keys;
import me.vexmc.xelautototem.mc.seam.Screens;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;

/**
 * The adapter's front door: builds the kernel around this version's
 * {@link McGame} and connects the game's events to it.
 *
 * This class is compiled once per supported Minecraft version. Everything in
 * it is written against names that are the same on all of them; whatever
 * differs is behind a class in the {@code seam} package.
 */
public final class McEntry implements AdapterEntry {
	private static final Logger LOGGER = LogManager.getLogger("XelAutoTotem");

	private XatCore core;

	@Override
	public void start() {
		FabricLoader loader = FabricLoader.getInstance();
		Path config = loader.getConfigDir().resolve("xelautototem.json");
		String version = loader.getModContainer("xelautototem")
				.map(mod -> mod.getMetadata().getVersion().getFriendlyString())
				.orElse("dev");

		McGame game = new McGame();
		core = new XatCore(game, config, version, line -> LOGGER.info("[XelAutoTotem] {}", line));
		game.anyDeathProtection(() -> core.settings().get().get(Options.ANY_DEATH_PROTECTION));
		game.movePointer(() -> core.settings().get().get(Options.MOUSE_POINTER));
		Hooks.install(core);

		KeyMapping toggleKey = Keys.register("key.xelautototem.toggle", InputConstants.UNKNOWN.getValue());
		KeyMapping settingsKey = Keys.register("key.xelautototem.settings", InputConstants.KEY_K);

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			reportMixinTrouble();
			while (toggleKey.consumeClick()) {
				core.toggle();
			}
			while (settingsKey.consumeClick()) {
				if (Screens.current(client) == null) {
					Screens.show(client, new XatScreen(null, core));
				}
			}
			core.onTick();
		});

		Huds.register(core::renderHud);
		startSelfTestIfAsked(game);
		LOGGER.info("[XelAutoTotem] {} ready on Minecraft {}", version,
				loader.getModContainer("minecraft").map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?"));
	}

	@Override
	public Object modMenuApi() {
		return new McModMenu();
	}

	/**
	 * The mixins never stop the game when they cannot be applied, so a missing
	 * hook has to be said out loud instead. A mixin is applied when the class
	 * it targets is first loaded, which for some is long after start-up, so
	 * this looks every tick. Almost always there is nothing to see.
	 */
	private static void reportMixinTrouble() {
		for (String problem : MixinReport.newProblems()) {
			LOGGER.warn("[XelAutoTotem] {}. The mod keeps running without it.", problem);
		}
		if (Hooks.tick()) {
			LOGGER.warn("[XelAutoTotem] The frame hook is not running, so the cursor will be moved once per tick instead.");
		}
	}

	/**
	 * The verification build carries a scripted in-game test next to this
	 * class. It is looked up by name so that the released jar, which does not
	 * contain it, has no reference to it at all.
	 */
	private void startSelfTestIfAsked(McGame game) {
		String nonce = System.getProperty("xelautototem.selftest");
		if (nonce == null || nonce.isEmpty()) {
			return;
		}
		try {
			Class<?> type = Class.forName(McEntry.class.getPackage().getName() + ".selftest.SelfTest");
			type.getMethod("start", XatCore.class, me.vexmc.xelautototem.kernel.port.GamePort.class, String.class)
					.invoke(null, core, game, nonce);
		} catch (ClassNotFoundException e) {
			LOGGER.warn("[XelAutoTotem] A self-test was requested, but this is a release build without one.");
		} catch (ReflectiveOperationException e) {
			LOGGER.error("[XelAutoTotem] The self-test could not start.", e);
		}
	}
}
