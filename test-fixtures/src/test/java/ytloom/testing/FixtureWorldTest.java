package ytloom.testing;

import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class FixtureWorldTest {
	private static final FixtureWorld WORLD = FixtureWorld.create(Path.of("build/fixture-world-test"));

	private static Optional<ClassDef> cls(String version, String type) throws Exception {
		DexFile dex = DexFileFactory.loadDexFile(WORLD.apks().get(version).toFile(), Opcodes.getDefault());
		return dex.getClasses().stream().filter(c -> c.getType().equals(type)).map(c -> (ClassDef) c).findFirst();
	}

	private static boolean hasMethod(ClassDef cls, String name, String desc) {
		for (Method m : cls.getMethods()) {
			String d = "(" + String.join("", m.getParameterTypes()) + ")" + m.getReturnType();
			if (m.getName().equals(name) && d.equals(desc)) return true;
		}
		return false;
	}

	@Test
	void apksAndNamedJarFollowTheTable() throws Exception {
		assertEquals(List.of("1.0.0", "1.1.0"), WORLD.versions());
		assertTrue(hasMethod(cls("1.0.0", "La;").orElseThrow(), "a", "(Lb;)V"));
		assertTrue(hasMethod(cls("1.1.0", "Lc;").orElseThrow(), "b", "(Ld;)V"));
		assertTrue(cls("1.0.0", "Lcom/example/KeptName;").isPresent());
		assertTrue(cls("1.1.0", "Lcom/example/KeptName;").isPresent());
		assertTrue(cls("1.1.0", "Lf;").isPresent());
		assertFalse(cls("1.0.0", "Lf;").isPresent());
		try (ZipFile jar = new ZipFile(WORLD.namedJar().toFile())) {
			assertNotNull(jar.getEntry("com/example/Player.class"));
		}
		assertEquals(32, WORLD.apkMd5().get("1.0.0").length());
	}
}
