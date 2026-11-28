package ytloom.runtime;

import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;

/** What the shared runtime needs from a patcher; one implementation per patcher. Types are dex types ({@code Lcom/a;}). */
public interface PatcherAdapter {
	/** The class as the patcher currently holds it, or null if absent. */
	ClassDef findClass(String type);

	void replaceMethod(String ownerType, Method oldMethod, Method newMethod);

	/** @return false if the class already has a field of that name and type */
	boolean addField(String ownerType, Field field);

	/** @return false if the class already has a method of that name and parameter types */
	boolean addMethod(String ownerType, Method method);

	void setClassAccess(String type, int flags);

	/** Adds {@code interfaceType} to the class's interfaces, unless it has it. */
	void addInterface(String type, String interfaceType);

	void setFieldAccess(String owner, String name, String type, int flags);

	/** @param descWithReturn {@code (params)ret} */
	void setMethodAccess(String owner, String name, String descWithReturn, int flags);
}
