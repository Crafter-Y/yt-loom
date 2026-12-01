package ytloom.testing;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class FixtureWorld {
	public static final String COMPILE_VERSION = "1.0.0";
	private static final List<String> VERSIONS = List.of("1.0.0", "1.1.0");

	private static final String[][] CLASSES = {
			{"class_1", "com/example/Player", "a", "c"},
			{"class_2", "com/example/Video", "b", "d"},
			{"class_3", "com/example/Gone", "e", null},
			{"class_4", "com/example/Listener", "g", "h"},
			{"class_9", null, null, "f"},
			{"class_5", "com/example/Clip", "i", "i"},
	};

	private static final String[][] METHODS = {
			{"class_1", "method_1", "play", "(Lclass_2;)V", "a", "b"},
			{"class_1", "method_2", "secret", "()I", "b", "c"},
			{"class_1", "method_3", "create", "()Lclass_1;", "c", "d"},
			{"class_1", "method_4", "volume", "()I", "d", "e"},
			{"class_1", "method_5", "seek", "(JD)V", "e", "f"},
			{"class_1", "method_6", "nop", "()V", "f", "g"},
			{"class_1", "method_7", "legacy", "()V", "g", null},
			{"class_1", "method_8", "load", "(I)V", "h", "h"},
			{"class_1", "method_9", "load", "(Ljava/lang/String;)V", "i", "i"},
			{"class_1", "method_14", "flag", "(JZ)Z", "j", "j"},
			{"class_1", "method_15", "render", "(Lclass_2;)V", "k", "k"},
			{"class_2", "method_10", "isAd", "()Z", "a", "a"},
			{"class_2", "method_16", "title", "()Ljava/lang/String;", "b", "b"},
			{"class_3", "method_12", "run", "()V", "a", null},
			{"class_9", "method_11", null, "()V", null, "a"},
			{"class_4", "method_13", "onEvent", "(Lclass_2;)V", "a", "b"},
	};

	private static final String[][] FIELDS = {
			{"class_1", "field_1", "lastPlayed", "Lclass_2;", "a", "a"},
			{"class_1", "field_2", "shown", "Z", "b", "b"},
			{"class_1", "field_3", "lastLoaded", "I", "c", "c"},
			{"class_1", "field_4", "level", "I", "d", "d"},
	};

	private static final String DRAWABLE = "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\""
			+ " android:width=\"24dp\" android:height=\"24dp\" android:viewportWidth=\"24\" android:viewportHeight=\"24\">"
			+ "<path android:fillColor=\"#FF000000\" android:pathData=\"M0,0h24v24h-24z\"/></vector>\n";

	private final Path dir;
	private final Path androidJar = findAndroidJar();
	private final Map<String, Path> apks = new LinkedHashMap<>();
	private final Map<String, String> apkMd5 = new LinkedHashMap<>();
	private final Map<String, Path> snapshots = new LinkedHashMap<>();

	private FixtureWorld(Path dir) {
		this.dir = dir;
	}

	public static FixtureWorld create(Path dir) {
		FixtureWorld world = new FixtureWorld(dir.toAbsolutePath());
		try {
			world.generate();
		} catch (IOException e) {
			throw new UncheckedIOException("Could not create the fixture world in " + dir, e);
		}
		return world;
	}

	private void generate() throws IOException {
		Files.createDirectories(dir);
		writeJar(namedJar(), InMemoryCompiler.compile(FixtureSources.NAMED, List.of()));
		Files.writeString(namedV2(), namedV2Text());
		Map<String, Map<String, String>> sources = Map.of(
				"1.0.0", FixtureSources.OFFICIAL_1_0_0,
				"1.1.0", FixtureSources.OFFICIAL_1_1_0);
		for (String version : VERSIONS) {
			Path out = dir.resolve("youtube-" + version + ".apk");
			Map<String, byte[]> classes = InMemoryCompiler.compile(sources.get(version), List.of());
			Path apk = androidJar == null ? FixtureApk.create(out, classes)
					: FixtureApk.createWithResources(out, classes, resources(version), androidJar, aapt2(androidJar));
			apks.put(version, apk);
			apkMd5.put(version, md5(apk));
			Path snapshot = dir.resolve("intermediary-" + version + ".tiny");
			Files.writeString(snapshot, snapshotText(column(version)));
			snapshots.put(version, snapshot);
		}
	}

	private static Map<String, String> resources(String version) {
		String strings = "<resources>\n\t<string name=\"app_name\">Fixture</string>\n\t<string name=\"greeting\">Hello</string>\n"
				+ (version.equals("1.1.0") ? "\t<string name=\"only_new\">New</string>\n" : "") + "</resources>\n";
		return Map.of("res/values/strings.xml", strings, "res/drawable/existing.xml", DRAWABLE);
	}

	public Path androidJar() {
		return androidJar;
	}

	public Path platformJar() {
		return androidJar != null ? androidJar : FixturePlatform.jar(dir);
	}

	private static Path findAndroidJar() {
		for (String variable : List.of("ANDROID_HOME", "ANDROID_SDK_ROOT")) {
			String sdk = System.getenv(variable);
			if (sdk == null || sdk.isBlank()) continue;
			Path jar = Path.of(sdk, "platforms", "android-35", "android.jar");
			if (Files.isRegularFile(jar) && aapt2(jar) != null) return jar;
		}
		return null;
	}

	private static Path aapt2(Path androidJar) {
		Path buildTools = androidJar.getParent().getParent().getParent().resolve("build-tools");
		if (!Files.isDirectory(buildTools)) return null;
		try (Stream<Path> dirs = Files.list(buildTools)) {
			return dirs.sorted(Comparator.reverseOrder())
					.flatMap(d -> Stream.of(d.resolve("aapt2.exe"), d.resolve("aapt2")))
					.filter(Files::isRegularFile)
					.findFirst().orElse(null);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public Path namedJar() {
		return dir.resolve("youtube-1.0.0-named.jar");
	}

	public Path namedV2() {
		return dir.resolve("named-v2.tiny");
	}

	public Map<String, Path> snapshots() {
		return snapshots;
	}

	public Map<String, Path> apks() {
		return apks;
	}

	public Map<String, String> apkMd5() {
		return apkMd5;
	}

	public List<String> versions() {
		return VERSIONS;
	}

	public Path writeRelease(Path out, String mappingsBuild) {
		Map<String, String> tiny = new LinkedHashMap<>();
		for (String version : VERSIONS) {
			tiny.put("named-" + version, namedV2Text());
			tiny.put("intermediary-" + version, snapshotText(column(version)));
		}
		return ReleaseAssets.write(out, mappingsBuild, apkMd5, tiny);
	}

	private static int column(String version) {
		return version.equals("1.0.0") ? 2 : 3;
	}

	private static String officialClass(String intermediary, int column) {
		for (String[] row : CLASSES) {
			if (row[0].equals(intermediary)) return row[column];
		}
		return intermediary;
	}

	private static String namedClass(String intermediary) {
		for (String[] row : CLASSES) {
			if (row[0].equals(intermediary)) return row[1] != null ? row[1] : row[0];
		}
		return intermediary;
	}

	private static final Pattern CLASS_REF = Pattern.compile("L([^;]+);");

	private static String mapDesc(String desc, Function<String, String> classes) {
		Matcher m = CLASS_REF.matcher(desc);
		StringBuilder out = new StringBuilder();
		while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement("L" + classes.apply(m.group(1)) + ";"));
		m.appendTail(out);
		return out.toString();
	}

	private static String namedV2Text() {
		StringBuilder out = new StringBuilder("tiny\t2\t0\tintermediary\tnamed\n");
		for (String[] cls : CLASSES) {
			if (cls[1] == null) continue;
			out.append("c\t").append(cls[0]).append('\t').append(cls[1]).append('\n');
			for (String[] m : METHODS) {
				if (m[0].equals(cls[0]) && m[2] != null) {
					out.append("\tm\t").append(m[3]).append('\t').append(m[1]).append('\t').append(m[2]).append('\n');
				}
			}
			for (String[] f : FIELDS) {
				if (f[0].equals(cls[0]) && f[2] != null) {
					out.append("\tf\t").append(f[3]).append('\t').append(f[1]).append('\t').append(f[2]).append('\n');
				}
			}
		}
		return out.toString();
	}

	private static String snapshotText(int col) {
		StringBuilder out = new StringBuilder("v1\tofficial\tintermediary\n");
		for (String[] cls : CLASSES) {
			if (cls[col] != null) out.append("CLASS\t").append(cls[col]).append('\t').append(cls[0]).append('\n');
		}
		for (String[] m : METHODS) {
			String owner = officialClass(m[0], col);
			if (owner == null || m[col + 2] == null) continue;
			out.append("METHOD\t").append(owner).append('\t').append(mapDesc(m[3], c -> officialClass(c, col))).append('\t')
					.append(m[col + 2]).append('\t').append(m[1]).append('\n');
		}
		for (String[] f : FIELDS) {
			String owner = officialClass(f[0], col);
			if (owner == null || f[col + 2] == null) continue;
			out.append("FIELD\t").append(owner).append('\t').append(mapDesc(f[3], c -> officialClass(c, col))).append('\t')
					.append(f[col + 2]).append('\t').append(f[1]).append('\n');
		}
		return out.toString();
	}

	private static void writeJar(Path jar, Map<String, byte[]> classes) throws IOException {
		try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
			for (Map.Entry<String, byte[]> e : classes.entrySet()) {
				out.putNextEntry(new JarEntry(e.getKey() + ".class"));
				out.write(e.getValue());
				out.closeEntry();
			}
		}
	}

	private static String md5(Path file) throws IOException {
		try (InputStream in = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("MD5"))) {
			in.transferTo(OutputStream.nullOutputStream());
			return HexFormat.of().formatHex(((DigestInputStream) in).getMessageDigest().digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
