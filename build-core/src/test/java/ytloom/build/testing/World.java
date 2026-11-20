package ytloom.build.testing;

import ytloom.testing.FixtureWorld;

import java.nio.file.Path;

/** The fixture world, generated once per test JVM. */
public final class World {
	private static FixtureWorld world;

	private World() {
	}

	public static synchronized FixtureWorld get() {
		if (world == null) world = FixtureWorld.create(Path.of("build/fixture-world"));
		return world;
	}
}
