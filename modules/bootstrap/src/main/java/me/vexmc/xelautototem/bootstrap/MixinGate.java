package me.vexmc.xelautototem.bootstrap;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Registers the mixins of the adapter that matches the running game.
 *
 * {@code fabric.mod.json} lists a single, empty mixin config whose plugin is
 * this class. When Mixin loads that config, the plugin adds the real config of
 * the selected adapter. Configs written for other Minecraft versions are never
 * parsed, so their targets, refmaps and Java levels cannot get in the way.
 */
public final class MixinGate implements IMixinConfigPlugin {
	@Override
	public void onLoad(String mixinPackage) {
		AdapterResolver.Resolution resolution = AdapterResolver.resolve();
		if (resolution.supported() && resolution.mixinConfig() != null) {
			Mixins.addConfiguration(resolution.mixinConfig());
		}
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return true;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}
}
