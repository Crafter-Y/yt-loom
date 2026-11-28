package ytloom.build.resolve;

import com.android.tools.smali.dexlib2.Opcode;

/** The call or field access an {@code @At} selects, in compile names, and the dex opcode of its sites. */
public record SiteCall(String owner, String name, String desc, Opcode opcode) {
	public boolean isField() {
		return !desc.startsWith("(");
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

	public boolean isGet() {
		String n = opcode.name();
		return n.startsWith("IGET") || n.startsWith("SGET");
	}
}
