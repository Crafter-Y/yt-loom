package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;

import java.util.ArrayList;
import java.util.List;

/** Method bodies that are a bridge call: {@code @Overwrite}, {@code @WrapMethod} and {@code @Add}. */
public final class MethodWrapper {
	private MethodWrapper() {
	}

	/** The method with a body that returns {@code bridge(this?, params…)}. */
	public static Method overwrite(Method target, MethodReference bridge) {
		int params = MethodFrame.parameterRegisters(target);
		String ret = target.getReturnType();
		int result = ret.equals("V") ? 0 : SiteEdits.width(ret);
		MutableMethodImplementation impl = new MutableMethodImplementation(result + params);
		impl.addInstruction(HeadBlock.invokeStatic(bridge, result, params));
		addReturn(impl, ret, result);
		return new ImmutableMethod(target.getDefiningClass(), target.getName(), target.getParameters(), target.getReturnType(),
				target.getAccessFlags(), target.getAnnotations(), target.getHiddenApiRestrictions(), impl);
	}

	/** A new public method {@code name(desc)} on {@code owner} that returns {@code bridge(this, params…)}. */
	public static Method added(String owner, String name, String desc, MethodReference bridge) {
		List<ImmutableMethodParameter> params = new ArrayList<>();
		for (String p : EntryInjector.parameterTypes(desc)) params.add(new ImmutableMethodParameter(p, null, null));
		Method shape = new ImmutableMethod(owner, name, params, EntryInjector.returnType(desc), AccessFlags.PUBLIC.getValue(), null, null, null);
		return overwrite(shape, bridge);
	}

	/** {@code superName(desc)}: a public method that makes the {@code invoke-super} call {@code name} on the superclass. */
	public static Method superCall(ClassDef owner, String name, String desc, String superName) {
		List<String> types = EntryInjector.parameterTypes(desc);
		String ret = EntryInjector.returnType(desc);
		List<ImmutableMethodParameter> params = new ArrayList<>();
		for (String p : types) params.add(new ImmutableMethodParameter(p, null, null));
		int paramRegisters = 1;
		for (String p : types) paramRegisters += SiteEdits.width(p);
		int result = ret.equals("V") ? 0 : SiteEdits.width(ret);
		MutableMethodImplementation impl = new MutableMethodImplementation(result + paramRegisters);
		impl.addInstruction(new BuilderInstruction3rc(Opcode.INVOKE_SUPER_RANGE, result, paramRegisters,
				new ImmutableMethodReference(owner.getSuperclass(), name, types, ret)));
		addReturn(impl, ret, result);
		int flags = AccessFlags.PUBLIC.getValue() | AccessFlags.SYNTHETIC.getValue();
		return new ImmutableMethod(owner.getType(), superName, params, ret, flags, null, null, impl);
	}

	/** {@code move-result v0; return v0}, or {@code return-void}. */
	private static void addReturn(MutableMethodImplementation impl, String ret, int result) {
		if (result == 0) {
			impl.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
			return;
		}
		char c = ret.charAt(0);
		boolean object = c == 'L' || c == '[';
		impl.addInstruction(new BuilderInstruction11x(result == 2 ? Opcode.MOVE_RESULT_WIDE : object ? Opcode.MOVE_RESULT_OBJECT : Opcode.MOVE_RESULT, 0));
		impl.addInstruction(new BuilderInstruction11x(result == 2 ? Opcode.RETURN_WIDE : object ? Opcode.RETURN_OBJECT : Opcode.RETURN, 0));
	}

	/** The overwritten method and, under {@code originalName}, the original body as a public method the bridge's operation calls. */
	public static List<Method> wrap(Method target, MethodReference bridge, String originalName) {
		int flags = (target.getAccessFlags() & ~(AccessFlags.PRIVATE.getValue() | AccessFlags.PROTECTED.getValue()))
				| AccessFlags.PUBLIC.getValue() | AccessFlags.SYNTHETIC.getValue();
		Method original = new ImmutableMethod(target.getDefiningClass(), originalName, target.getParameters(), target.getReturnType(),
				flags, null, null, target.getImplementation());
		return List.of(overwrite(target, bridge), original);
	}
}
