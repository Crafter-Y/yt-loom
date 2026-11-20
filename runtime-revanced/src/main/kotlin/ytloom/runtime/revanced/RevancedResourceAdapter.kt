package ytloom.runtime.revanced

import app.revanced.patcher.patch.ResourcePatchContext
import ytloom.runtime.res.ResourceAdapter
import java.io.File

/** [ResourceAdapter] on ReVanced patcher v22's [ResourcePatchContext]. */
class RevancedResourceAdapter(private val context: ResourcePatchContext) : ResourceAdapter {
    override fun file(path: String): File = context[path]

    override fun delete(path: String) {
        context.delete(path)
    }
}
