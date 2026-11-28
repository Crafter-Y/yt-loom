package ytloom.build.resolve;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import ytloom.build.ApiNames;
import ytloom.build.Problems;
import ytloom.build.apk.ApkIndex;
import ytloom.build.apk.ClassInfo;
import ytloom.build.apk.MemberInfo;
import ytloom.build.mappings.VersionMappings;
import ytloom.build.model.InjectorDecl;
import ytloom.build.model.MixinDecl;
import ytloom.runtime.sites.AtEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Resolves each mixin's inject targets against one version's mappings and APK, and checks the handlers. */
public final class TargetResolver {
	private static final Set<String> SUPPORTED_POINTS = Set.of("HEAD", "RETURN", "TAIL", "INVOKE", "FIELD", "NEW", "CONSTANT");

	private TargetResolver() {
	}

	/** Versions an inject applies to: the mixin's versions (default: all configured), narrowed by the inject's. */
	public static List<String> effectiveVersions(MixinDecl mixin, InjectorDecl inject, List<String> configured, Problems problems) {
		for (String v : mixin.versions()) {
			if (!configured.contains(v)) {
				problems.add(binary(mixin.className()) + ": @Mixin(versions) names " + v + ", which is not a configured version ("
						+ String.join(", ", configured) + ")");
			}
		}
		for (String v : inject.versions()) {
			if (!configured.contains(v)) {
				problems.add(binary(mixin.className()) + "." + inject.handlerName() + ": @Inject(versions) names " + v
						+ ", which is not a configured version (" + String.join(", ", configured) + ")");
			}
		}
		if (inject.cancelCall() != null && !inject.cancellable()) {
			String call = inject.cancelCall().equals("cancel") ? "ci.cancel()" : "ci.setReturnValue(…), which cancels,";
			problems.add(binary(mixin.className()) + "." + inject.handlerName() + ": calls " + call
					+ " but the @Inject is not cancellable; add cancellable = true");
		}
		List<String> base = mixin.versions().isEmpty() ? configured : mixin.versions();
		return configured.stream()
				.filter(base::contains)
				.filter(v -> inject.versions().isEmpty() || inject.versions().contains(v))
				.toList();
	}

	/** The injects of {@code mixin} that apply to {@code version}, one per target class. */
	public static List<ResolvedInject> resolve(MixinDecl mixin, String version, VersionMappings mappings, ApkIndex apk,
			Problems problems) {
		String mixinName = binary(mixin.className());
		List<String> targets = targets(mixin, version, mappings, problems);
		List<ResolvedInject> resolved = new ArrayList<>();
		for (InjectorDecl inject : mixin.injects()) {
			boolean applies = (mixin.versions().isEmpty() || mixin.versions().contains(version))
					&& (inject.versions().isEmpty() || inject.versions().contains(version));
			if (!applies) continue;
			String where = mixinName + "." + inject.handlerName();
			if (!SUPPORTED_POINTS.contains(inject.at().point())) {
				problems.add(where + ": @At(\"" + inject.at().point() + "\") is not supported");
				continue;
			}
			for (String target : targets) {
				resolveOne(mixin, inject, target, targets.size() > 1, version, mappings, apk, problems).ifPresent(resolved::add);
			}
		}
		return resolved;
	}

	private static List<String> targets(MixinDecl mixin, String version, VersionMappings mappings, Problems problems) {
		List<String> targets = new ArrayList<>(mixin.targetClasses());
		for (String raw : mixin.targetStrings()) {
			String name = raw.replace('.', '/');
			if (mappings.knowsNamedClass(name)) {
				targets.add(name);
			} else if (mappings.officialClassByIntermediary(name).isPresent()) {
				targets.add(mappings.toNamedClass(mappings.officialClassByIntermediary(name).get()));
			} else {
				problems.add(binary(mixin.className()) + ": @Mixin(targets) \"" + raw + "\" is not a known class in " + version);
			}
		}
		return targets;
	}

	private static Optional<ResolvedInject> resolveOne(MixinDecl mixin, InjectorDecl inject, String namedOwner, boolean multiTarget,
			String version, VersionMappings mappings, ApkIndex apk, Problems problems) {
		String where = binary(mixin.className()) + "." + inject.handlerName();
		String officialOwner = mappings.toOfficialClass(namedOwner);
		Optional<ClassInfo> cls = apk.cls(officialOwner);
		if (cls.isEmpty()) {
			problems.add(where + ": target class " + binary(namedOwner) + " does not exist in " + version);
			return Optional.empty();
		}
		Optional<MemberInfo> found = findTarget(cls.get(), inject.method(), where, namedOwner, version, mappings, problems);
		if (found.isEmpty()) return Optional.empty();
		MemberInfo target = found.get();
		if (target.name().equals("<init>") && inject.at().point().equals("HEAD")) {
			problems.add(where + ": cannot inject at HEAD of <init> of " + binary(namedOwner)
					+ "; the object is not constructed there yet, use RETURN or TAIL");
			return Optional.empty();
		}
		String namedDesc = mappings.namedDesc(target.desc());
		boolean isStatic = (target.access() & Opcodes.ACC_STATIC) != 0;
		if (!handlerMatches(inject, namedDesc, where, namedOwner, version, problems)) return Optional.empty();

		boolean staticHandler = (inject.handlerAccess() & Opcodes.ACC_STATIC) != 0;
		Optional<CtorKind> ctor = staticHandler ? Optional.of(CtorKind.NONE) : ctorKind(mixin, namedOwner, isStatic, multiTarget);
		if (ctor.isEmpty()) {
			String need = isStatic ? "a public no-arg constructor (static target)"
					: multiTarget ? "a public no-arg or (Object) constructor (several targets)"
					: "a public constructor taking " + simple(Type.getObjectType(namedOwner)) + " (or Object), or a public no-arg one";
			problems.add(binary(mixin.className()) + ": invalid constructor; needs " + need);
			return Optional.empty();
		}
		SiteResolver sites = new SiteResolver(where, version, mappings, apk, problems);
		Optional<AtEntry> at = sites.official(inject);
		if (at.isEmpty()) return Optional.empty();
		Optional<Integer> matches = sites.count(at.get(), inject.at(), target, binary(namedOwner) + "." + methodName(inject.method()));
		if (matches.isEmpty()) return Optional.empty();
		return Optional.of(new ResolvedInject(mixin.className(), inject.handlerName(), inject.handlerDesc(), namedOwner,
				methodName(inject.method()), namedDesc, officialOwner, target.name(), target.desc(), isStatic, inject.cancellable(),
				ctor.get(), inject.kind(), at.get(), staticHandler, matches.get()));
	}

	/** {@code play} or {@code play(Lcom/example/Video;)V} → {@code play}. */
	private static String methodName(String method) {
		int paren = method.indexOf('(');
		return paren < 0 ? method : method.substring(0, paren);
	}

	/**
	 * The one method of {@code cls} that {@code method} (a named name or {@code <init>}, optionally with a named descriptor)
	 * names; no match or several matches is a problem.
	 */
	private static Optional<MemberInfo> findTarget(ClassInfo cls, String method, String where, String namedOwner, String version,
			VersionMappings mappings, Problems problems) {
		String methodName = methodName(method);
		String methodDesc = method.length() == methodName.length() ? null : method.substring(methodName.length());
		if (methodName.startsWith("<") && !methodName.equals("<init>")) {
			problems.add(where + ": cannot inject into " + methodName + " of " + binary(namedOwner));
			return Optional.empty();
		}
		List<MemberInfo> candidates = new ArrayList<>();
		for (MemberInfo m : cls.methods().values()) {
			if (m.name().startsWith("<") != methodName.startsWith("<")) continue;
			if (m.name().equals("<clinit>")) continue;
			String named = m.name().startsWith("<") ? m.name() : mappings.namedMethodName(cls.name(), m.name(), m.desc());
			if (!named.equals(methodName)) continue;
			if (methodDesc != null && !mappings.namedDesc(m.desc()).equals(methodDesc)) continue;
			candidates.add(m);
		}
		candidates.sort((a, b) -> mappings.namedDesc(a.desc()).compareTo(mappings.namedDesc(b.desc())));
		if (candidates.isEmpty()) {
			problems.add(where + ": method " + binary(namedOwner) + "." + method + " does not exist in " + version);
			return Optional.empty();
		}
		if (candidates.size() > 1) {
			problems.add(where + ": method " + binary(namedOwner) + "." + method + " is ambiguous in " + version
					+ "; name one of: " + candidates.stream().map(m -> methodName + mappings.namedDesc(m.desc()))
					.collect(Collectors.joining(", ")));
			return Optional.empty();
		}
		return Optional.of(candidates.getFirst());
	}

	/** Whether the handler takes the target's parameters plus the matching callback and returns void; else a problem. */
	private static boolean handlerMatches(InjectorDecl inject, String targetNamedDesc, String where, String namedOwner,
			String version, Problems problems) {
		Type targetType = Type.getMethodType(targetNamedDesc);
		boolean isVoid = targetType.getReturnType().getSort() == Type.VOID;
		List<Type> expectedArgs = new ArrayList<>(List.of(targetType.getArgumentTypes()));
		expectedArgs.add(Type.getObjectType(ApiNames.callback(isVoid)));
		String expectedDesc = Type.getMethodDescriptor(Type.VOID_TYPE, expectedArgs.toArray(Type[]::new));
		if (inject.handlerDesc().equals(expectedDesc)) return true;
		problems.add(where + ": handler for " + binary(namedOwner) + "." + methodName(inject.method()) + " in " + version
				+ " must be void " + inject.handlerName() + expectedSignature(targetType, isVoid) + ", but is "
				+ inject.handlerName() + readable(Type.getMethodType(inject.handlerDesc())));
		return false;
	}

	private static Optional<CtorKind> ctorKind(MixinDecl mixin, String namedOwner, boolean isStatic, boolean multiTarget) {
		boolean noArg = mixin.publicCtorDescs().contains("()V");
		boolean object = mixin.publicCtorDescs().contains("(Ljava/lang/Object;)V");
		boolean exact = mixin.publicCtorDescs().contains("(L" + namedOwner + ";)V");
		if (isStatic) return noArg ? Optional.of(CtorKind.NO_ARG) : Optional.empty();
		if (!multiTarget && exact) return Optional.of(CtorKind.TARGET);
		if (object) return Optional.of(CtorKind.TARGET_OBJECT);
		if (noArg) return Optional.of(CtorKind.NO_ARG);
		return Optional.empty();
	}

	private static String expectedSignature(Type target, boolean isVoid) {
		List<String> parts = new ArrayList<>();
		for (Type t : target.getArgumentTypes()) parts.add(simple(t));
		parts.add(isVoid ? "CallbackInfo" : "CallbackInfoReturnable<" + boxed(target.getReturnType()) + ">");
		return "(" + String.join(", ", parts) + ")";
	}

	private static String readable(Type method) {
		List<String> parts = new ArrayList<>();
		for (Type t : method.getArgumentTypes()) parts.add(simple(t));
		return "(" + String.join(", ", parts) + ")";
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

	static String binary(String internalName) {
		return internalName.replace('/', '.');
	}
}
