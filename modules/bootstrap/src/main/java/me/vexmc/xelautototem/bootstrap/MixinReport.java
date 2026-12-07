package me.vexmc.xelautototem.bootstrap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * What became of the mod's mixins in this launch.
 *
 * The mixins are set up never to stop the game: the config is not required
 * and no hook insists on being installed. The price of that is that a hook
 * could go missing quietly, for example because another mod has rewritten the
 * method it belongs in. This class is how the mod finds out. {@link MixinGate}
 * reports every mixin as Mixin applies it, and for each one this checks that
 * the game's class really does call every hook the mixin was meant to add.
 *
 * Nothing is logged from here, because this runs inside class loading. The
 * adapter collects {@link #newProblems()} on the client thread and logs them.
 */
public final class MixinReport {
	private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
	/** Every member a mixin adds to a game class starts with this (see xat.MixinPolicy). */
	private static final String PREFIX = "xelautototem$";

	private static final Set<String> applied = new HashSet<>();
	private static final List<String> problems = new ArrayList<>();
	private static boolean consulted;
	private static int handedOut;

	private MixinReport() {
	}

	// ---- written by MixinGate ----------------------------------------------------------

	static synchronized void asked() {
		consulted = true;
	}

	static synchronized void problem(String text) {
		problems.add(text);
	}

	static void applied(String targetClassName, ClassNode target, String mixinClassName, IMixinInfo info) {
		String name = simpleName(mixinClassName);
		// Looked at before taking the lock: reading the mixin goes back into Mixin.
		List<String> missing = new ArrayList<>();
		ClassNode mixin = info.getClassNode(ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		for (MethodNode method : mixin.methods) {
			if (isHook(method) && !calls(target, method.name)) {
				String hook = method.name.startsWith(PREFIX) ? method.name.substring(PREFIX.length()) : method.name;
				missing.add("could not install the hook '" + hook + "' of " + name + " in " + targetClassName
						+ "; another mod has probably changed that part of the game");
			}
		}
		synchronized (MixinReport.class) {
			applied.add(name);
			problems.addAll(missing);
		}
	}

	private static boolean isHook(MethodNode method) {
		return has(method.visibleAnnotations) || has(method.invisibleAnnotations);
	}

	private static boolean has(List<AnnotationNode> annotations) {
		if (annotations != null) {
			for (AnnotationNode annotation : annotations) {
				if (INJECT.equals(annotation.desc)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Whether the game's class calls the hook somewhere. Mixin copies a hook
	 * into the target class under a longer name that ends in the hook's own
	 * name, and puts a call to it at the place the hook asked for.
	 */
	private static boolean calls(ClassNode target, String hook) {
		for (MethodNode method : target.methods) {
			for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
				if (insn instanceof MethodInsnNode) {
					MethodInsnNode call = (MethodInsnNode) insn;
					if (call.owner.equals(target.name) && call.name.endsWith(hook)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static String simpleName(String className) {
		return className.substring(className.lastIndexOf('.') + 1);
	}

	// ---- read by the bootstrap, the adapter and the self-test -------------------------

	/** Whether Mixin loaded the mod's config and asked for its mixins. False means none can ever apply. */
	public static synchronized boolean consulted() {
		return consulted;
	}

	/**
	 * Whether the mixin with this simple class name has been applied. A mixin is
	 * applied when the class it targets is first loaded, so false can also mean
	 * "not yet".
	 */
	public static synchronized boolean applied(String mixin) {
		return applied.contains(mixin);
	}

	public static synchronized int appliedCount() {
		return applied.size();
	}

	/** Every problem found so far. Empty in a healthy session. */
	public static synchronized List<String> problems() {
		return Collections.unmodifiableList(new ArrayList<>(problems));
	}

	/** The problems found since this was last called. */
	public static synchronized List<String> newProblems() {
		if (handedOut == problems.size()) {
			return Collections.emptyList();
		}
		List<String> fresh = new ArrayList<>(problems.subList(handedOut, problems.size()));
		handedOut = problems.size();
		return fresh;
	}
}
