package ytloom.build.apk;

import org.junit.jupiter.api.Test;
import ytloom.build.testing.World;

import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.*;

class ApkIndexTest {
	private static ApkIndex index(String version) {
		return ApkIndex.read(World.get().apks().get(version));
	}

	@Test
	void foundInApk() {
		Resolution r = index("1.0.0").resolveMethod("a", "a", "(Lb;)V");
		assertEquals(Resolution.Kind.FOUND, r.kind());
		assertEquals("a", r.member().owner());
	}

	@Test
	void objectMethodsArePlatform() {
		assertEquals(Resolution.Kind.PLATFORM, index("1.0.0").resolveMethod("a", "toString", "()Ljava/lang/String;").kind());
	}

	@Test
	void missingInVersion() {
		// play's 1.0.0 name does not exist on Player in 1.1.0.
		assertEquals(Resolution.Kind.MISSING, index("1.1.0").resolveMethod("c", "a", "(Ld;)V").kind());
		assertEquals(Resolution.Kind.MISSING, index("1.1.0").resolveField("c", "zz", "I").kind());
	}

	@Test
	void classesAndAccess() {
		ApkIndex index = index("1.0.0");
		ClassInfo player = index.cls("a").orElseThrow();
		assertEquals("java/lang/Object", player.superName());
		assertTrue(Modifier.isPrivate(player.methods().get("b()I").access()));
		assertTrue(player.fields().containsKey("a:Lb;"));
		assertTrue(index.cls("com/example/KeptName").isPresent());
		assertTrue(index.cls("f").isEmpty());
	}

	@Test
	void dexMethodGivesTheBody() {
		ApkIndex index = index("1.0.0");
		assertNotNull(index.dexMethod("a", "a", "(Lb;)V").orElseThrow().getImplementation());
		assertTrue(index.dexMethod("a", "a", "(I)V").isEmpty());
		assertTrue(index.dexMethod("zz", "a", "(Lb;)V").isEmpty());
	}
}
