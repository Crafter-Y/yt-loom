package ytloom.gradle.mappings;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MappingsBuildTest {
	@Test
	void parsesVersionAndBuildNumber() {
		MappingsBuild build = MappingsBuild.parse("20.21.37+build.12");
		assertEquals("20.21.37", build.version());
		assertEquals("12", build.build());
		assertEquals("20.21.37+build.12", build.toString());
	}

	@Test
	void localBuildOfACheckout() {
		assertEquals("local", MappingsBuild.parse("20.21.37+build.local").build());
	}

	@Test
	void rejectsMissingBuild() {
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> MappingsBuild.parse("20.21.37"));
		assertTrue(e.getMessage().contains("20.21.37"), e.getMessage());
	}
}
