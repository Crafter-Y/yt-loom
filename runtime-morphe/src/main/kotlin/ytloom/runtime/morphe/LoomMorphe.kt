package ytloom.runtime.morphe

import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.bytecodePatch
import ytloom.runtime.LoomPatchRuntime
import java.io.InputStream
import java.util.function.Supplier

/**
 * Builds the Morphe patches of a yt-loom bundle from its catalog, as `LoomRevanced` does for ReVanced. Morphe tells
 * patches the app version, so detection uses it as a hint; the extension is added through `extendWithAll`, whose
 * provider runs right after the detect patch in the same patching run.
 */
object LoomMorphe {
    private const val PACKAGE = "com.google.android.youtube"
    private const val DETECT = "\u0000detect"
    private const val CORE = "\u0000core"

    private val patches = HashMap<Pair<String, String>, Patch<*>>()
    private val runtimes = HashMap<String, LoomPatchRuntime>()

    @JvmStatic
    @Synchronized
    fun patch(prefixId: String, patchId: String): Patch<*> {
        patches[prefixId to patchId]?.let { return it }
        val created = when (patchId) {
            DETECT -> detect(prefixId)
            CORE -> core(prefixId)
            else -> catalogPatch(prefixId, patchId)
        }
        patches[prefixId to patchId] = created
        return created
    }

    private fun runtime(prefixId: String) =
        runtimes.getOrPut(prefixId) { LoomPatchRuntime(LoomMorphe::class.java.classLoader, prefixId) }

    private fun compatibility(versions: List<String>) = Compatibility(
        packageName = PACKAGE,
        name = "YouTube",
        targets = versions.map { AppTarget(version = it, versionCodes = null) },
    )

    /** Hidden: detects and verifies the version, checks for clashing bundles, widens access. */
    private fun detect(prefixId: String): Patch<*> {
        val runtime = runtime(prefixId)
        return bytecodePatch {
            compatibleWith(compatibility(runtime.catalog().versions()))
            execute {
                val adapter = MorpheAdapter(this)
                val version = runtime.detect(adapter, packageMetadata.versionName)
                LoomPatchRuntime.remember(this, version)
                runtime.checkNoConflicts(adapter, version)
                runtime.applyCore(adapter, version)
            }
        }
    }

    /** Hidden: adds the detected version's extension classes. */
    private fun core(prefixId: String): Patch<*> {
        val runtime = runtime(prefixId)
        val detect = patch(prefixId, DETECT)
        return bytecodePatch {
            dependsOn(detect)
            compatibleWith(compatibility(runtime.catalog().versions()))
            extendWithAll(Supplier { listOf(Supplier<InputStream> { runtime.extensionDex(LoomPatchRuntime.lastDetected()) }) })
        }
    }

    private fun catalogPatch(prefixId: String, patchId: String): Patch<*> {
        val runtime = runtime(prefixId)
        val entry = runtime.catalog().patches().firstOrNull { it.id() == patchId }
            ?: throw IllegalArgumentException("Bundle $prefixId has no patch $patchId")
        val core = patch(prefixId, CORE)
        val dependencies = entry.dependsOn().map { patch(prefixId, it) }
        return bytecodePatch(entry.name(), entry.description().ifEmpty { null }) {
            dependsOn(core, *dependencies.toTypedArray())
            compatibleWith(compatibility(entry.versions()))
            execute {
                val version = LoomPatchRuntime.detected(this)
                if (version in entry.versions()) runtime.applyPatch(MorpheAdapter(this), version, patchId)
            }
        }
    }
}
