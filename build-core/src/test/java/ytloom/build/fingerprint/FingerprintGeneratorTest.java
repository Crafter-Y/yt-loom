package ytloom.build.fingerprint;

import org.junit.jupiter.api.Test;
import ytloom.build.LoomBuildException;
import ytloom.build.apk.ApkIndex;
import ytloom.build.testing.World;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

class FingerprintGeneratorTest {
	static ApkIndex apk(String v) {
		return ApkIndex.read(World.get().apks().get(v));
	}

	@Test
	void fingerprintsDistinct() {
		Map<String, ApkIndex> byVersion = new TreeMap<>(Map.of("1.0.0", apk("1.0.0"), "1.1.0", apk("1.1.0")));
		Map<String, List<String>> fingerprints = FingerprintGenerator.generate(byVersion);
		assertEquals(3, fingerprints.get("1.0.0").size());
		assertEquals(List.copyOf(new TreeSet<>(fingerprints.get("1.0.0"))), fingerprints.get("1.0.0"), "sorted");
		for (String sig : fingerprints.get("1.1.0")) {
			assertFalse(FingerprintGenerator.signatures(byVersion.get("1.0.0")).contains(sig), sig);
			assertTrue(FingerprintGenerator.signatures(byVersion.get("1.1.0")).contains(sig), sig);
		}
		assertTrue(fingerprints.get("1.0.0").get(0).startsWith("La;->"), fingerprints.toString());
	}

	@Test
	void oneVersionTakesSmallest() {
		List<String> only = FingerprintGenerator.generate(Map.of("1.0.0", apk("1.0.0"))).get("1.0.0");
		assertEquals(FingerprintGenerator.signatures(apk("1.0.0")).stream().sorted().limit(3).toList(), only);
	}

	@Test
	void indistinguishableVersionsFail() {
		ApkIndex same = apk("1.0.0");
		LoomBuildException e = assertThrows(LoomBuildException.class,
				() -> FingerprintGenerator.generate(new TreeMap<>(Map.of("1.0.0", same, "1.1.0", same))));
		assertTrue(e.getMessage().contains("versions 1.0.0 and 1.1.0 cannot be told apart"), e.getMessage());
	}
}
