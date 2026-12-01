package ytloom.build.resolve;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import ytloom.build.Problems;
import ytloom.build.apk.ApkIndex;
import ytloom.build.apk.ClassInfo;
import ytloom.build.apk.MemberInfo;
import ytloom.build.mappings.VersionMappings;
import ytloom.build.model.AtDecl;
import ytloom.build.model.InjectorDecl;
import ytloom.runtime.sites.AtEntry;
import ytloom.runtime.sites.SiteMatcher;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

final class SiteResolver {
	private final String where;
	private final String version;
	private final VersionMappings mappings;
	private final ApkIndex apk;
	private final Problems problems;

	record NamedRef(String owner, String name, String desc) {
	}

	record ResolvedAt(AtEntry entry, NamedRef named) {
	}

	private record Ref(String official, NamedRef named) {
	}

	SiteResolver(String where, String version, VersionMappings mappings, ApkIndex apk, Problems problems) {
		this.where = where;
		this.version = version;
		this.mappings = mappings;
		this.apk = apk;
		this.problems = problems;
	}

	Optional<ResolvedAt> official(InjectorDecl inject) {
		AtEntry from = null;
		AtEntry to = null;
		if (!inject.sliceFrom().point().equals("HEAD")) {
			Optional<ResolvedAt> f = official(inject.sliceFrom());
			if (f.isEmpty()) return Optional.empty();
			from = f.get().entry();
		}
		if (!inject.sliceTo().point().equals("TAIL")) {
			Optional<ResolvedAt> t = official(inject.sliceTo());
			if (t.isEmpty()) return Optional.empty();
			to = t.get().entry();
		}
		Optional<ResolvedAt> at = official(inject.at());
		if (at.isEmpty()) return at;
		AtEntry a = at.get().entry();
		return Optional.of(new ResolvedAt(new AtEntry(a.point(), a.target(), a.opcode(), a.constant(), a.ordinal(), a.shift(), from, to),
				at.get().named()));
	}

	private Optional<ResolvedAt> official(AtDecl at) {
		AtEntry.Point point = AtEntry.Point.valueOf(at.point());
		String target = null;
		NamedRef named = null;
		if (point == AtEntry.Point.INVOKE || point == AtEntry.Point.FIELD || point == AtEntry.Point.NEW) {
			if (at.target() == null) {
				problems.add(where + ": @At(\"" + at.point() + "\") needs a target");
				return Optional.empty();
			}
			Optional<Ref> ref = switch (point) {
				case INVOKE -> member(at.target(), true);
				case FIELD -> member(at.target(), false);
				default -> type(at.target());
			};
			if (ref.isEmpty()) return Optional.empty();
			target = ref.get().official();
			named = ref.get().named();
		}
		if ((point == AtEntry.Point.CONSTANT) && at.constant() == null) {
			problems.add(where + ": @At(\"CONSTANT\") needs a constant");
			return Optional.empty();
		}
		return Optional.of(new ResolvedAt(new AtEntry(point, target, at.opcode(), at.constant(), at.ordinal(),
				AtEntry.Shift.valueOf(at.shift()), null, null), named));
	}

	SiteCall siteCall(NamedRef named, MemberInfo target, List<Integer> sites) {
		if (named == null || sites.isEmpty()) return null;
		List<Instruction> insns = new ArrayList<>();
		apk.dexMethod(target.owner(), target.name(), target.desc()).orElseThrow().getImplementation().getInstructions().forEach(insns::add);
		Instruction first = insns.get(sites.get(0));
		if (first.getOpcode() == Opcode.NEW_INSTANCE) {
			int init = SiteMatcher.constructorCall(insns, sites.get(0));
			if (init < 0) return new SiteCall(named.owner(), named.name(), named.desc(), first.getOpcode());
			String desc = mappings.namedDesc(constructorDesc(insns.get(init)));
			return new SiteCall(named.owner(), "<init>", desc, first.getOpcode());
		}
		return new SiteCall(named.owner(), named.name(), named.desc(), first.getOpcode());
	}

	boolean sameConstructor(MemberInfo target, List<Integer> sites) {
		List<Instruction> insns = new ArrayList<>();
		apk.dexMethod(target.owner(), target.name(), target.desc()).orElseThrow().getImplementation().getInstructions().forEach(insns::add);
		String desc = null;
		for (int site : sites) {
			int init = SiteMatcher.constructorCall(insns, site);
			if (init < 0) return false;
			String d = constructorDesc(insns.get(init));
			if (desc != null && !desc.equals(d)) return false;
			desc = d;
		}
		return true;
	}

	private static String constructorDesc(Instruction init) {
		MethodReference ref = (MethodReference) ((ReferenceInstruction) init).getReference();
		return "(" + String.join("", ref.getParameterTypes()) + ")V";
	}

	int candidateCount(AtEntry at, MemberInfo target) {
		if (at.point() == AtEntry.Point.HEAD) return 1;
		return SiteMatcher.candidates(apk.dexMethod(target.owner(), target.name(), target.desc()).orElseThrow().getImplementation(), 0, at).size();
	}

	Optional<List<Integer>> sites(AtEntry at, AtDecl written, MemberInfo target, String namedTarget) {
		if (at.point() == AtEntry.Point.HEAD) return Optional.of(List.of(0));
		Optional<Method> method = apk.dexMethod(target.owner(), target.name(), target.desc());
		MethodImplementation code = method.map(Method::getImplementation).orElse(null);
		if (code == null) {
			problems.add(where + ": " + namedTarget + " has no code in " + version);
			return Optional.empty();
		}
		if (code.getRegisterCount() > 250) {
			problems.add(where + ": " + namedTarget + " uses " + code.getRegisterCount() + " registers in " + version
					+ "; methods with more than 250 cannot be edited inside");
			return Optional.empty();
		}
		List<Integer> candidates = SiteMatcher.candidates(code, 0, at);
		List<Integer> sites = SiteMatcher.select(candidates, at);
		String described = "@At(\"" + written.point() + "\"" + (written.target() == null ? "" : ", " + written.target())
				+ (written.constant() == null ? "" : ", constant " + written.constant()) + ")";
		if (sites.isEmpty()) {
			if (at.ordinal() >= 0) {
				problems.add(where + ": " + described + " ordinal " + at.ordinal() + " is out of range in " + namedTarget + ": "
						+ candidates.size() + " matches in " + version);
			} else {
				problems.add(where + ": " + described + " matches nothing in " + namedTarget + " in " + version);
			}
			return Optional.empty();
		}
		if (target.name().equals("<init>")) {
			int superCall = superCall(method.get());
			if (sites.get(0) <= superCall) {
				problems.add(where + ": " + described + " selects a site before the super() or this() call of " + namedTarget
						+ " in " + version + ", where the object does not exist yet");
				return Optional.empty();
			}
		}
		return Optional.of(sites);
	}

	private static int superCall(Method method) {
		List<Instruction> insns = new ArrayList<>();
		method.getImplementation().getInstructions().forEach(insns::add);
		int params = 1;
		for (CharSequence p : method.getParameterTypes()) params += p.charAt(0) == 'J' || p.charAt(0) == 'D' ? 2 : 1;
		return superCall(insns, method.getImplementation().getRegisterCount() - params);
	}

	static int superCall(List<Instruction> insns, int self) {
		Set<Integer> aliases = new HashSet<>(Set.of(self));
		for (int i = 0; i < insns.size(); i++) {
			Instruction insn = insns.get(i);
			Opcode op = insn.getOpcode();
			if ((op == Opcode.INVOKE_DIRECT || op == Opcode.INVOKE_DIRECT_RANGE)
					&& ((MethodReference) ((ReferenceInstruction) insn).getReference()).getName().equals("<init>")) {
				int first = insn instanceof RegisterRangeInstruction range ? range.getStartRegister()
						: ((FiveRegisterInstruction) insn).getRegisterC();
				if (aliases.contains(first)) return i;
				continue;
			}
			if (!op.setsRegister() || !(insn instanceof OneRegisterInstruction one)) continue;
			int written = one.getRegisterA();
			boolean copiesThis = op.name().startsWith("MOVE_OBJECT") && aliases.contains(((TwoRegisterInstruction) insn).getRegisterB());
			if (copiesThis) aliases.add(written);
			else aliases.remove(written);
		}
		return Integer.MAX_VALUE;
	}

	private Optional<Ref> member(String written, boolean method) {
		int semi = written.indexOf(';');
		if (!written.startsWith("L") || semi < 0) {
			problems.add(where + ": @At target " + written + " must look like Lpkg/Owner;" + (method ? "name(desc)ret" : "name:type"));
			return Optional.empty();
		}
		String owner = written.substring(1, semi);
		String rest = written.substring(semi + 1);
		int split = method ? rest.indexOf('(') : rest.indexOf(':');
		String name = split < 0 ? rest : rest.substring(0, split);
		String desc = split < 0 ? null : rest.substring(method ? split : split + 1);
		if (!mappings.knowsNamedClass(owner)) {
			if (desc == null) {
				problems.add(where + ": @At target " + written + " needs a descriptor; it is not a YouTube class");
				return Optional.empty();
			}
			return Optional.of(new Ref("L" + owner + ";->" + name + (method ? "" : ":") + mappings.officialDesc(desc),
					new NamedRef(owner, name, desc)));
		}
		String officialOwner = mappings.toOfficialClass(owner);
		if (apk.cls(officialOwner).isEmpty()) {
			problems.add(where + ": @At target " + written + " does not exist in " + version + " (no class " + owner.replace('/', '.') + ")");
			return Optional.empty();
		}
		List<MemberInfo> found = new ArrayList<>();
		for (String ancestor : apk.ancestors(officialOwner)) {
			Optional<ClassInfo> cls = apk.cls(ancestor);
			if (cls.isEmpty()) continue;
			for (MemberInfo m : (method ? cls.get().methods() : cls.get().fields()).values()) {
				String named = method ? (m.name().startsWith("<") ? m.name() : mappings.namedMethodName(ancestor, m.name(), m.desc()))
						: mappings.namedFieldName(ancestor, m.name(), m.desc());
				if (!named.equals(name)) continue;
				if (desc != null && !mappings.namedDesc(m.desc()).equals(desc)) continue;
				found.add(m);
			}
			if (!found.isEmpty()) break;
		}
		if (found.size() != 1) {
			problems.add(where + ": @At target " + written + (found.isEmpty() ? " does not exist in " + version
					: " is ambiguous in " + version + "; add the descriptor"));
			return Optional.empty();
		}
		MemberInfo m = found.get(0);
		return Optional.of(new Ref("L" + officialOwner + ";->" + m.name() + (method ? "" : ":") + m.desc(),
				new NamedRef(owner, name, mappings.namedDesc(m.desc()))));
	}

	private Optional<Ref> type(String written) {
		String owner = written.startsWith("L") && written.endsWith(";") ? written.substring(1, written.length() - 1) : written;
		owner = owner.replace('.', '/');
		NamedRef named = new NamedRef(owner, "<init>", "()V");
		if (!mappings.knowsNamedClass(owner)) return Optional.of(new Ref("L" + owner + ";", named));
		String official = mappings.toOfficialClass(owner);
		if (apk.cls(official).isEmpty()) {
			problems.add(where + ": @At target " + written + " does not exist in " + version);
			return Optional.empty();
		}
		return Optional.of(new Ref("L" + official + ";", named));
	}
}
