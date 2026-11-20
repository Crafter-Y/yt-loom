package ytloom.runtime.morphe

import app.morphe.patcher.patch.ResourcePatchContext
import org.w3c.dom.Document
import ytloom.runtime.res.ResourceAdapter
import java.io.Closeable
import java.io.File

/** [ResourceAdapter] on Morphe patcher's [ResourcePatchContext]. */
class MorpheResourceAdapter(private val context: ResourcePatchContext) : ResourceAdapter {
    override fun file(path: String): File = context[path]

    override fun openXml(path: String): Document = context.document(path)

    /** Morphe writes a document when it is closed. */
    override fun saveXml(path: String, doc: Document) = (doc as Closeable).close()

    override fun delete(path: String) {
        context.delete(path)
    }
}
