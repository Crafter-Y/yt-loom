package ytloom.runtime.res;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ytloom.api.res.ResourceContext;
import ytloom.api.res.ResourceTransformer;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** What {@code Strings.set} writes must compile with aapt2 and hold the exact text that was set. */
class StringsAapt2Test {
	static final Map<String, String> VALUES = new LinkedHashMap<>();

	static {
		VALUES.put("loom_apostrophe", "It's \"new\"");
		VALUES.put("loom_spaces", "  two  spaces ");
		VALUES.put("loom_newline", "line\nbreak");
		VALUES.put("loom_tab", "tab\there");
		VALUES.put("loom_at", "@x");
		VALUES.put("loom_question", "?x");
		VALUES.put("loom_backslash", "back\\slash");
		VALUES.put("loom_format", "%s and %d");
		VALUES.put("loom_percent", "100%");
	}

	public static class SetAll implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			VALUES.forEach((name, value) -> res.strings("values").set(name, value));
			VALUES.forEach((name, value) -> {
				if (!res.strings("values").get(name).equals(value)) throw new AssertionError(name + " reads back differently");
			});
		}
	}

	@Test
	void setValuesCompileToTheSameText(@TempDir Path tmp) throws Exception {
		Path sdk = sdk();
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));
		LoomResourceRuntimeTest.transformsOnly(tmp.resolve("data"))
				.runTransforms(app, "1.0.0", List.of(LoomResourceRuntimeTest.internal(SetAll.class)));

		Map<String, String> compiled = compile(sdk, app.root.resolve("res/values/strings.xml"), tmp.resolve("aapt2"));

		VALUES.forEach((name, value) -> assertEquals(value, compiled.get(name), name));
	}

	/** Compiles one strings.xml into an APK and reads the stored strings back with {@code aapt2 dump resources}. */
	static Map<String, String> compile(Path sdk, Path strings, Path work) throws Exception {
		Path res = Files.createDirectories(work.resolve("res/values"));
		Files.copy(strings, res.resolve("strings.xml"));
		Path manifest = work.resolve("AndroidManifest.xml");
		Files.writeString(manifest, "<manifest package=\"x.y\"/>");
		String aapt2 = aapt2(sdk).toString();
		run(aapt2, "compile", "--dir", work.resolve("res").toString(), "-o", work.resolve("c.zip").toString());
		run(aapt2, "link", "-I", sdk.resolve("platforms/android-35/android.jar").toString(), "--manifest", manifest.toString(),
				"-o", work.resolve("o.apk").toString(), work.resolve("c.zip").toString());
		String dump = run(aapt2, "dump", "resources", work.resolve("o.apk").toString());
		Map<String, String> values = new LinkedHashMap<>();
		Matcher m = Pattern.compile("string/(\\S+)\\s*\\n\\s*\\(\\) \"(.*?)\"\\n(?=\\s+(resource|type|$))", Pattern.DOTALL)
				.matcher(dump.replace("\r\n", "\n") + "\n type");
		// The dump indents the continuation lines of multi-line values.
		while (m.find()) values.put(m.group(1), m.group(2).replaceAll("\n\\s+", "\n"));
		return values;
	}

	static String run(String... command) throws Exception {
		Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
		String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		if (process.waitFor() != 0) throw new AssertionError(String.join(" ", command) + " failed:\n" + output);
		return output;
	}

	static Path sdk() {
		String home = System.getenv("ANDROID_HOME");
		assumeTrue(home != null && Files.isRegularFile(Path.of(home, "platforms/android-35/android.jar")),
				"No Android SDK with platform 35 (ANDROID_HOME)");
		return Path.of(home);
	}

	static Path aapt2(Path sdk) throws Exception {
		List<Path> found = new ArrayList<>();
		try (Stream<Path> dirs = Files.list(sdk.resolve("build-tools"))) {
			dirs.sorted(Comparator.reverseOrder()).forEach(d -> {
				for (String name : List.of("aapt2.exe", "aapt2")) {
					if (new File(d.toFile(), name).isFile()) found.add(d.resolve(name));
				}
			});
		}
		assumeTrue(!found.isEmpty(), "No build-tools with aapt2");
		return found.get(0);
	}
}
