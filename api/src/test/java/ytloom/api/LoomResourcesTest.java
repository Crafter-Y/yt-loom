package ytloom.api;

import android.content.Context;
import android.content.res.Resources;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoomResourcesTest {
	@Test
	void idIsLookedUpOnceThenCached() {
		Resources resources = new Resources(Map.of("string/loomtest_cached", 0x7f010001));
		Context context = new Context(resources, "app.test");

		assertEquals(0x7f010001, LoomResources.id(context, "string", "loomtest_cached"));
		assertEquals(0x7f010001, LoomResources.id(context, "string", "loomtest_cached"));

		assertEquals(List.of("app.test:string/loomtest_cached"), resources.lookups);
	}

	@Test
	void missingResourceThrowsNamingIt() {
		Context context = new Context(new Resources(Map.of()), "app.test");

		IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
				() -> LoomResources.id(context, "drawable", "missing"));
		assertTrue(e.getMessage().contains("drawable/missing"), e.getMessage());
	}
}
