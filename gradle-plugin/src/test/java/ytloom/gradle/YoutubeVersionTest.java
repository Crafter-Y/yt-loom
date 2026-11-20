package ytloom.gradle;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class YoutubeVersionTest {
	@Test
	void newestComparesNumerically() {
		assertEquals("20.21.37", YoutubeVersion.newest(List.of("20.9.1", "20.21.37", "20.3.10")));
	}

	@Test
	void rejectsNonNumericVersion() {
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> YoutubeVersion.parse("20.x"));
		assertTrue(e.getMessage().contains("20.x"), e.getMessage());
	}
}
