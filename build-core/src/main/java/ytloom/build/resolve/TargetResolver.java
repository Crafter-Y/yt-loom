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
import ytloom.build.model.InjectorKind;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.ShareDecl;
import ytloom.runtime.sites.AtEntry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public final class TargetResolver {
	private static final Set<String> SUPPORTED_POINTS = Set.of("HEAD", "RETURN", "TAIL", "INVOKE", "FIELD", "NEW", "CONSTANT");

	private TargetResolver() {
	}

	public static List<String> effectiveVersions(MixinDecl mixin, InjectorDecl inject, List<String> configured, Problems problems) {
		checkVersions(binary(mixin.className()) + ": @Mixin(versions)", mixin.versions(), configured, problems);
		checkVersions(binary(mixin.className()) + "." + inject.handlerName() + ": @Inject(versions)", inject.versions(), configured, problems);
		if (inject.cancelCall() != null && !inject.cancellable()) {
			String call = inject.cancelCall().equals("cancel") ? "ci.cancel()" : "ci.setReturnValue(…), which cancels,";
			problems.add(binary(mixin.className()) + "." + inject.handlerName() + ": calls " + call
					+ " but the @Inject is not cancellable; add cancellable = true");
		}
		return configured.stream().filter(v -> applies(mixin, inject, v)).toList();
	}

	public static void checkVersionSyntax(List<MixinDecl> mixins) {
		Problems problems = new Problems();
		for (MixinDecl mixin : mixins) {
			checkSyntax(binary(mixin.className()) + ": @Mixin(versions)", mixin.versions(), problems);
			for (InjectorDecl inject : mixin.injects()) {
				checkSyntax(binary(mixin.className()) + "." + inject.handlerName() + ": @Inject(versions)", inject.versions(), problems);
			}
		}
		problems.throwIfAny();
	}

	private static void checkSyntax(String where, List<String> entries, Problems problems) {
		for (String entry : entries) {
			try {
				VersionRange.parse(entry);
			} catch (IllegalArgumentException e) {
				problems.add(where + " names " + entry + ", which is neither a version nor a range like 20.26.46..");
			}
		}
	}

	public static boolean applies(MixinDecl mixin, InjectorDecl inject, String version) {
		return VersionRange.matches(mixin.versions(), version) && VersionRange.matches(inject.versions(), version);
	}

	private static void checkVersions(String where, List<String> entries, List<String> configured, Problems problems) {
		for (String entry : entries) {
			VersionRange range = VersionRange.parse(entry);
			if (configured.stream().anyMatch(range::contains)) continue;
			problems.add(where + " names " + entry + (entry.contains("..") ? ", which contains no configured version ("
					: ", which is not a configured version (") + String.join(", ", configured) + ")");
		}
	}

	public static List<ResolvedInject> resolve(MixinDecl mixin, String version, VersionMappings mappings, ApkIndex apk,
			Problems problems) {
		String mixinName = binary(mixin.className());
		List<String> targets = targets(mixin, version, mappings, problems);
		List<ResolvedInject> resolved = new ArrayList<>();
		checkShareTypes(mixin, mixinName, problems);
		for (InjectorDecl inject : mixin.injects()) {
			if (!applies(mixin, inject, version)) continue;
			String where = mixinName + "." + inject.handlerName();
			if (!SUPPORTED_POINTS.contains(inject.at().point())) {
				problems.add(where + ": @At(\"" + inject.at().point() + "\") is not supported");
				continue;
			}
			for (String target : targets) {
				Optional<ResolvedInject> r = inject.kind() == InjectorKind.ADD
						? resolveAdd(mixin, inject, target, targets.size() > 1, version, mappings, apk, problems)
						: resolveOne(mixin, inject, target, targets.size() > 1, version, mappings, apk, problems);
				r.ifPresent(resolved::add);
			}
		}
		return resolved;
	}

	public static List<String> targets(MixinDecl mixin, String version, VersionMappings mappings, Problems problems) {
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
		Optional<MemberInfo> found = findTarget(cls.get(), inject.method(), where, namedOwner, version, mappings, apk, problems);
		if (found.isEmpty()) return Optional.empty();
		MemberInfo target = found.get();
		if (target.name().equals("<init>") && (inject.kind() == InjectorKind.WRAP_METHOD || inject.kind() == InjectorKind.OVERWRITE)) {
			problems.add(where + ": cannot wrap or overwrite a constructor (" + binary(namedOwner) + ".<init>)");
			return Optional.empty();
		}
		if (target.name().equals("<init>") && inject.at().point().equals("HEAD")) {
			problems.add(where + ": cannot inject at HEAD of <init> of " + binary(namedOwner)
					+ "; the object is not constructed there yet, use RETURN or TAIL");
			return Optional.empty();
		}
		String namedDesc = mappings.namedDesc(target.desc());
		boolean isStatic = (target.access() & Opcodes.ACC_STATIC) != 0;
		String targetName = binary(namedOwner) + "." + methodName(inject.method());
		SiteResolver sites = new SiteResolver(where, version, mappings, apk, problems);
		Optional<SiteResolver.ResolvedAt> resolvedAt = sites.official(inject);
		if (resolvedAt.isEmpty()) return Optional.empty();
		AtEntry at = resolvedAt.get().entry();
		Optional<List<Integer>> matches = sites.sites(at, inject.at(), target, targetName);
		if (matches.isEmpty()) return Optional.empty();
		SiteCall site = sites.siteCall(resolvedAt.get().named(), target, matches.get());
		HandlerCheck handler = new HandlerCheck(inject, where, targetName, version, problems);
		if (!handler.check(namedDesc, at, site)) return Optional.empty();
		if (at.point() == AtEntry.Point.NEW && inject.kind() != InjectorKind.INJECT
				&& !sites.sameConstructor(target, matches.get())) {
			problems.add(where + ": the object made at the selected NEW in " + targetName + " in " + version
					+ " is copied or replaced before its constructor runs, or the sites call different constructors; yt-loom cannot follow that");
			return Optional.empty();
		}
		if (inject.kind() == InjectorKind.MODIFY_EXPRESSION_VALUE && at.point() == AtEntry.Point.CONSTANT
				&& !handler.checkConstants(apk.dexMethod(target.owner(), target.name(), target.desc()).orElseThrow(), matches.get())) {
			return Optional.empty();
		}

		boolean staticHandler = (inject.handlerAccess() & Opcodes.ACC_STATIC) != 0;
		Optional<CtorKind> ctor = staticHandler ? Optional.of(CtorKind.NONE) : ctorKind(mixin, namedOwner, isStatic, multiTarget);
		if (ctor.isEmpty()) {
			String need = isStatic ? "a public no-arg constructor (static target)"
					: multiTarget ? "a public no-arg or (Object) constructor (several targets)"
					: "a public constructor taking " + HandlerCheck.simple(Type.getObjectType(namedOwner)) + " (or Object), or a public no-arg one";
			problems.add(binary(mixin.className()) + ": invalid constructor; needs " + need);
			return Optional.empty();
		}
		return Optional.of(new ResolvedInject(mixin.className(), inject.handlerName(), inject.handlerDesc(), namedOwner,
				methodName(inject.method()), namedDesc, officialOwner, target.name(), target.desc(), isStatic, inject.cancellable(),
				ctor.get(), inject.kind(), at, staticHandler, sites.candidateCount(at, target), site, inject.argIndex(), shareNames(inject)));
	}

	private static Optional<ResolvedInject> resolveAdd(MixinDecl mixin, InjectorDecl inject, String namedOwner, boolean multiTarget,
			String version, VersionMappings mappings, ApkIndex apk, Problems problems) {
		String where = binary(mixin.className()) + "." + inject.handlerName();
		String officialOwner = mappings.toOfficialClass(namedOwner);
		Optional<ClassInfo> cls = apk.cls(officialOwner);
		if (cls.isEmpty()) {
			problems.add(where + ": target class " + binary(namedOwner) + " does not exist in " + version);
			return Optional.empty();
		}
		Type handler = Type.getMethodType(inject.handlerDesc());
		List<Type> params = new ArrayList<>(List.of(handler.getArgumentTypes()));
		boolean superCall = !params.isEmpty() && params.getLast().getInternalName().equals(ApiNames.OPERATION);
		if (superCall) params.removeLast();
		String namedDesc = Type.getMethodDescriptor(handler.getReturnType(), params.toArray(Type[]::new));
		String name = inject.method();
		for (MemberInfo m : cls.get().methods().values()) {
			if (!m.name().startsWith("<") && namedMethodName(cls.get().name(), m, mappings, apk).equals(name)
					&& mappings.namedDesc(m.desc()).equals(namedDesc)) {
				problems.add(where + ": " + binary(namedOwner) + " already declares " + name + " in " + version + "; @Add only adds new methods");
				return Optional.empty();
			}
		}
		String officialName = name;
		boolean platformAncestor = false;
		boolean overridden = false;
		List<String> ancestors = apk.ancestors(officialOwner);
		for (String ancestor : ancestors.subList(1, ancestors.size())) {
			Optional<ClassInfo> a = apk.cls(ancestor);
			if (a.isEmpty()) {
				platformAncestor = true;
				continue;
			}
			for (MemberInfo m : a.get().methods().values()) {
				if (!m.name().startsWith("<") && mappings.namedMethodName(ancestor, m.name(), m.desc()).equals(name)
						&& mappings.namedDesc(m.desc()).equals(namedDesc)) {
					officialName = m.name();
					overridden = true;
				}
			}
			if (overridden) break;
		}
		if (superCall && !overridden && !platformAncestor) {
			problems.add(where + ": no superclass of " + binary(namedOwner) + " has " + name + namedDesc + " in " + version + " for superCall");
			return Optional.empty();
		}
		boolean staticHandler = (inject.handlerAccess() & Opcodes.ACC_STATIC) != 0;
		Optional<CtorKind> ctor = staticHandler ? Optional.of(CtorKind.NONE) : ctorKind(mixin, namedOwner, false, multiTarget);
		if (ctor.isEmpty()) {
			problems.add(binary(mixin.className()) + ": invalid constructor; needs a public constructor taking "
					+ HandlerCheck.simple(Type.getObjectType(namedOwner)) + " (or Object), or a public no-arg one");
			return Optional.empty();
		}
		AtEntry head = new AtEntry(AtEntry.Point.HEAD, null, 0, null, -1, AtEntry.Shift.BEFORE, null, null);
		return Optional.of(new ResolvedInject(mixin.className(), inject.handlerName(), inject.handlerDesc(), namedOwner, name, namedDesc,
				officialOwner, officialName, mappings.officialDesc(namedDesc), false, false, ctor.get(), InjectorKind.ADD, head, staticHandler,
				1, null, superCall ? 1 : -1, List.of()));
	}

	private static List<String> shareNames(InjectorDecl inject) {
		return inject.shares().stream().map(ShareDecl::name).toList();
	}

	private static void checkShareTypes(MixinDecl mixin, String mixinName, Problems problems) {
		Map<String, String> types = new HashMap<>();
		for (InjectorDecl inject : mixin.injects()) {
			for (ShareDecl share : inject.shares()) {
				String key = methodName(inject.method()) + " " + share.name();
				String known = types.putIfAbsent(key, share.type());
				if (known != null && !known.equals(share.type())) {
					problems.add(mixinName + "." + inject.handlerName() + ": @Share(\"" + share.name() + "\") is LocalRef<"
							+ HandlerCheck.simple(Type.getType(share.type())) + "> here but LocalRef<" + HandlerCheck.simple(Type.getType(known))
							+ "> in another handler of " + methodName(inject.method()));
				}
			}
		}
	}

	static String namedMethodName(String owner, MemberInfo m, VersionMappings mappings, ApkIndex apk) {
		String own = mappings.namedMethodName(owner, m.name(), m.desc());
		if (!own.equals(m.name())) return own;
		List<String> ancestors = apk.ancestors(owner);
		for (String ancestor : ancestors.subList(1, ancestors.size())) {
			boolean declares = apk.cls(ancestor).map(c -> c.methods().containsKey(m.name() + m.desc())).orElse(false);
			if (!declares) continue;
			String inherited = mappings.namedMethodName(ancestor, m.name(), m.desc());
			if (!inherited.equals(m.name())) return inherited;
		}
		return own;
	}

	private static String methodName(String method) {
		int paren = method.indexOf('(');
		return paren < 0 ? method : method.substring(0, paren);
	}

	private static Optional<MemberInfo> findTarget(ClassInfo cls, String method, String where, String namedOwner, String version,
			VersionMappings mappings, ApkIndex apk, Problems problems) {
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
			String named = m.name().startsWith("<") ? m.name() : namedMethodName(cls.name(), m, mappings, apk);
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

	static String binary(String internalName) {
		return internalName.replace('/', '.');
	}
}
