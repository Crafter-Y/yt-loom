package ytloom.build.fingerprint;

import org.junit.jupiter.api.Test;
import ytloom.build.LoomBuildException;
import ytloom.build.apk.ApkIndex;
import ytloom.build.testing.World;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class FingerprintGeneratorTest {
	static ApkIndex apk(String v) {
		return ApkIndex.read(World.get().apks().get(v));
	}

	@Test
	void fingerprintMatchesOnlyItsVersion() {
		Map<String, ApkIndex> byVersion = new TreeMap<>(Map.of("1.0.0", apk("1.0.0"), "1.1.0", apk("1.1.0")));
		Map<String, List<String>> fingerprints = FingerprintGenerator.generate(byVersion);

		for (String[] pair : new String[][]{{"1.0.0", "1.1.0"}, {"1.1.0", "1.0.0"}}) {
			List<String> fingerprint = fingerprints.get(pair[0]);
			assertFalse(fingerprint.isEmpty(), pair[0]);
			Set<String> own = FingerprintGenerator.signatures(byVersion.get(pair[0]));
			Set<String> other = FingerprintGenerator.signatures(byVersion.get(pair[1]));
			for (String sig : fingerprint) {
				assertTrue(own.contains(sig), sig);
				assertFalse(other.contains(sig), sig);
			}
		}
	}

	@Test
	void singleVersionGetsFingerprint() {
		List<String> only = FingerprintGenerator.generate(Map.of("1.0.0", apk("1.0.0"))).get("1.0.0");

		assertFalse(only.isEmpty());
		assertTrue(FingerprintGenerator.signatures(apk("1.0.0")).containsAll(only), only.toString());
	}

	@Test
	void indistinguishableVersionsFail() {
		ApkIndex same = apk("1.0.0");
		LoomBuildException e = assertThrows(LoomBuildException.class,
				() -> FingerprintGenerator.generate(new TreeMap<>(Map.of("1.0.0", same, "1.1.0", same))));
		assertTrue(e.getMessage().contains("versions 1.0.0 and 1.1.0 cannot be told apart"), e.getMessage());
	}
}
