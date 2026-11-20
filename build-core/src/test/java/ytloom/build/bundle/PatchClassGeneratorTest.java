package ytloom.build.bundle;

import app.revanced.patcher.patch.Patch;
import org.junit.jupiter.api.Test;
import ytloom.build.ext.ProjectPrefix;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.PatchEntry;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class PatchClassGeneratorTest {
	static final ProjectPrefix X = new ProjectPrefix("x", "ytloom/p/x");

	static Catalog catalog() {
		return new Catalog("x", "x", List.of("1.0.0"), List.of(
				new PatchEntry("a.HideAds", "Hide ads", "", List.of("shared-0"), List.of("1.0.0"), List.of()),
				new PatchEntry("b.HideAds", "Hide ads!", "", List.of("shared-0"), List.of("1.0.0"), List.of()),
				new PatchEntry("c.Digits", "3 dots", "", List.of(), List.of("1.0.0"), List.of()),
				new PatchEntry("shared-0", null, "", List.of(), List.of("1.0.0"), List.of())), false);
	}

	@Test
	void fieldsPerNamedPatch() throws Exception {
		byte[] bytes = PatchClassGenerator.generate(X, catalog(), BackendSpec.REVANCED);
		Class<?> cls = new ClassLoader(getClass().getClassLoader()) {
			Class<?> define() {
				return defineClass("ytloom.p.x.LoomPatches", bytes, 0, bytes.length);
			}
		}.define();

		Map<String, String> ids = new TreeMap<>();
		for (Field f : cls.getDeclaredFields()) {
			assertTrue(Modifier.isPublic(f.getModifiers()) && Modifier.isStatic(f.getModifiers()) && Modifier.isFinal(f.getModifiers()), f.getName());
			assertEquals(Patch.class, f.getType());
			Patch patch = (Patch) f.get(null);
			assertEquals("x", patch.prefixId);
			ids.put(f.getName(), patch.patchId);
		}
		assertEquals(Map.of("hideAds", "a.HideAds", "hideAds_2", "b.HideAds", "_3Dots", "c.Digits"), ids);
		assertTrue(Arrays.stream(cls.getDeclaredFields()).noneMatch(f -> f.getName().contains("shared")));
	}

	@Test
	void fieldNames() {
		assertEquals("hideAds", PatchClassGenerator.fieldName("Hide ads"));
		assertEquals("hideAdsInShorts", PatchClassGenerator.fieldName("hide-ads in Shorts"));
		assertEquals("_3Dots", PatchClassGenerator.fieldName("3 dots"));
		assertEquals("patch", PatchClassGenerator.fieldName("!!!"));
	}
}
