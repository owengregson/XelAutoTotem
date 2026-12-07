package xat

import groovy.json.JsonOutput
import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

import java.util.jar.JarOutputStream

/**
 * Writes a mod that does nothing except register a mixin config of its own.
 *
 * The self-test instance gets two of these, with ids that sort before and
 * after this mod's. Fabric Loader hands mixin configs to Mixin in the order of
 * the mod ids, so with both installed this mod's config is neither the first
 * nor the last one Mixin walks over. A mod that changes Mixin's list of
 * configs while Mixin is walking it gets away with that only when its own
 * config is the last; version 2.0.0 did exactly that, passed every test with
 * nothing sorted behind it, and crashed real installations (issue #3).
 */
abstract class NeighbourMod extends DefaultTask {
	@Input
	abstract Property<String> getModId()

	@OutputFile
	abstract RegularFileProperty getOutput()

	@TaskAction
	void write() {
		String id = modId.get()
		String configName = "${id}.mixins.json".toString()
		Map<String, Object> mod = [
				schemaVersion: 1,
				id           : id,
				version      : '1.0.0',
				name         : "XelAutoTotem test neighbour (${id})".toString(),
				description  : 'Test fixture: an empty mixin config that sorts next to XelAutoTotem\'s.',
				environment  : 'client',
				mixins       : [configName]
		]
		Map<String, Object> config = [
				required  : true,
				minVersion: '0.8',
				package   : "xatneighbour.${id.replaceAll('[^a-z0-9]', '')}.mixin".toString(),
				mixins    : []
		]
		File target = output.get().asFile
		target.parentFile.mkdirs()
		new JarOutputStream(new FileOutputStream(target), UniversalJar.manifest()).withCloseable { JarOutputStream jos ->
			UniversalJar.put(jos, 'fabric.mod.json', JsonOutput.prettyPrint(JsonOutput.toJson(mod)).getBytes('UTF-8'))
			UniversalJar.put(jos, configName, JsonOutput.prettyPrint(JsonOutput.toJson(config)).getBytes('UTF-8'))
		}
	}
}
