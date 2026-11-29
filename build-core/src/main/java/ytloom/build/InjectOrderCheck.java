package ytloom.build;

import com.android.tools.smali.dexlib2.iface.Method;
import ytloom.build.apk.ApkIndex;
import ytloom.runtime.LoomPatchException;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.dex.InjectApplier;
import ytloom.runtime.dex.MethodWrapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Applies each patch's injects to their methods in patch order, so injects of one patch that break each other fail the build. */
final class InjectOrderCheck {
	record Labeled(InjectEntry inject, String handler) {
	}

	private InjectOrderCheck() {
	}

	static void check(List<Labeled> injects, ApkIndex apk, String version, Problems problems) {
		Map<String, List<Labeled>> byMethod = new LinkedHashMap<>();
		for (Labeled l : injects) {
			InjectEntry i = l.inject();
			if (i.kind().equals("ADD")) continue;
			String key = i.patchId() + " " + i.owner() + "->" + i.name() + i.desc();
			List<Labeled> group = byMethod.computeIfAbsent(key, k -> new ArrayList<>());
			if (i.kind().equals("OVERWRITE")) group.add(0, l);
			else group.add(l);
		}
		for (List<Labeled> group : byMethod.values()) {
			if (group.size() < 2) continue;
			InjectEntry first = group.get(0).inject();
			String owner = first.owner().substring(1, first.owner().length() - 1);
			Method method = apk.dexMethod(owner, first.name(), first.desc()).orElse(null);
			for (Labeled l : group) {
				if (method == null) break;
				try {
					method = apply(method, l.inject());
				} catch (LoomPatchException e) {
					problems.add(l.handler() + ": after the injects before it in its patch, in " + version + ": " + e.getMessage());
					break;
				}
			}
		}
	}

	private static Method apply(Method method, InjectEntry inject) {
		return switch (inject.kind()) {
			case "OVERWRITE" -> MethodWrapper.overwrite(method, InjectApplier.bridge(inject));
			case "WRAP_METHOD" -> MethodWrapper.wrap(method, InjectApplier.bridge(inject), "original").get(0);
			default -> InjectApplier.apply(method, inject);
		};
	}
}
