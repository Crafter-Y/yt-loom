package ytloom.testing;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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

/**
 * A two-version YouTube stand-in for tests: APKs of "1.0.0" (the compile version) and "1.1.0", the named jar of
 * 1.0.0, and mappings in yt-re's formats, written by {@link #create} into the given folder.
 *
 * <pre>
 * Named (1.0.0)                 Intermediary  1.0.0  1.1.0
 * com/example/Player            class_1       a      c
 *   play(Lcom/example/Video;)V  method_1      a      b
 *   secret()I (private)         method_2      b      c
 *   create()Player (static)     method_3      c      d
 *   volume()I                   method_4      d      e
 *   seek(JD)V                   method_5      e      f
 *   nop()V                      method_6      f      g
 *   legacy()V                   method_7      g      -
 *   load(I)V, load(String)V     method_8/9    h/i    h/i
 *   flag(JZ)Z (static)          method_14     j      j
 *   render(Video)V              method_15     k      k   (1.1.0 calls isAd() once more)
 *   lastPlayed (static Video)   field_1       a      a
 *   shown (static boolean)      field_2       b      b
 *   lastLoaded (static int)     field_3       c      c   (load(I) stores its id)
 *   level (int)                 field_4       d      d   (final in the APKs, as the publicizer strips it)
 * com/example/Video             class_2       b      d
 *   isAd()Z                     method_10     a      a
 *   title()String (final)       method_16     b      b
 * com/example/Clip extends Video class_5     i      i   (implements Listener; its onEvent has no own mapping)
 * com/example/Gone              class_3       e      -
 *   run()V                      method_12     a      -
 * (no name: class_9)            class_9       -      f
 *   (no name: method_11) ()V    method_11     -      a
 * com/example/Listener (iface)  class_4       g      h
 *   onEvent(Video)V             method_13     a      b
 * com/example/KeptName          (unmapped, same in both)
 * </pre>
 *
 * With an Android SDK (ANDROID_HOME or ANDROID_SDK_ROOT, platform 35 and build tools), both APKs also have a resource
 * table: {@code string/app_name}, {@code string/greeting}, {@code drawable/existing}, and in 1.1.0 {@code string/only_new}.
 */
public final class FixtureWorld {
	public static final String COMPILE_VERSION = "1.0.0";
	private static final List<String> VERSIONS = List.of("1.0.0", "1.1.0");

	/** intermediary, named (null = none), official 1.0.0, official 1.1.0 (null = absent). */
	private static final String[][] CLASSES = {
			{"class_1", "com/example/Player", "a", "c"},
			{"class_2", "com/example/Video", "b", "d"},
			{"class_3", "com/example/Gone", "e", null},
			{"class_4", "com/example/Listener", "g", "h"},
			{"class_9", null, null, "f"},
			{"class_5", "com/example/Clip", "i", "i"},
	};

	/** owner intermediary, intermediary, named, intermediary desc, official 1.0.0, official 1.1.0. */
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

	/** {@code platforms/android-35/android.jar} of the local SDK, or null without an SDK that also has build tools. */
	public Path androidJar() {
		return androidJar;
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

	/** {@code aapt2} of the highest numbered build tools; previews and their order do not matter for fixtures. */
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

	/** Publicized named jar of 1.0.0; its classes run on the JVM. */
	public Path namedJar() {
		return dir.resolve("youtube-1.0.0-named.jar");
	}

	/** Tiny v2, namespaces {@code intermediary named}, as yt-re's {@code -v2.tiny}. */
	public Path namedV2() {
		return dir.resolve("named-v2.tiny");
	}

	/** Tiny v1 snapshots ({@code v1 official intermediary}) by version. */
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

	/** Writes part 1's release layout (metadata JSON plus assets) into {@code out}, for {@code ytLoom.mappingsSource}. */
	public Path writeRelease(Path out, String mappingsBuild) {
		try {
			Files.createDirectories(out);
			for (String version : VERSIONS) {
				Files.copy(snapshots.get(version), out.resolve("intermediary-" + version + ".tiny"),
						StandardCopyOption.REPLACE_EXISTING);
			}
			Files.writeString(out.resolve("yt-mappings-" + mappingsBuild + "-v2.tiny"), namedV2Text());
			Files.writeString(out.resolve("yt-mappings-" + mappingsBuild + "-mergedv2.tiny"), mergedV2Text());
			StringBuilder json = new StringBuilder("{\n  \"schemaVersion\": 1,\n  \"mappings\": \"" + mappingsBuild
					+ "\",\n  \"compileVersion\": \"" + COMPILE_VERSION + "\",\n  \"package\": \"com.google.android.youtube\",\n"
					+ "  \"versions\": {\n");
			for (int i = 0; i < VERSIONS.size(); i++) {
				String version = VERSIONS.get(i);
				json.append("    \"").append(version).append("\": { \"apkMd5\": \"").append(apkMd5.get(version))
						.append("\" }").append(i + 1 < VERSIONS.size() ? ",\n" : "\n");
			}
			json.append("  }\n}\n");
			Files.writeString(out.resolve("yt-mappings-" + mappingsBuild + ".json"), json);
			return out;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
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

	private static String mergedV2Text() {
		int col = column(COMPILE_VERSION);
		StringBuilder out = new StringBuilder("tiny\t2\t0\tofficial\tintermediary\tnamed\n");
		for (String[] cls : CLASSES) {
			if (cls[col] == null) continue;
			out.append("c\t").append(cls[col]).append('\t').append(cls[0]).append('\t').append(namedClass(cls[0])).append('\n');
			for (String[] m : METHODS) {
				if (!m[0].equals(cls[0]) || m[col + 2] == null) continue;
				out.append("\tm\t").append(mapDesc(m[3], c -> officialClass(c, col))).append('\t').append(m[col + 2])
						.append('\t').append(m[1]).append('\t').append(m[2] != null ? m[2] : m[1]).append('\n');
			}
			for (String[] f : FIELDS) {
				if (!f[0].equals(cls[0]) || f[col + 2] == null) continue;
				out.append("\tf\t").append(mapDesc(f[3], c -> officialClass(c, col))).append('\t').append(f[col + 2])
						.append('\t').append(f[1]).append('\t').append(f[2] != null ? f[2] : f[1]).append('\n');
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
