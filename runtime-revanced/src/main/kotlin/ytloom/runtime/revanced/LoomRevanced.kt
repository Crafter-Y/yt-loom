package ytloom.runtime.revanced

import app.revanced.patcher.patch.Option
import app.revanced.patcher.patch.Patch
import app.revanced.patcher.patch.PatchBuilder
import app.revanced.patcher.patch.booleanOption
import app.revanced.patcher.patch.bytecodePatch
import app.revanced.patcher.patch.intOption
import app.revanced.patcher.patch.longOption
import app.revanced.patcher.patch.resourcePatch
import app.revanced.patcher.patch.stringOption
import ytloom.runtime.DetectedVersions
import ytloom.runtime.LoomPatchRuntime
import ytloom.runtime.data.OptionEntry
import ytloom.runtime.res.LoomResourceRuntime

object LoomRevanced {
    private const val PACKAGE = "com.google.android.youtube"
    private const val CORE = "\u0000core"
    private const val RESOURCES = "\u0000resources"
    private const val COMPANION = "\$res"

    private val patches = HashMap<Pair<String, String>, Patch>()
    private val runtimes = HashMap<String, LoomPatchRuntime>()
    private val options = HashMap<Pair<String, String>, Map<String, Option<*>>>()

    @JvmStatic
    @Synchronized
    fun patch(prefixId: String, patchId: String): Patch {
        patches[prefixId to patchId]?.let { return it }
        val created = when {
            patchId == CORE -> core(prefixId)
            patchId == RESOURCES -> resourceCore(prefixId)
            patchId.endsWith(COMPANION) -> companion(prefixId, patchId.removeSuffix(COMPANION))
            else -> catalogPatch(prefixId, patchId)
        }
        patches[prefixId to patchId] = created
        return created
    }

    private fun runtime(prefixId: String) =
        runtimes.getOrPut(prefixId) { LoomPatchRuntime(LoomRevanced::class.java.classLoader, prefixId) }

    private fun resourceRuntime(prefixId: String) =
        LoomResourceRuntime(LoomRevanced::class.java.classLoader, prefixId, runtime(prefixId).catalog().name())

    private fun core(prefixId: String): Patch {
        val runtime = runtime(prefixId)
        return bytecodePatch {
            compatibleWith(PACKAGE(*runtime.catalog().versions().toTypedArray()))
            apply {
                val adapter = RevancedAdapter(this)
                val version = runtime.detect(adapter, null)
                DetectedVersions.remember(this, version)
                runtime.checkNoConflicts(adapter, version)
                runtime.extensionClasses(version).forEach { classDefs.add(it) }
                runtime.applyCore(adapter, version)
            }
        }
    }

    private fun resourceCore(prefixId: String): Patch {
        val versions = runtime(prefixId).catalog().versions()
        val core = patch(prefixId, CORE)
        return resourcePatch {
            dependsOn(core)
            compatibleWith(PACKAGE(*versions.toTypedArray()))
            apply {
                resourceRuntime(prefixId).addResources(RevancedResourceAdapter(this), DetectedVersions.lastDetected())
            }
        }
    }

    private fun companion(prefixId: String, patchId: String): Patch {
        val entry = entry(prefixId, patchId)
        val dependencies = listOf(patch(prefixId, CORE)) + resourceCoreIfAny(prefixId)
        return resourcePatch {
            dependsOn(*dependencies.toTypedArray())
            compatibleWith(PACKAGE(*entry.versions().toTypedArray()))
            apply {
                val version = DetectedVersions.lastDetected()
                if (version in entry.versions()) {
                    val resources = resourceRuntime(prefixId)
                    resources.setOptions(runtime(prefixId).catalog().patches(), optionValues(prefixId))
                    resources.runTransforms(RevancedResourceAdapter(this), version, entry.transforms())
                }
            }
        }
    }

    private fun catalogPatch(prefixId: String, patchId: String): Patch {
        val runtime = runtime(prefixId)
        val entry = entry(prefixId, patchId)
        val dependencies = listOf(patch(prefixId, CORE)) + resourceCoreIfAny(prefixId) +
            entry.dependsOn().map { patch(prefixId, it) } +
            (if (entry.transforms().isEmpty()) listOf() else listOf(patch(prefixId, patchId + COMPANION)))
        return bytecodePatch(entry.name(), entry.description().ifEmpty { null }) {
            dependsOn(*dependencies.toTypedArray())
            compatibleWith(PACKAGE(*entry.versions().toTypedArray()))
            options[prefixId to patchId] = entry.options().associate { it.key() to register(it) }
            apply {
                val adapter = RevancedAdapter(this)
                runtime.applyOptions(adapter, patchId, optionValues(prefixId)[patchId] ?: mapOf())
                val version = DetectedVersions.detected(this)
                if (version in entry.versions()) runtime.applyPatch(adapter, version, patchId, optionValues(prefixId)[patchId] ?: mapOf())
            }
        }
    }

    private fun PatchBuilder<*>.register(o: OptionEntry): Option<*> {
        val description = o.description().ifEmpty { null }
        return when (o.type()) {
            OptionEntry.BOOLEAN -> booleanOption(name = o.title(), default = o.defaultValue() as Boolean, description = description, required = o.required())
            OptionEntry.INT -> intOption(name = o.title(), default = o.defaultValue() as Int, description = description, required = o.required())
            OptionEntry.LONG -> longOption(name = o.title(), default = o.defaultValue() as Long, description = description, required = o.required())
            else -> stringOption(name = o.title(), default = o.defaultValue() as String?, description = description, required = o.required())
        }
    }

    @Synchronized
    private fun optionValues(prefixId: String): Map<String, Map<String, Any?>> =
        options.filterKeys { it.first == prefixId }.entries.associate { (key, byKey) ->
            key.second to byKey.mapNotNull { (k, option) -> runCatching { k to option.value }.getOrNull() }.toMap()
        }

    private fun entry(prefixId: String, patchId: String) =
        runtime(prefixId).catalog().patches().firstOrNull { it.id() == patchId }
            ?: throw IllegalArgumentException("Bundle $prefixId has no patch $patchId")

    private fun resourceCoreIfAny(prefixId: String) =
        if (runtime(prefixId).catalog().hasResources()) listOf(patch(prefixId, RESOURCES)) else listOf()
}
