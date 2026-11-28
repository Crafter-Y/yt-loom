package ytloom.build.ext;

import org.junit.jupiter.api.Test;
import ytloom.build.apk.ApkIndex;
import ytloom.build.model.InjectorKind;
import ytloom.build.resolve.CtorKind;
import ytloom.build.resolve.ResolvedInject;
import ytloom.runtime.sites.AtEntry;
import ytloom.build.testing.Compiled;
import ytloom.build.testing.World;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ReferenceCheckerTest {
	static final Set<String> NAMED_JAR = Set.of("com/example/Player", "com/example/Video", "com/example/Gone", "com/example/KeptName");

	static List<String> check(String body, String version) {
		Map<String, byte[]> named = Compiled.classes(Map.of("t.Uses",
				"package t;\nimport com.example.*;\npublic class Uses {\n" + body + "\n}\n"), World.get().namedJar());
		return ReferenceChecker.check(named, NAMED_JAR, ExtensionRemapperTest.mappings(version),
				ApkIndex.read(World.get().apks().get(version)));
	}

	@Test
	void checkerFlagsMissingMember() {
		String body = "void run(Player p) { p.legacy(); }";
		assertEquals(List.of(), check(body, "1.0.0"));
		List<String> problems = check(body, "1.1.0");
		assertEquals(1, problems.size(), problems.toString());
		assertTrue(problems.get(0).contains("t.Uses") && problems.get(0).contains("com.example.Player.legacy()V")
				&& problems.get(0).contains("1.1.0"), problems.get(0));
	}

	@Test
	void checkerFlagsMissingClass() {
		List<String> problems = check("Object make() { return new Gone(); }", "1.1.0");
		assertFalse(problems.isEmpty());
		assertTrue(problems.get(0).contains("com.example.Gone"), problems.get(0));
	}

	@Test
	void checkerFlagsMissingMethodReference() {
		String body = "Runnable run(Player p) { return p::legacy; }";
		assertEquals(List.of(), check(body, "1.0.0"));
		List<String> problems = check(body, "1.1.0");
		assertEquals(1, problems.size(), problems.toString());
		assertTrue(problems.get(0).contains("com.example.Player.legacy()V"), problems.get(0));
	}

	@Test
	void checkerAcceptsLambdaOfMappedInterface() {
		assertEquals(List.of(), check("Listener make() { return v -> {}; }", "1.1.0"));
	}

	@Test
	void checkerAcceptsPlatformAndKeptNames() {
		assertEquals(List.of(), check("String run(Player p, KeptName k) { k.keep(); Player.lastPlayed = null; return p.toString(); }", "1.1.0"));
	}

	@Test
	void loomFieldsAreExempt() {
		ProjectPrefix prefix = ProjectPrefix.of("g", "n");
		var inject = new ResolvedInject("t/M", "onNop", "(Lytloom/api/CallbackInfo;)V", "com/example/Player",
				"nop", "()V", "c", "g", "()V", false, false, CtorKind.NO_ARG, InjectorKind.INJECT,
				new AtEntry(AtEntry.Point.HEAD, null, 0, null, -1, AtEntry.Shift.BEFORE, null, null), false, 1, null, -1, List.of());
		byte[] bridge = BridgeGenerator.generate("t/M", List.of(inject), prefix).classFile();
		assertEquals(List.of(), ReferenceChecker.check(Map.of("t/M$LoomBridge", bridge), NAMED_JAR,
				ExtensionRemapperTest.mappings("1.1.0"), ApkIndex.read(World.get().apks().get("1.1.0"))));
	}
}
