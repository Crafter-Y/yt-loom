package ytloom.runtime.morphe

import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.ResourcePatchContext
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import ytloom.runtime.LoomPatchException
import ytloom.runtime.DetectedVersions
import ytloom.runtime.LoomPatchRuntime
import ytloom.runtime.res.LoomResourceRuntime
import java.io.InputStream
import java.util.function.Supplier

/**
 * Builds the Morphe patches of a yt-loom bundle from its catalog, as `LoomRevanced` does for ReVanced. Morphe tells
 * patches the app version, so detection uses it as a hint; the extension is added through `extendWithAll`, whose
 * provider runs right after the detect patch in the same patching run. Resource patches exist only when needed, as
 * in `LoomRevanced`.
 */
object LoomMorphe {
    private const val PACKAGE = "com.google.android.youtube"
    private const val DETECT = "\u0000detect"
    private const val CORE = "\u0000core"
    private const val RESOURCES = "\u0000resources"
    private const val COMPANION = "\$res"

    private val patches = HashMap<Pair<String, String>, Patch<*>>()
    private val runtimes = HashMap<String, LoomPatchRuntime>()

    @JvmStatic
    @Synchronized
    fun patch(prefixId: String, patchId: String): Patch<*> {
        patches[prefixId to patchId]?.let { return it }
        val created = when {
            patchId == DETECT -> detect(prefixId)
            patchId == CORE -> core(prefixId)
            patchId == RESOURCES -> resourceCore(prefixId)
            patchId.endsWith(COMPANION) -> companion(prefixId, patchId.removeSuffix(COMPANION))
            else -> catalogPatch(prefixId, patchId)
        }
        patches[prefixId to patchId] = created
        return created
    }

    private fun runtime(prefixId: String) =
        runtimes.getOrPut(prefixId) { LoomPatchRuntime(LoomMorphe::class.java.classLoader, prefixId) }

    private fun resourceRuntime(prefixId: String) =
        LoomResourceRuntime(LoomMorphe::class.java.classLoader, prefixId, runtime(prefixId).catalog().name())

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
                DetectedVersions.remember(this, version)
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
            extendWithAll(Supplier { listOf(Supplier<InputStream> { runtime.extensionDex(DetectedVersions.lastDetected()) }) })
        }
    }

    /** The version the detect patch found, which must be the one Morphe patches. */
    private fun detectedVersion(context: ResourcePatchContext): String {
        val version = DetectedVersions.lastDetected()
        val reported = context.packageMetadata.versionName
        if (version != reported) {
            throw LoomPatchException("yt-loom detected YouTube $version, but Morphe reports version $reported")
        }
        return version
    }

    /** Hidden: adds the bundle's resources, shared by all its patches. */
    private fun resourceCore(prefixId: String): Patch<*> {
        val versions = runtime(prefixId).catalog().versions()
        val detect = patch(prefixId, DETECT)
        return resourcePatch {
            dependsOn(detect)
            compatibleWith(compatibility(versions))
            execute {
                resourceRuntime(prefixId).addResources(MorpheResourceAdapter(this), detectedVersion(this))
            }
        }
    }

    /** Hidden: runs the resource transforms of one patch. */
    private fun companion(prefixId: String, patchId: String): Patch<*> {
        val entry = entry(prefixId, patchId)
        val dependencies = listOf(patch(prefixId, DETECT)) + resourceCoreIfAny(prefixId)
        return resourcePatch {
            dependsOn(*dependencies.toTypedArray())
            compatibleWith(compatibility(entry.versions()))
            execute {
                val version = detectedVersion(this)
                if (version in entry.versions()) {
                    resourceRuntime(prefixId).runTransforms(MorpheResourceAdapter(this), version, entry.transforms())
                }
            }
        }
    }

    private fun catalogPatch(prefixId: String, patchId: String): Patch<*> {
        val runtime = runtime(prefixId)
        val entry = entry(prefixId, patchId)
        val dependencies = listOf(patch(prefixId, CORE)) + resourceCoreIfAny(prefixId) +
            entry.dependsOn().map { patch(prefixId, it) } +
            (if (entry.transforms().isEmpty()) listOf() else listOf(patch(prefixId, patchId + COMPANION)))
        return bytecodePatch(entry.name(), entry.description().ifEmpty { null }) {
            dependsOn(*dependencies.toTypedArray())
            compatibleWith(compatibility(entry.versions()))
            execute {
                val version = DetectedVersions.detected(this)
                if (version in entry.versions()) runtime.applyPatch(MorpheAdapter(this), version, patchId)
            }
        }
    }

    private fun entry(prefixId: String, patchId: String) =
        runtime(prefixId).catalog().patches().firstOrNull { it.id() == patchId }
            ?: throw IllegalArgumentException("Bundle $prefixId has no patch $patchId")

    private fun resourceCoreIfAny(prefixId: String) =
        if (runtime(prefixId).catalog().hasResources()) listOf(patch(prefixId, RESOURCES)) else listOf()
}
