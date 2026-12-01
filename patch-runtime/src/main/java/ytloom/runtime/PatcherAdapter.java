package ytloom.runtime;

import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;

public interface PatcherAdapter {
	ClassDef findClass(String type);

	void replaceMethod(String ownerType, Method oldMethod, Method newMethod);

	boolean addField(String ownerType, Field field);

	boolean addMethod(String ownerType, Method method);

	void setClassAccess(String type, int flags);

	void addInterface(String type, String interfaceType);

	void setFieldAccess(String owner, String name, String type, int flags);

	void setMethodAccess(String owner, String name, String descWithReturn, int flags);
}
