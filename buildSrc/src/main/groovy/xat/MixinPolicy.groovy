package xat

import groovy.json.JsonSlurper
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes
import org.objectweb.asm.commons.ClassRemapper
import org.objectweb.asm.commons.Remapper
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

/**
 * The rules that keep this mod's mixins from ever getting in another mod's
 * way, checked against the compiled classes every time the jar is assembled.
 *
 * Mixins from different mods are merged into the same game classes, and most
 * of what goes wrong between mods goes wrong there. Each rule below removes
 * one way of colliding. They are deliberately stricter than Mixin itself:
 *
 * 1. Only {@code @Inject}, {@code @Accessor} and {@code @Invoker}. Any number
 *    of mods can inject at the same place and each gets its call. Redirects,
 *    overwrites and constant or argument modifiers claim a piece of the
 *    method for one mod, and the second mod to claim it fails.
 * 2. Injections only at HEAD, RETURN or TAIL. Those exist in every method,
 *    whatever else has been done to it. A point inside the body (a call, a
 *    field access) is gone as soon as another mod redirects or removes it.
 * 3. No captured locals and no demand that an injection succeeds. A hook that
 *    cannot be installed is reported by MixinReport and the game carries on.
 * 4. Every member a mixin adds to a game class is named xelautototem$...,
 *    hooks are private, and mixins add no fields, no interfaces and no static
 *    initialiser, so nothing can clash by name with the game or another mod.
 * 5. A hook only calls this mod's own code. What the mod does happens in
 *    ordinary classes; the injected method is a one-line bridge.
 * 6. Mixins live in their own package with nothing else in it, and each
 *    adapter lists exactly the mixins it has.
 * 7. Outside the mixins, the mod uses nothing of Mixin except the interface a
 *    config plugin implements. It never registers configs at run time and
 *    never touches Mixin's global settings; both act on every mod at once.
 * 8. The one mixin config is not "required", demands no injection, and names
 *    its own refmap, so a problem with these mixins cannot stop the game.
 *
 * To allow something new, change the rule here and say why it cannot collide.
 */
final class MixinPolicy {
	static final String MEMBER_PREFIX = 'xelautototem$'
	static final String CONFIG = 'xelautototem.mixins.json'
	static final String CONFIG_PACKAGE = 'me.vexmc.xelautototem.mixin'
	static final String OWN_CODE = 'me/vexmc/xelautototem/'
	static final String PLUGIN_API = 'org/spongepowered/asm/mixin/extensibility/'

	static final String MIXIN = 'Lorg/spongepowered/asm/mixin/Mixin;'
	static final String INJECT = 'Lorg/spongepowered/asm/mixin/injection/Inject;'
	static final String ACCESSOR = 'Lorg/spongepowered/asm/mixin/gen/Accessor;'
	static final String INVOKER = 'Lorg/spongepowered/asm/mixin/gen/Invoker;'
	static final List<String> MIXIN_LIBRARIES = ['Lorg/spongepowered/', 'Lcom/llamalad7/mixinextras/']
	static final Set<String> SAFE_POINTS = ['HEAD', 'RETURN', 'TAIL'] as Set
	static final List<String> CALLBACKS = [
			'org/spongepowered/asm/mixin/injection/callback/CallbackInfo',
			'org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable'
	]

	private MixinPolicy() {}

	/**
	 * Checks one adapter as it comes out of its project, before relocation.
	 *
	 * @param label   what to call this adapter in a message
	 * @param classes entry name to class bytes, mixins and ordinary classes alike
	 * @param listed  the mixins the adapter says it has, relative to the mixin package
	 */
	static List<String> checkAdapter(String label, Map<String, byte[]> classes, Collection<String> listed) {
		List<String> problems = []
		Set<String> found = new TreeSet<>()
		classes.each { String entry, byte[] bytes ->
			if (!entry.endsWith('.class')) return
			if (entry.startsWith(UniversalJar.MIXIN_PACKAGE)) {
				String name = entry.substring(UniversalJar.MIXIN_PACKAGE.length(), entry.length() - 6).replace('/', '.')
				found << name
				checkMixin("${label}: ${name}".toString(), bytes, problems)
			} else {
				checkOrdinaryClass("${label}: ${entry}".toString(), bytes, problems)
			}
		}
		(found - new TreeSet<>(listed)).each { problems << "${label}: ${it} is in the mixin package but is not listed as a mixin".toString() }
		(new TreeSet<>(listed) - found).each { problems << "${label}: ${it} is listed as a mixin but there is no such class".toString() }
		return problems
	}

	/** Rule 7, for a class that is not a mixin: the kernel, the bootstrap and the adapters' own classes. */
	static void checkOrdinaryClass(String label, byte[] bytes, List<String> problems) {
		Set<String> offending = new TreeSet<>()
		referencedTypes(bytes).each { String type ->
			if (type.startsWith('org/spongepowered/') && !type.startsWith(PLUGIN_API)) offending << type
			if (type.startsWith('com/llamalad7/mixinextras/')) offending << type
		}
		offending.each {
			problems << "${label} uses ${it.replace('/', '.')}. Outside mixin classes only the config plugin interface (${PLUGIN_API.replace('/', '.')}*) may be used; registering configs or changing Mixin's settings at run time acts on every mod (rule 7)".toString()
		}
	}

	/** Rule 8, for the jar as a whole. */
	static List<String> checkConfigs(Map<String, byte[]> resources) {
		List<String> problems = []
		def slurper = new JsonSlurper()
		List<String> configs = resources.keySet().findAll { it.endsWith('.mixins.json') }.toList().sort()
		if (configs != [CONFIG]) {
			problems << "the jar must hold exactly one mixin config, ${CONFIG}, but holds ${configs}".toString()
			return problems
		}
		def mod = slurper.parse(resources['fabric.mod.json'])
		if (mod.mixins != [CONFIG]) problems << "fabric.mod.json must list exactly [\"${CONFIG}\"] under mixins, not ${mod.mixins}".toString()

		def config = slurper.parse(resources[CONFIG])
		if (config.required != false) problems << "${CONFIG}: \"required\" must be false, so a mixin that cannot be applied is skipped instead of stopping the game".toString()
		if (config.injectors?.defaultRequire != 0) problems << "${CONFIG}: injectors.defaultRequire must be 0, so a hook that finds no place is left out instead of stopping the game".toString()
		if (config.compatibilityLevel != 'JAVA_16') problems << "${CONFIG}: \"compatibilityLevel\" must be JAVA_16, the level the mixin classes are stamped with (UniversalJar.MIXIN_CLASS_VERSION)".toString()
		if (config.package != CONFIG_PACKAGE) problems << "${CONFIG}: \"package\" must be ${CONFIG_PACKAGE}".toString()
		if (!config.plugin) problems << "${CONFIG}: needs the plugin that supplies the running version's mixins".toString()
		if (!config.refmap || !resources.containsKey(config.refmap as String)) {
			problems << "${CONFIG}: must name a refmap that is in the jar; without one Mixin reads \"mixin.refmap.json\", which may be some other mod's file".toString()
		}
		['mixins', 'client', 'server'].each { String key ->
			if (config[key]) problems << "${CONFIG}: \"${key}\" must be empty; the plugin supplies the mixins of the one adapter that matches the game".toString()
		}
		return problems
	}

	// ---- one mixin class --------------------------------------------------------------

	private static void checkMixin(String label, byte[] bytes, List<String> problems) {
		ClassNode node = new ClassNode()
		new ClassReader(bytes).accept(node, 0)
		Closure<Void> no = { String text -> problems << "${label} ${text}".toString(); null }

		if (!annotations(node.visibleAnnotations, node.invisibleAnnotations).any { it.desc == MIXIN }) {
			no('is in the mixin package but has no @Mixin annotation; only mixins may live there (rule 6)')
			return
		}
		boolean ownInnerClasses = node.innerClasses.any { it.name.startsWith(node.name + '$') }
		if (node.name.contains('$') || ownInnerClasses || node.nestMembers || node.nestHostClass) {
			no('has a nested or anonymous class or a lambda; keep that code in an ordinary class (rule 5)')
		}
		if (node.recordComponents || node.permittedSubclasses) {
			no('is a record or a sealed type; a mixin is a plain abstract class or interface (rule 5)')
		}
		boolean accessorMixin = (node.access & Opcodes.ACC_INTERFACE) != 0
		if (!accessorMixin) {
			if ((node.access & Opcodes.ACC_ABSTRACT) == 0) no('must be an abstract class')
			if (node.superName != 'java/lang/Object') no('must not extend anything (rule 4)')
			if (node.interfaces) no("adds the interfaces ${node.interfaces} to a game class (rule 4)")
		}
		if (node.fields) no("adds the fields ${node.fields*.name} to a game class; keep state in an ordinary class (rule 4)")

		node.methods.each { MethodNode method ->
			if (method.name == '<init>') return
			String where = "${label}.${method.name}".toString()
			Closure<Void> bad = { String text -> problems << "${where} ${text}".toString(); null }
			if (method.name == '<clinit>') {
				bad('is a static initialiser, which would be merged into the game class (rule 4)')
				return
			}
			List<AnnotationNode> all = annotations(method.visibleAnnotations, method.invisibleAnnotations)
			List<AnnotationNode> mixinAnnotations = all.findAll { a -> MIXIN_LIBRARIES.any { a.desc.startsWith(it) } }
			mixinAnnotations.findAll { !(it.desc in [INJECT, ACCESSOR, INVOKER]) }.each {
				bad("uses @${simple(it.desc)}; only @Inject, @Accessor and @Invoker are allowed (rule 1)")
			}
			if (!method.name.startsWith(MEMBER_PREFIX)) bad("must be named ${MEMBER_PREFIX}... (rule 4)")

			AnnotationNode inject = mixinAnnotations.find { it.desc == INJECT }
			boolean generated = mixinAnnotations.any { it.desc in [ACCESSOR, INVOKER] }
			if (accessorMixin) {
				if (!generated || (method.access & Opcodes.ACC_ABSTRACT) == 0) bad('must be an abstract @Accessor or @Invoker method')
				return
			}
			if (inject == null) {
				bad('is not an @Inject hook; a mixin class holds nothing else (rule 5)')
				return
			}
			if ((method.access & Opcodes.ACC_PRIVATE) == 0) bad('must be private (rule 4)')
			checkInject(inject, bad)
			checkHookBody(method, bad)
		}
	}

	private static void checkInject(AnnotationNode inject, Closure<Void> bad) {
		List<AnnotationNode> points = (member(inject, 'at') ?: []) as List<AnnotationNode>
		if (!points) bad('has no injection point')
		points.each { AnnotationNode at ->
			def point = member(at, 'value')
			if (!(point in SAFE_POINTS)) bad("injects at ${point}; only ${SAFE_POINTS.join(', ')} are allowed (rule 2)")
		}
		if (!member(inject, 'method')) bad('names no method to inject into')
		def locals = member(inject, 'locals')
		if (locals != null && (locals as String[])[1] != 'NO_CAPTURE') bad('captures local variables (rule 3)')
		def require = member(inject, 'require')
		if (require != null && require != 0) bad('demands that the injection succeeds (require); leave it out (rule 3)')
		if (member(inject, 'allow') != null) bad('limits the number of injections (allow); leave it out (rule 3)')
	}

	private static void checkHookBody(MethodNode method, Closure<Void> bad) {
		for (AbstractInsnNode insn = method.instructions.first; insn != null; insn = insn.next) {
			String owner = null
			if (insn instanceof MethodInsnNode) owner = ((MethodInsnNode) insn).owner
			if (insn instanceof FieldInsnNode) owner = ((FieldInsnNode) insn).owner
			if (insn instanceof InvokeDynamicInsnNode) {
				bad('uses a lambda or string concatenation; a hook is a one-line call into the mod (rule 5)')
			}
			if (owner != null && !owner.startsWith(OWN_CODE) && !(owner in CALLBACKS)) {
				bad("touches ${owner.replace('/', '.')}; a hook only calls this mod's own code (rule 5)")
			}
		}
	}

	// ---- helpers ------------------------------------------------------------------------

	private static List<AnnotationNode> annotations(List<AnnotationNode> visible, List<AnnotationNode> invisible) {
		return (visible ?: []) + (invisible ?: [])
	}

	private static Object member(AnnotationNode annotation, String name) {
		List values = annotation.values
		if (values == null) return null
		for (int i = 0; i + 1 < values.size(); i += 2) {
			if (values[i] == name) return values[i + 1]
		}
		return null
	}

	private static String simple(String descriptor) {
		return descriptor.substring(descriptor.lastIndexOf('/') + 1, descriptor.length() - 1)
	}

	/** Every class a class file refers to, in signatures, code and annotations. */
	private static Set<String> referencedTypes(byte[] bytes) {
		Set<String> types = new TreeSet<>()
		Remapper recorder = new Remapper() {
			@Override
			String map(String internalName) {
				types << internalName
				return internalName
			}
		}
		new ClassReader(bytes).accept(new ClassRemapper(new ClassNode(), recorder), 0)
		return types
	}
}
