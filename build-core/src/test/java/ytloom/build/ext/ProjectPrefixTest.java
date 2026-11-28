package ytloom.build.ext;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProjectPrefixTest {
	@Test
	void prefixComesFromGroupAndName() {
		ProjectPrefix prefix = ProjectPrefix.of("com.example", "hide-ads");

		assertEquals("com_example_hide_ads", prefix.id());
		assertEquals("ytloom/p/com_example_hide_ads", prefix.pkg());
	}

	@Test
	void mixinFieldCarriesProjectId() {
		ProjectPrefix prefix = ProjectPrefix.of("com.example", "hide-ads");

		assertEquals("$loom$com_example_hide_ads$a_b_M_Inner", FieldNames.mixinField(prefix, "a/b/M$Inner", false));
	}
}
