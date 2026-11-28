package ytloom.build.resolve;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import org.objectweb.asm.Type;
import ytloom.build.ApiNames;
import ytloom.build.Problems;
import ytloom.build.model.InjectorDecl;
import ytloom.build.model.InjectorKind;
import ytloom.build.sites.ConstantUse;
import ytloom.runtime.sites.AtEntry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** Checks a handler's signature against its injector kind, target and site. */
final class HandlerCheck {
	private final InjectorDecl inject;
	private final String where;
	private final String targetName;
	private final String version;
	private final Problems problems;

	HandlerCheck(InjectorDecl inject, String where, String targetName, String version, Problems problems) {
		this.inject = inject;
		this.where = where;
		this.targetName = targetName;
		this.version = version;
		this.problems = problems;
	}

	/** Whether the handler fits; adds a problem otherwise. */
	boolean check(String targetNamedDesc, AtEntry at, SiteCall site) {
		if (site != null && site.isSuper() && inject.kind() != InjectorKind.INJECT) {
			return fail(inject.kind() + " cannot replace a super call; only the class itself can make it");
		}
		if (site != null && !site.isConstruction() && site.name().equals("<init>") && inject.kind() != InjectorKind.INJECT) {
			return fail(inject.kind() + " cannot replace a constructor call; select the construction with @At(\"NEW\") instead");
		}
		Type target = Type.getMethodType(targetNamedDesc);
		Type handler = withoutShares();
		if (handler == null) return fail("must take its @Share parameters last, each a LocalRef");
		if (!inject.shares().isEmpty() && (inject.kind() == InjectorKind.WRAP_METHOD || inject.kind() == InjectorKind.OVERWRITE)) {
			return fail(inject.kind() + " cannot take @Share parameters");
		}
		return switch (inject.kind()) {
			case INJECT -> injectHandler(target, handler);
			case MODIFY_RETURN_VALUE -> modifyReturnValue(target, handler, at);
			case MODIFY_EXPRESSION_VALUE -> modifyExpressionValue(target, handler, at, site);
			case WRAP_OPERATION, REDIRECT, WRAP_WITH_CONDITION -> wrap(target, handler, at, site);
			case MODIFY_ARG, MODIFY_ARGS, MODIFY_RECEIVER -> callArguments(target, handler, at, site);
			case OVERWRITE, WRAP_METHOD -> wholeMethod(target, handler);
			default -> fail(inject.kind() + " is not supported yet");
		};
	}

	/** {@code R handler(target parameters…)}, plus a last {@code Operation<R>} for {@code @WrapMethod}. */
	private boolean wholeMethod(Type target, Type handler) {
		List<Type> args = new ArrayList<>(List.of(target.getArgumentTypes()));
		if (inject.kind() == InjectorKind.WRAP_METHOD) args.add(Type.getObjectType(ApiNames.OPERATION));
		if (handler.equals(Type.getMethodType(target.getReturnType(), args.toArray(Type[]::new)))) return true;
		List<String> parts = new ArrayList<>();
		for (Type t : args) parts.add(simple(t));
		return fail("must be " + simple(target.getReturnType()) + " " + inject.handlerName() + "(" + String.join(", ", parts) + "), but is "
				+ describe(handler));
	}

	/** {@code A arg(A)}, {@code void args(Args)} or {@code R receiver(R, arguments…)}, each optionally with the target's parameters. */
	private boolean callArguments(Type target, Type handler, AtEntry at, SiteCall site) {
		if (at.point() != AtEntry.Point.INVOKE) return fail(inject.kind() + " needs @At(\"INVOKE\")");
		Type[] args = Type.getArgumentTypes(site.desc());
		List<Type> base = new ArrayList<>();
		Type returns;
		switch (inject.kind()) {
			case MODIFY_ARG -> {
				if (inject.argIndex() < 0 || inject.argIndex() >= args.length) {
					return fail("index " + inject.argIndex() + " is out of range; " + site.name() + " takes " + args.length + " arguments");
				}
				base.add(args[inject.argIndex()]);
				returns = args[inject.argIndex()];
			}
			case MODIFY_ARGS -> {
				base.add(Type.getObjectType(ApiNames.ARGS));
				returns = Type.VOID_TYPE;
			}
			default -> {
				if (site.isStatic()) return fail("@ModifyReceiver needs a call on an object; " + site.name() + " is static");
				base.addAll(site.values());
				returns = Type.getObjectType(site.owner());
			}
		}
		List<Type> withParams = new ArrayList<>(base);
		withParams.addAll(List.of(target.getArgumentTypes()));
		if (handler.equals(Type.getMethodType(returns, base.toArray(Type[]::new)))
				|| handler.equals(Type.getMethodType(returns, withParams.toArray(Type[]::new)))) {
			return true;
		}
		List<String> parts = new ArrayList<>();
		for (Type t : base) parts.add(simple(t));
		return fail("must be " + simple(returns) + " " + inject.handlerName() + "(" + String.join(", ", parts)
				+ "[, " + describeArgs(target) + "]), but is " + describe(handler));
	}

	/** {@code R handler(site values…[, Operation<R>][, target parameters…])}; a condition returns boolean around a void site. */
	private boolean wrap(Type target, Type handler, AtEntry at, SiteCall site) {
		boolean construction = at.point() == AtEntry.Point.NEW && inject.kind() != InjectorKind.WRAP_WITH_CONDITION;
		if (at.point() != AtEntry.Point.INVOKE && at.point() != AtEntry.Point.FIELD && !construction) {
			return fail(inject.kind() + " needs @At(\"INVOKE\"), @At(\"FIELD\")" + (inject.kind() == InjectorKind.WRAP_WITH_CONDITION ? "" : " or @At(\"NEW\")"));
		}
		List<Type> values = new ArrayList<>(site.values());
		Type result = site.result();
		Type returns = result;
		if (inject.kind() == InjectorKind.WRAP_OPERATION) values.add(Type.getObjectType(ApiNames.OPERATION));
		if (inject.kind() == InjectorKind.WRAP_WITH_CONDITION) {
			if (result.getSort() != Type.VOID) return fail("@WrapWithCondition needs a void call or a field write");
			returns = Type.BOOLEAN_TYPE;
		}
		List<Type> withParams = new ArrayList<>(values);
		withParams.addAll(List.of(target.getArgumentTypes()));
		if (handler.equals(Type.getMethodType(returns, values.toArray(Type[]::new)))
				|| handler.equals(Type.getMethodType(returns, withParams.toArray(Type[]::new)))) {
			return true;
		}
		List<String> parts = new ArrayList<>();
		for (Type t : values) parts.add(simple(t));
		return fail("must be " + simple(returns) + " " + inject.handlerName() + "(" + String.join(", ", parts)
				+ "[, " + describeArgs(target) + "]), but is " + describe(handler));
	}

	private boolean injectHandler(Type target, Type handler) {
		boolean isVoid = target.getReturnType().getSort() == Type.VOID;
		List<Type> args = new ArrayList<>(List.of(target.getArgumentTypes()));
		args.add(Type.getObjectType(ApiNames.callback(isVoid)));
		if (handler.equals(Type.getMethodType(Type.VOID_TYPE, args.toArray(Type[]::new)))) return true;
		List<String> parts = new ArrayList<>();
		for (Type t : target.getArgumentTypes()) parts.add(simple(t));
		parts.add(isVoid ? "CallbackInfo" : "CallbackInfoReturnable<" + boxed(target.getReturnType()) + ">");
		return fail("must be void " + inject.handlerName() + "(" + String.join(", ", parts) + "), but is " + describe(handler));
	}

	private boolean modifyReturnValue(Type target, Type handler, AtEntry at) {
		if (at.point() != AtEntry.Point.RETURN && at.point() != AtEntry.Point.TAIL) return fail("@ModifyReturnValue needs @At(\"RETURN\") or @At(\"TAIL\")");
		if (target.getReturnType().getSort() == Type.VOID) return fail(targetName + " returns nothing");
		return valueHandler(target, handler, target.getReturnType());
	}

	private boolean modifyExpressionValue(Type target, Type handler, AtEntry at, SiteCall site) {
		Type value = switch (at.point()) {
			case INVOKE -> {
				if (site.name().equals("<init>")) yield null;
				Type ret = Type.getReturnType(site.desc());
				yield ret.getSort() == Type.VOID ? null : ret;
			}
			case FIELD -> site.isGet() ? Type.getType(site.desc()) : null;
			case NEW -> Type.getObjectType(site.owner());
			case CONSTANT -> handler.getArgumentTypes().length == 0 ? null : handler.getArgumentTypes()[0];
			default -> null;
		};
		if (value == null) {
			return fail("@ModifyExpressionValue needs a site that produces a value: a non-void call, a field read"
					+ " (opcode = At.GETFIELD or At.GETSTATIC), NEW or CONSTANT");
		}
		return valueHandler(target, handler, value);
	}

	/** {@code T handler(T value)} or {@code T handler(T value, target parameters…)}. */
	private boolean valueHandler(Type target, Type handler, Type value) {
		List<Type> withParams = new ArrayList<>(List.of(value));
		withParams.addAll(List.of(target.getArgumentTypes()));
		if (handler.equals(Type.getMethodType(value, value)) || handler.equals(Type.getMethodType(value, withParams.toArray(Type[]::new)))) {
			return true;
		}
		return fail("must be " + simple(value) + " " + inject.handlerName() + "(" + simple(value) + " value[, "
				+ describeArgs(target) + "]), but is " + describe(handler));
	}

	/** The handler's type without its trailing {@code @Share} parameters, or null when they are not last or not LocalRef. */
	private Type withoutShares() {
		Type handler = Type.getMethodType(inject.handlerDesc());
		Type[] args = handler.getArgumentTypes();
		int shares = inject.shares().size();
		if (shares == 0) return handler;
		if (shares > args.length) return null;
		for (int i = args.length - shares; i < args.length; i++) {
			if (!args[i].getInternalName().equals(ApiNames.LOCAL_REF)) return null;
		}
		return Type.getMethodType(handler.getReturnType(), Arrays.copyOf(args, args.length - shares));
	}

	/** Each numeric constant site must be used as the handler's type; strings need a String handler. */
	boolean checkConstants(Method method, List<Integer> sites) {
		Type value = Type.getMethodType(inject.handlerDesc()).getArgumentTypes()[0];
		List<Instruction> insns = new ArrayList<>();
		method.getImplementation().getInstructions().forEach(insns::add);
		for (int site : sites) {
			Opcode op = insns.get(site).getOpcode();
			if (op == Opcode.CONST_STRING || op == Opcode.CONST_STRING_JUMBO) {
				if (!value.getDescriptor().equals("Ljava/lang/String;")) return fail("constant " + inject.at().constant() + " is a String, but the handler takes " + simple(value));
				continue;
			}
			Optional<Character> used = ConstantUse.provenType(method, site);
			if (used.isEmpty()) {
				return fail("cannot tell how constant " + inject.at().constant() + " is used in " + targetName + " in " + version
						+ "; pick another site");
			}
			char want = value.getSort() == Type.OBJECT || value.getSort() == Type.ARRAY ? 'L' : value.getDescriptor().charAt(0);
			if (used.get() != want) {
				return fail("constant " + inject.at().constant() + " is used as " + typeName(used.get()) + " in " + targetName + " in "
						+ version + ", but the handler takes " + simple(value));
			}
		}
		return true;
	}

	private boolean fail(String message) {
		problems.add(where + ": handler for " + targetName + " in " + version + " " + message);
		return false;
	}

	private String describe(Type handler) {
		return simple(handler.getReturnType()) + " " + inject.handlerName() + "(" + describeArgs(handler) + ")";
	}

	private static String describeArgs(Type method) {
		List<String> parts = new ArrayList<>();
		for (Type t : method.getArgumentTypes()) parts.add(simple(t));
		return String.join(", ", parts);
	}

	private static String typeName(char c) {
		return switch (c) {
			case 'I' -> "int";
			case 'J' -> "long";
			case 'F' -> "float";
			case 'D' -> "double";
			case 'Z' -> "boolean";
			case 'B' -> "byte";
			case 'S' -> "short";
			case 'C' -> "char";
			default -> "a reference";
		};
	}

	static String simple(Type type) {
		if (type.getSort() == Type.ARRAY) return simple(type.getElementType()) + "[]".repeat(type.getDimensions());
		String name = type.getClassName();
		int dot = name.lastIndexOf('.');
		return dot < 0 ? name : name.substring(dot + 1);
	}

	private static String boxed(Type type) {
		return switch (type.getSort()) {
			case Type.BOOLEAN -> "Boolean";
			case Type.BYTE -> "Byte";
			case Type.CHAR -> "Character";
			case Type.SHORT -> "Short";
			case Type.INT -> "Integer";
			case Type.LONG -> "Long";
			case Type.FLOAT -> "Float";
			case Type.DOUBLE -> "Double";
			default -> simple(type);
		};
	}
}
