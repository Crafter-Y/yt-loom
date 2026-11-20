package ytloom.build.mappings;

import org.junit.jupiter.api.Test;
import ytloom.build.testing.World;
import ytloom.testing.FixtureWorld;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class VersionMappingsTest {
	private static VersionMappings load(String version) {
		FixtureWorld w = World.get();
		return VersionMappings.load(version, w.namedV2(), w.snapshots().get(version));
	}

	@Test
	void classesPerVersion() {
		assertEquals("a", load("1.0.0").toOfficialClass("com/example/Player"));
		assertEquals("c", load("1.1.0").toOfficialClass("com/example/Player"));
		assertEquals("com/example/Player", load("1.1.0").toNamedClass("c"));
		assertEquals("1.1.0", load("1.1.0").version());
	}

	@Test
	void methodsPerVersion() {
		assertEquals("play", load("1.0.0").namedMethodName("a", "a", "(Lb;)V"));
		assertEquals("play", load("1.1.0").namedMethodName("c", "b", "(Ld;)V"));
		assertEquals("(Lcom/example/Video;)V", load("1.1.0").namedDesc("(Ld;)V"));
	}

	@Test
	void unmappedStaysUnchanged() {
		VersionMappings m = load("1.0.0");
		assertEquals("com/example/KeptName", m.toOfficialClass("com/example/KeptName"));
		assertFalse(m.knowsNamedClass("com/example/KeptName"));
		assertTrue(m.knowsNamedClass("com/example/Player"));
	}

	@Test
	void intermediaryIdsFillMissingNames() {
		assertEquals(Optional.empty(), load("1.0.0").officialClassByIntermediary("class_9"));
		VersionMappings m = load("1.1.0");
		assertEquals(Optional.of("f"), m.officialClassByIntermediary("class_9"));
		assertEquals("class_9", m.toNamedClass("f"));
		assertEquals("f", m.toOfficialClass("class_9"));
		assertEquals("method_11", m.namedMethodName("f", "a", "()V"));
	}
}
