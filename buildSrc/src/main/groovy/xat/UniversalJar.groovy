package xat

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.commons.ClassRemapper
import org.objectweb.asm.commons.Remapper

import java.security.MessageDigest
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import java.util.zip.ZipEntry

/**
 * Folds every per-version adapter into one jar that runs on the whole range.
 *
 * Each versions/* project compiles the same two packages against its own
 * Minecraft: me.vexmc.xelautototem.mc, the adapter, and
 * me.vexmc.xelautototem.mixin, its mixins. Here every one of those builds is
 * moved to packages of its own, me.vexmc.xelautototem.mc.&lt;id&gt; and
 * me.vexmc.xelautototem.mixin.&lt;id&gt;, so they can sit side by side. The mixins
 * of all adapters stay under one parent package because that is the package
 * of the mod's single mixin config, and Mixin wants a config's package to
 * hold mixins and nothing else. Builds that came out byte-for-byte identical
 * (most patch releases) are stored once.
 *
 * The result carries xelautototem.adapters.properties, which maps each
 * Minecraft version to the adapter the bootstrap must load for it and lists
 * that adapter's mixins. It is a properties file so the bootstrap can read it
 * with nothing but the JDK.
 *
 * Nothing is written unless everything passes {@link MixinPolicy}.
 */
abstract class UniversalJar extends DefaultTask {
	static final String ADAPTER_PACKAGE = 'me/vexmc/xelautototem/mc/'
	static final String MIXIN_PACKAGE = 'me/vexmc/xelautototem/mixin/'
	/** Java 16, the "compatibilityLevel" of xelautototem.mixins.json. See stampedForTheFloor. */
	static final int MIXIN_CLASS_VERSION = Opcodes.V16
	/** What an adapter project says about itself: the mixins it has. */
	static final String ADAPTER_INDEX = 'xelautototem.adapter.properties'
	static final List<String> SELF_TEST_PACKAGES = [
			'me/vexmc/xelautototem/mc/selftest/',
			'me/vexmc/xelautototem/mixin/selftest/'
	]

	/** Jars copied in as they are: the kernel and the bootstrap. */
	@InputFiles
	@PathSensitive(PathSensitivity.NONE)
	abstract ConfigurableFileCollection getBaseJars()

	/** One jar per Minecraft version. */
	@InputFiles
	@PathSensitive(PathSensitivity.NONE)
	abstract ConfigurableFileCollection getAdapterJars()

	/** Jar file name to the Minecraft version it was compiled for. */
	@Input
	abstract MapProperty<String, String> getAdapterVersions()

	/**
	 * Whether the scripted in-game test stays in. False for the jar that is
	 * released; true for the one the verification matrix launches.
	 */
	@Input
	abstract Property<Boolean> getIncludeSelfTest()

	@OutputFile
	abstract RegularFileProperty getOutput()

	@TaskAction
	void assemble() {
		// version -> (entry name -> bytes), adapter content only
		Map<String, Map<String, byte[]>> perVersion = [:]
		Map<String, String> versions = adapterVersions.get()
		adapterJars.files.each { File jar ->
			String version = versions[jar.name]
			if (version == null) throw new IllegalStateException("No Minecraft version recorded for ${jar.name}")
			perVersion[version] = readAdapter(jar, includeSelfTest.get())
		}

		// Group identical builds. The digest is taken before relocation so that
		// two versions producing the same bytes share one adapter.
		Map<String, List<String>> byDigest = new LinkedHashMap<>()
		perVersion.keySet().sort { a, b -> Versions.compare(a, b) }.each { String version ->
			byDigest.computeIfAbsent(digest(perVersion[version])) { [] } << version
		}

		List<String> index = []
		List<String> ordered = perVersion.keySet().sort { a, b -> Versions.compare(a, b) }
		index << "range=${ordered.first()} to ${ordered.last()}".toString()
		Map<String, byte[]> out = new TreeMap<>()

		List<String> violations = []
		byDigest.values().each { List<String> group ->
			String id = idFor(group.first())
			Map<String, byte[]> content = perVersion[group.first()]
			List<String> mixins = mixinsOf(content)
			violations.addAll(MixinPolicy.checkAdapter("adapter ${id}", content, mixins))
			out.putAll(relocate(content, id))
			index << "adapter.${id}.built=${group.first()}".toString()
			index << "adapter.${id}.mixins=${mixins.join(',')}".toString()
			group.each { index << "version.${it}=${id}".toString() }
		}

		// The kernel and the bootstrap, as they are.
		Map<String, byte[]> base = new TreeMap<>()
		baseJars.files.each { File jar ->
			new JarFile(jar).withCloseable { JarFile jf ->
				jf.entries().toList().sort { it.name }.each { JarEntry e ->
					if (e.isDirectory() || e.name == JarFile.MANIFEST_NAME) return
					base.putIfAbsent(e.name, jf.getInputStream(e).bytes)
				}
			}
		}
		base.each { String name, byte[] bytes ->
			if (name.endsWith('.class')) MixinPolicy.checkOrdinaryClass(name, bytes, violations)
		}
		violations.addAll(MixinPolicy.checkConfigs(base))
		if (violations) {
			throw new GradleException("The mixin rules are broken (see xat.MixinPolicy):\n  - " + violations.join('\n  - '))
		}

		File target = output.get().asFile
		target.parentFile.mkdirs()
		Set<String> written = new HashSet<>()
		new JarOutputStream(new FileOutputStream(target), manifest()).withCloseable { JarOutputStream jos ->
			base.each { String name, byte[] bytes ->
				written.add(name)
				put(jos, name, bytes)
			}
			out.each { String name, byte[] bytes ->
				if (!written.add(name)) throw new IllegalStateException("Duplicate entry ${name}")
				put(jos, name, bytes)
			}
			put(jos, 'xelautototem.adapters.properties', (index.join('\n') + '\n').getBytes('UTF-8'))
		}

		logger.lifecycle("Universal jar: ${perVersion.size()} Minecraft versions, ${byDigest.size()} distinct adapters -> ${target.name} (${(target.length() / 1024) as int} KiB)")
		byDigest.values().each { List<String> group ->
			logger.lifecycle("  ${idFor(group.first()).padRight(10)} ${group.join(', ')}")
		}
	}

	static String idFor(String minecraft) {
		'v' + minecraft.replace('.', '_')
	}

	static Map<String, byte[]> readAdapter(File jar, boolean keepSelfTest) {
		Map<String, byte[]> content = new TreeMap<>()
		new JarFile(jar).withCloseable { JarFile jf ->
			jf.entries().each { JarEntry e ->
				if (e.isDirectory()) return
				if (!keepSelfTest && SELF_TEST_PACKAGES.any { e.name.startsWith(it) }) return
				if ((e.name.startsWith(ADAPTER_PACKAGE) || e.name.startsWith(MIXIN_PACKAGE)) && e.name.endsWith('.class')) {
					content[e.name] = jf.getInputStream(e).bytes
				} else if (e.name == ADAPTER_INDEX) {
					Properties declared = new Properties()
					declared.load(jf.getInputStream(e))
					List<String> mixins = (declared.getProperty('mixins') ?: '').split(',')*.trim().findAll { it }
					if (!keepSelfTest) mixins = mixins.findAll { !it.startsWith('selftest.') }
					// Rewritten in one fixed form, so that it takes part in the digest.
					content[e.name] = "mixins=${mixins.sort().join(',')}\n".toString().getBytes('UTF-8')
				}
			}
		}
		if (!content.keySet().any { it.startsWith(ADAPTER_PACKAGE) && it.endsWith('.class') }) {
			throw new IllegalStateException("${jar.name} contains no adapter classes under ${ADAPTER_PACKAGE}")
		}
		if (!content.containsKey(ADAPTER_INDEX)) {
			throw new IllegalStateException("${jar.name} does not say which mixins it has (${ADAPTER_INDEX} is missing)")
		}
		return content
	}

	/** The mixins an adapter lists, relative to its mixin package. */
	static List<String> mixinsOf(Map<String, byte[]> content) {
		Properties declared = new Properties()
		declared.load(new ByteArrayInputStream(content[ADAPTER_INDEX]))
		return (declared.getProperty('mixins') ?: '').split(',')*.trim().findAll { it }
	}

	static String digest(Map<String, byte[]> content) {
		MessageDigest md = MessageDigest.getInstance('SHA-256')
		content.each { String name, byte[] bytes ->
			md.update(name.getBytes('UTF-8'))
			md.update((byte) 0)
			md.update(bytes)
		}
		return md.digest().encodeHex().toString()
	}

	/** Where a class or entry of an adapter goes in the shipped jar: one package down, named after the adapter. */
	static String relocated(String name, String id) {
		for (String root : [ADAPTER_PACKAGE, MIXIN_PACKAGE]) {
			if (name.startsWith(root)) return "${root}${id}/${name.substring(root.length())}".toString()
		}
		return name
	}

	static Map<String, byte[]> relocate(Map<String, byte[]> content, String id) {
		Remapper remapper = new Remapper() {
			@Override
			String map(String internalName) {
				relocated(internalName, id)
			}
		}

		// Loom remaps mixin targets in the class files themselves, so there is
		// no refmap to carry along. The adapter's list of mixins is not copied
		// either: it goes into the index of the whole jar.
		Map<String, byte[]> moved = new TreeMap<>()
		content.each { String name, byte[] bytes ->
			if (name.endsWith('.class')) {
				ClassReader reader = new ClassReader(bytes)
				ClassWriter writer = new ClassWriter(0)
				ClassVisitor sink = name.startsWith(MIXIN_PACKAGE) ? stampedForTheFloor(writer) : writer
				reader.accept(new ClassRemapper(sink, remapper), 0)
				moved[relocated(name, id)] = writer.toByteArray()
			}
		}
		return moved
	}

	/**
	 * Marks a mixin class as a Java 16 class file, whichever Java its adapter
	 * was compiled for.
	 *
	 * All adapters share one mixin config, and a config declares one
	 * compatibility level: JAVA_16, the level of the oldest supported game. A
	 * newer level could not even be read by the Mixin that old game versions
	 * run with. Mixin compares a mixin's class file version with that level,
	 * and what it does about a newer one has differed between Mixin releases.
	 * Stamping the classes takes the question away. It is sound because
	 * MixinPolicy keeps mixins to plain methods and calls, which are the same
	 * bytes in a Java 16 class file as in a Java 25 one.
	 */
	static ClassVisitor stampedForTheFloor(ClassVisitor next) {
		return new ClassVisitor(Opcodes.ASM9, next) {
			@Override
			void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
				super.visit(Math.min(version, MIXIN_CLASS_VERSION), access, name, signature, superName, interfaces)
			}
		}
	}

	static Manifest manifest() {
		Manifest m = new Manifest()
		m.mainAttributes.putValue('Manifest-Version', '1.0')
		return m
	}

	static void put(JarOutputStream jos, String name, byte[] bytes) {
		ZipEntry entry = new ZipEntry(name)
		entry.time = 315532800000L // fixed timestamp keeps the jar reproducible
		jos.putNextEntry(entry)
		jos.write(bytes)
		jos.closeEntry()
	}
}
