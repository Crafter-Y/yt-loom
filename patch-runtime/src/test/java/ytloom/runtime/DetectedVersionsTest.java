package ytloom.runtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DetectedVersionsTest {
	@Test
	void detectedVersionIsRememberedPerPatchingRun() {
		Object one = new Object();
		Object two = new Object();
		DetectedVersions.remember(one, "1.0.0");
		DetectedVersions.remember(two, "1.1.0");
		assertEquals("1.0.0", DetectedVersions.detected(one));
		assertEquals("1.1.0", DetectedVersions.detected(two));
		assertEquals("1.1.0", DetectedVersions.lastDetected());
		assertThrows(LoomPatchException.class, () -> DetectedVersions.detected(new Object()));
	}
}
