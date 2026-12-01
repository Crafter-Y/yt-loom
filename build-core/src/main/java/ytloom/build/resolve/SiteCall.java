package ytloom.build.resolve;

import com.android.tools.smali.dexlib2.Opcode;
import org.objectweb.asm.Type;

import java.util.ArrayList;
import java.util.List;

public record SiteCall(String owner, String name, String desc, Opcode opcode) {
	public boolean isField() {
		return !desc.startsWith("(");
	}

	public boolean isConstruction() {
		return opcode == Opcode.NEW_INSTANCE;
	}

	public boolean isStatic() {
		String n = opcode.name();
		return n.startsWith("INVOKE_STATIC") || n.startsWith("SGET") || n.startsWith("SPUT");
	}

	public boolean isInterface() {
		return opcode.name().startsWith("INVOKE_INTERFACE");
	}

	public boolean isSuper() {
		return opcode.name().startsWith("INVOKE_SUPER");
	}

	public List<Type> values() {
		List<Type> values = new ArrayList<>();
		if (isConstruction()) return List.of(Type.getArgumentTypes(desc));
		if (!isStatic()) values.add(Type.getObjectType(owner));
		if (!isField()) values.addAll(List.of(Type.getArgumentTypes(desc)));
		else if (!isGet()) values.add(Type.getType(desc));
		return values;
	}

	public Type result() {
		if (isConstruction()) return Type.getObjectType(owner);
		if (isField()) return isGet() ? Type.getType(desc) : Type.VOID_TYPE;
		return Type.getReturnType(desc);
	}

	public boolean isGet() {
		String n = opcode.name();
		return n.startsWith("IGET") || n.startsWith("SGET");
	}
}
