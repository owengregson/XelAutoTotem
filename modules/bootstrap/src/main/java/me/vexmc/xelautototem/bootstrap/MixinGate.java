package me.vexmc.xelautototem.bootstrap;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Hands Mixin the mixins of the adapter that matches the running game.
 *
 * The mod has exactly one mixin config, {@code xelautototem.mixins.json},
 * listed in {@code fabric.mod.json} like any other mod's. The config names no
 * mixins itself. This class is its plugin, and {@link #getMixins()} is the
 * hook Mixin provides for a plugin to add to the list: it returns the classes
 * of the one adapter built for this Minecraft version. The mixins of the other
 * adapters in the jar are never named, so Mixin never reads them.
 *
 * Everything here stays inside what Mixin asks a plugin to do. In particular
 * this class never calls into Mixin itself: no configs are registered at run
 * time and no global setting is changed. Version 2.0.0 registered the adapter's
 * config from {@link #onLoad}, which Mixin calls while it is walking its list
 * of configs; adding to that list there made Mixin fail for the whole game
 * whenever another mod's config came after this one (issue #3). A build check
 * (xat.MixinPolicy) now refuses a bootstrap that refers to that API at all.
 *
 * Nothing in here may throw either. Mixin calls these methods while it sets up
 * every mod's mixins, so an exception here would not just switch this mod off,
 * it would stop the game.
 */
public final class MixinGate implements IMixinConfigPlugin {
	@Override
	public void onLoad(String mixinPackage) {
		// Deliberately empty. See the class comment.
	}

	@Override
	public String getRefMapperConfig() {
		// The config names its own (empty) refmap; this is not asked.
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
		try {
			List<String> mixins = AdapterResolver.resolve().mixins();
			MixinReport.asked();
			return mixins.isEmpty() ? null : new ArrayList<>(mixins);
		} catch (Throwable t) {
			MixinReport.problem("the list of mixins could not be worked out (" + t + ")");
			return null;
		}
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
		try {
			MixinReport.applied(targetClassName, targetClass, mixinClassName, mixinInfo);
		} catch (Throwable t) {
			// Only the report is lost. The mixin itself has been applied.
		}
	}
}
