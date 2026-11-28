package ytloom.runtime.revanced

import app.revanced.com.android.tools.smali.dexlib2.mutable.MutableClassDef
import app.revanced.com.android.tools.smali.dexlib2.mutable.MutableField.Companion.toMutable
import app.revanced.com.android.tools.smali.dexlib2.mutable.MutableMethod.Companion.toMutable
import app.revanced.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Field
import com.android.tools.smali.dexlib2.iface.Method
import ytloom.runtime.LoomPatchException
import ytloom.runtime.PatcherAdapter

/** [PatcherAdapter] on ReVanced patcher v22's [BytecodePatchContext]. */
class RevancedAdapter(private val context: BytecodePatchContext) : PatcherAdapter {
    override fun findClass(type: String): ClassDef? = context.classDefs[type]

    private fun mutable(type: String): MutableClassDef {
        val cls = context.classDefs[type] ?: throw LoomPatchException("The APK has no class $type")
        return context.classDefs.getOrReplaceMutable(cls)
    }

    override fun replaceMethod(ownerType: String, oldMethod: Method, newMethod: Method) {
        val cls = mutable(ownerType)
        cls.methods.removeIf { sameSignature(it, oldMethod) }
        cls.methods.add(newMethod.toMutable())
    }

    override fun addField(ownerType: String, field: Field): Boolean {
        val cls = mutable(ownerType)
        if (cls.fields.any { it.name == field.name && it.type == field.type }) return false
        cls.fields.add(field.toMutable())
        return true
    }

    override fun addMethod(ownerType: String, method: Method): Boolean {
        val cls = mutable(ownerType)
        if (cls.methods.any { sameSignature(it, method) }) return false
        cls.methods.add(method.toMutable())
        return true
    }

    override fun setClassAccess(type: String, flags: Int) {
        mutable(type).setAccessFlags(flags)
    }

    override fun addInterface(type: String, interfaceType: String) {
        val interfaces = mutable(type).interfaces
        if (interfaceType !in interfaces) interfaces.add(interfaceType)
    }

    override fun setFieldAccess(owner: String, name: String, type: String, flags: Int) {
        val field = mutable(owner).fields.firstOrNull { it.name == name && it.type == type }
            ?: throw LoomPatchException("The APK has no field $owner->$name:$type")
        field.setAccessFlags(flags)
    }

    override fun setMethodAccess(owner: String, name: String, descWithReturn: String, flags: Int) {
        val method = mutable(owner).methods.firstOrNull { it.name == name && desc(it) == descWithReturn }
            ?: throw LoomPatchException("The APK has no method $owner->$name$descWithReturn")
        method.setAccessFlags(flags)
    }

    private fun sameSignature(a: Method, b: Method) =
        a.name == b.name && a.returnType == b.returnType && a.parameterTypes.map { it.toString() } == b.parameterTypes.map { it.toString() }

    private fun desc(m: Method) = m.parameterTypes.joinToString("", "(", ")") + m.returnType
}
