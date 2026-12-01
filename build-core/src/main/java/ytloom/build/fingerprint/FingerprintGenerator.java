package ytloom.build.fingerprint;

import ytloom.build.LoomBuildException;
import ytloom.build.apk.ApkIndex;
import ytloom.build.apk.ClassInfo;
import ytloom.build.apk.MemberInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public final class FingerprintGenerator {
	static final int SIZE = 3;

	private FingerprintGenerator() {
	}

	public static Map<String, List<String>> generate(Map<String, ApkIndex> byVersion) {
		Map<String, Set<String>> signatures = new LinkedHashMap<>();
		byVersion.forEach((v, apk) -> signatures.put(v, signatures(apk)));
		List<String> problems = new ArrayList<>();
		Map<String, List<String>> result = new LinkedHashMap<>();
		for (Map.Entry<String, Set<String>> entry : signatures.entrySet()) {
			TreeSet<String> unique = new TreeSet<>(entry.getValue());
			signatures.forEach((other, set) -> {
				if (!other.equals(entry.getKey())) unique.removeAll(set);
			});
			if (unique.isEmpty()) {
				String other = signatures.entrySet().stream()
						.filter(e -> !e.getKey().equals(entry.getKey()) && e.getValue().containsAll(entry.getValue()))
						.map(Map.Entry::getKey).findFirst()
						.orElse(String.join("/", signatures.keySet().stream().filter(k -> !k.equals(entry.getKey())).toList()));
				String a = entry.getKey().compareTo(other) < 0 ? entry.getKey() : other;
				String b = a.equals(entry.getKey()) ? other : entry.getKey();
				problems.add("versions " + a + " and " + b + " cannot be told apart: every method of " + entry.getKey()
						+ " also exists in " + other);
				continue;
			}
			result.put(entry.getKey(), unique.stream().limit(SIZE).toList());
		}
		if (!problems.isEmpty()) throw new LoomBuildException(problems.stream().distinct().toList());
		return result;
	}

	public static Set<String> signatures(ApkIndex apk) {
		Set<String> signatures = new HashSet<>();
		for (String name : apk.classNames()) {
			ClassInfo cls = apk.cls(name).orElseThrow();
			for (MemberInfo m : cls.methods().values()) signatures.add("L" + name + ";->" + m.name() + m.desc());
		}
		return signatures;
	}
}
