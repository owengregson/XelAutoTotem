package xat

import org.gradle.api.DefaultTask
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
import org.objectweb.asm.ClassWriter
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
 * Each versions/* project compiles the same package, me.vexmc.xelautototem.mc,
 * against its own Minecraft. Here every one of those builds is moved to its
 * own package, me.vexmc.xelautototem.mc.&lt;id&gt;, so they can sit side by side.
 * Builds that came out byte-for-byte identical (most patch releases) are
 * stored once.
 *
 * The result carries xelautototem.adapters.properties, which maps each
 * Minecraft version to the adapter the bootstrap must load for it. It is a
 * properties file so the bootstrap can read it with nothing but the JDK.
 */
abstract class UniversalJar extends DefaultTask {
	static final String ADAPTER_PACKAGE = 'me/vexmc/xelautototem/mc/'
	static final String MIXIN_CONFIG = 'xelautototem.mc.mixins.json'
	static final List<String> SELF_TEST_PACKAGES = [
			'me/vexmc/xelautototem/mc/selftest/',
			'me/vexmc/xelautototem/mc/mixin/selftest/'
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

		byDigest.values().each { List<String> group ->
			String id = idFor(group.first())
			Map<String, byte[]> content = perVersion[group.first()]
			boolean hasMixins = content.containsKey(MIXIN_CONFIG)
			out.putAll(relocate(content, id))
			index << "adapter.${id}.built=${group.first()}".toString()
			if (hasMixins) index << "adapter.${id}.mixins=xelautototem.${id}.mixins.json".toString()
			group.each { index << "version.${it}=${id}".toString() }
		}

		File target = output.get().asFile
		target.parentFile.mkdirs()
		Set<String> written = new HashSet<>()
		new JarOutputStream(new FileOutputStream(target), manifest()).withCloseable { JarOutputStream jos ->
			baseJars.files.each { File jar ->
				new JarFile(jar).withCloseable { JarFile jf ->
					jf.entries().toList().sort { it.name }.each { JarEntry e ->
						if (e.isDirectory() || e.name == JarFile.MANIFEST_NAME) return
						if (!written.add(e.name)) return
						put(jos, e.name, jf.getInputStream(e).bytes)
					}
				}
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
				if (e.name.startsWith(ADAPTER_PACKAGE) && e.name.endsWith('.class')) {
					content[e.name] = jf.getInputStream(e).bytes
				} else if (e.name == MIXIN_CONFIG) {
					content[e.name] = keepSelfTest ? jf.getInputStream(e).bytes : withoutSelfTestMixins(jf.getInputStream(e).bytes)
				}
			}
		}
		if (!content.keySet().any { it.endsWith('.class') }) {
			throw new IllegalStateException("${jar.name} contains no adapter classes under ${ADAPTER_PACKAGE}")
		}
		return content
	}

	/** Drops the self-test's entries from an adapter's generated mixin config. */
	static byte[] withoutSelfTestMixins(byte[] json) {
		def config = new groovy.json.JsonSlurper().parse(json)
		config.client = config.client.findAll { !it.toString().startsWith('selftest.') }
		return (groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(config)) + '\n').getBytes('UTF-8')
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

	static Map<String, byte[]> relocate(Map<String, byte[]> content, String id) {
		String from = ADAPTER_PACKAGE
		String to = "${ADAPTER_PACKAGE}${id}/".toString()
		String fromDotted = from.replace('/', '.')
		String toDotted = to.replace('/', '.')

		Remapper remapper = new Remapper() {
			@Override
			String map(String internalName) {
				internalName.startsWith(from) ? to + internalName.substring(from.length()) : internalName
			}
		}

		Map<String, byte[]> moved = new TreeMap<>()
		content.each { String name, byte[] bytes ->
			if (name.endsWith('.class')) {
				ClassReader reader = new ClassReader(bytes)
				ClassWriter writer = new ClassWriter(0)
				reader.accept(new ClassRemapper(writer, remapper), 0)
				moved[to + name.substring(from.length())] = writer.toByteArray()
			} else if (name == MIXIN_CONFIG) {
				// Loom remaps mixin targets in the class files themselves, so there
				// is no refmap to carry along: only the package needs to follow.
				String text = new String(bytes, 'UTF-8').replace(fromDotted, toDotted)
				moved["xelautototem.${id}.mixins.json".toString()] = text.getBytes('UTF-8')
			}
		}
		return moved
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
