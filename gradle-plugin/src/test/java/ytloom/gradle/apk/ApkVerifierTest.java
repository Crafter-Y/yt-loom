package ytloom.gradle.apk;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ApkVerifierTest {
	@TempDir
	Path tmp;

	@Test
	void acceptsApkWithExpectedChecksum() throws Exception {
		Path apk = Files.write(tmp.resolve("youtube-1.0.0.apk"), new byte[]{1, 2, 3});
		assertEquals(apk, ApkVerifier.verify(tmp, "1.0.0", Md5Cache.compute(apk)));
	}

	@Test
	void wrongChecksumNamesFileAndBothSums() throws Exception {
		Path apk = Files.write(tmp.resolve("youtube-1.0.0.apk"), new byte[]{1, 2, 3});
		String expected = "0".repeat(32);
		GradleException e = assertThrows(GradleException.class, () -> ApkVerifier.verify(tmp, "1.0.0", expected));
		assertTrue(e.getMessage().contains("youtube-1.0.0.apk"), e.getMessage());
		assertTrue(e.getMessage().contains(Md5Cache.compute(apk)), e.getMessage());
		assertTrue(e.getMessage().contains(expected), e.getMessage());
	}

	@Test
	void missingApkNamesExpectedFile() {
		GradleException e = assertThrows(GradleException.class, () -> ApkVerifier.verify(tmp, "1.0.0", "0".repeat(32)));
		assertEquals("Missing youtube-1.0.0.apk in " + tmp, e.getMessage());
	}

	@Test
	void missingApkSuggestsRenamingAnApkOfThatVersion() throws Exception {
		Files.write(tmp.resolve("com.google.android.youtube_1.0.0-123_apkmirror.com.apk"), new byte[]{1});
		GradleException e = assertThrows(GradleException.class, () -> ApkVerifier.verify(tmp, "1.0.0", "0".repeat(32)));
		assertTrue(e.getMessage().contains("found com.google.android.youtube_1.0.0-123_apkmirror.com.apk, rename it to"
				+ " youtube-1.0.0.apk"), e.getMessage());
	}
}
