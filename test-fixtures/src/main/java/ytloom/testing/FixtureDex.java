package ytloom.testing;

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/** Compiles one Java class with D8 and returns its dex methods by name (names must be unique). */
public final class FixtureDex {
	private FixtureDex() {
	}

	public static Map<String, Method> methods(String className, String source) {
		try {
			Path dir = Files.createDirectories(Path.of("build/fixture-dex"));
			Path apk = FixtureApk.create(Files.createTempFile(dir, "dex", ".apk"),
					InMemoryCompiler.compile(Map.of(className, source), List.of()));
			byte[] dex;
			try (ZipFile zip = new ZipFile(apk.toFile())) {
				dex = zip.getInputStream(zip.getEntry("classes.dex")).readAllBytes();
			}
			String type = "L" + className.replace('.', '/') + ";";
			Map<String, Method> methods = new HashMap<>();
			for (ClassDef cls : new DexBackedDexFile(Opcodes.getDefault(), dex).getClasses()) {
				if (!cls.getType().equals(type)) continue;
				for (Method m : cls.getMethods()) methods.put(m.getName(), m);
			}
			return methods;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
