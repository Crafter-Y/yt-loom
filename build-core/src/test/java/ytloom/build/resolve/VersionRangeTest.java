package ytloom.build.resolve;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionRangeTest {
	@Test
	void openUpperRange() {
		VersionRange range = VersionRange.parse("20.26.46..");
		assertTrue(range.contains("20.40.45"));
		assertTrue(range.contains("20.26.46"));
		assertFalse(range.contains("20.21.37"));
	}

	@Test
	void openLowerRange() {
		VersionRange range = VersionRange.parse("..20.31.42");
		assertTrue(range.contains("20.21.37"));
		assertTrue(range.contains("20.31.42"));
		assertFalse(range.contains("20.40.45"));
	}

	@Test
	void closedRange() {
		VersionRange range = VersionRange.parse("20.26.46..20.37.48");
		assertTrue(range.contains("20.31.42"));
		assertFalse(range.contains("20.40.45"));
		assertFalse(range.contains("20.21.37"));
	}

	@Test
	void exactVersion() {
		assertTrue(VersionRange.parse("20.21.37").contains("20.21.37"));
		assertFalse(VersionRange.parse("20.21.37").contains("20.21.38"));
	}

	@Test
	void comparesPartsAsNumbers() {
		assertTrue(VersionRange.parse("..20.10.0").contains("20.9.1"));
		assertFalse(VersionRange.parse("20.10.0..").contains("20.9.1"));
	}

	@Test
	void malformedRangeIsRejected() {
		assertThrows(IllegalArgumentException.class, () -> VersionRange.parse("20.x.1.."));
		assertThrows(IllegalArgumentException.class, () -> VersionRange.parse(".."));
	}
}
