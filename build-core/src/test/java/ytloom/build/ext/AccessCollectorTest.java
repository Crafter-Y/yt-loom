package ytloom.build.ext;

import org.junit.jupiter.api.Test;
import ytloom.build.apk.ApkIndex;
import ytloom.build.testing.Compiled;
import ytloom.build.testing.World;
import ytloom.runtime.data.AccessEntry;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AccessCollectorTest {
	static List<AccessEntry> collect(String source, String version) {
		Map<String, byte[]> named = Compiled.classes(Map.of("t.Uses", source), World.get().namedJar());
		Map<String, byte[]> official = ExtensionRemapper.remap(named, ExtensionRemapperTest.mappings(version), World.get().namedJar(), null);
		return AccessCollector.collect(official, ApkIndex.read(World.get().apks().get(version)));
	}

	@Test
	void accessCollectsPrivateCall() {
		List<AccessEntry> entries = collect("package t;\nimport com.example.*;\npublic class Uses {\n\tint run(Player p) { return p.secret() + p.volume(); }\n}\n", "1.0.0");
		assertEquals(List.of(new AccessEntry(AccessEntry.Kind.METHOD, "La;", "b", "()I", false)), entries);
	}

	@Test
	void accessMarksOverriddenNonFinal() {
		List<AccessEntry> entries = collect("package t;\nimport com.example.*;\npublic class Uses extends Player {\n\t@Override public int volume() { return 1; }\n}\n", "1.1.0");
		assertEquals(List.of(
				new AccessEntry(AccessEntry.Kind.CLASS, "Lc;", null, null, true),
				new AccessEntry(AccessEntry.Kind.METHOD, "Lc;", "e", "()I", true)), entries);
	}

	@Test
	void writtenFinalFieldBecomesNonFinal() {
		List<AccessEntry> entries = collect("package t;\nimport com.example.*;\npublic class Uses {\n\tvoid run(Player p) { p.level = 4; }\n}\n", "1.0.0");
		assertEquals(List.of(new AccessEntry(AccessEntry.Kind.FIELD, "La;", "d", "I", true)), entries);
	}

	@Test
	void readFinalFieldKeepsFinal() {
		List<AccessEntry> entries = collect("package t;\nimport com.example.*;\npublic class Uses {\n\tint run(Player p) { return p.level; }\n}\n", "1.0.0");
		assertEquals(List.of(), entries);
	}
}
