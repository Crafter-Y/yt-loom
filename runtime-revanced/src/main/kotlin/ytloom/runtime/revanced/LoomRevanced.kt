package ytloom.runtime.revanced

import app.revanced.patcher.patch.Patch
import app.revanced.patcher.patch.bytecodePatch
import ytloom.runtime.LoomPatchRuntime

/**
 * Builds the ReVanced patches of a yt-loom bundle from its catalog. The generated `LoomPatches` class calls [patch]
 * for each named patch; dependencies are created on the way and cached, so every patch of a bundle shares one core
 * patch by identity. In a bundle this class is relocated under the project package, so bundles never share it.
 */
object LoomRevanced {
    private const val PACKAGE = "com.google.android.youtube"
    private const val CORE = "\u0000core"

    private val patches = HashMap<Pair<String, String>, Patch>()
    private val runtimes = HashMap<String, LoomPatchRuntime>()

    @JvmStatic
    @Synchronized
    fun patch(prefixId: String, patchId: String): Patch {
        patches[prefixId to patchId]?.let { return it }
        val created = if (patchId == CORE) core(prefixId) else catalogPatch(prefixId, patchId)
        patches[prefixId to patchId] = created
        return created
    }

    private fun runtime(prefixId: String) =
        runtimes.getOrPut(prefixId) { LoomPatchRuntime(LoomRevanced::class.java.classLoader, prefixId) }

    /** Hidden: detects the version, adds that version's extension classes and widens access. */
    private fun core(prefixId: String): Patch {
        val runtime = runtime(prefixId)
        return bytecodePatch {
            compatibleWith(PACKAGE(*runtime.catalog().versions().toTypedArray()))
            apply {
                val adapter = RevancedAdapter(this)
                val version = runtime.detect(adapter, null)
                LoomPatchRuntime.remember(this, version)
                runtime.checkNoConflicts(adapter, version)
                runtime.extensionClasses(version).forEach { classDefs.add(it) }
                runtime.applyCore(adapter, version)
            }
        }
    }

    private fun catalogPatch(prefixId: String, patchId: String): Patch {
        val runtime = runtime(prefixId)
        val entry = runtime.catalog().patches().firstOrNull { it.id() == patchId }
            ?: throw IllegalArgumentException("Bundle $prefixId has no patch $patchId")
        val core = patch(prefixId, CORE)
        val dependencies = entry.dependsOn().map { patch(prefixId, it) }
        return bytecodePatch(entry.name(), entry.description().ifEmpty { null }) {
            dependsOn(core, *dependencies.toTypedArray())
            compatibleWith(PACKAGE(*entry.versions().toTypedArray()))
            apply {
                val version = LoomPatchRuntime.detected(this)
                if (version in entry.versions()) runtime.applyPatch(RevancedAdapter(this), version, patchId)
            }
        }
    }
}
