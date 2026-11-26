package ytloom.build.dex;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** The libraries' own R8/ProGuard keep rules, with class names relocated. */
public final class LibraryRules {
	private static final String R8_DIR = "META-INF/com.android.tools/r8/";
	private static final String PROGUARD_DIR = "META-INF/proguard/";
	/** A dotted name, possibly with wildcards: {@code okhttp3.internal.**}. */
	private static final Pattern NAME = Pattern.compile("[A-Za-z_$*][\\w$*]*(?:\\.[\\w$*]+)+");

	private LibraryRules() {
	}

	public static List<String> read(List<Path> roots, Map<String, String> relocation, String libRoot) {
		List<String> rules = new ArrayList<>();
		for (Path root : roots) {
			List<String> files = ruleFiles(root, R8_DIR);
			if (files.isEmpty()) files = ruleFiles(root, PROGUARD_DIR);
			for (String text : files) {
				for (String line : text.split("\\R")) rules.add(relocate(line, relocation, libRoot));
			}
		}
		return rules;
	}

	static String relocate(String line, Map<String, String> relocation, String libRoot) {
		String code = line.contains("#") ? line.substring(0, line.indexOf('#')) : line;
		Matcher m = NAME.matcher(code);
		StringBuilder out = new StringBuilder();
		while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement(relocateName(m.group(), relocation, libRoot)));
		m.appendTail(out);
		return out.toString();
	}

	private static String relocateName(String dotted, Map<String, String> relocation, String libRoot) {
		String name = dotted.replace('.', '/');
		String longest = null;
		for (String pkg : relocation.keySet()) {
			if (name.startsWith(pkg) && (longest == null || pkg.length() > longest.length())) longest = pkg;
		}
		if (longest != null) return (relocation.get(longest) + name.substring(longest.length())).replace('/', '.');
		// "okhttp3.**" when only okhttp3/internal/ has classes
		int star = name.indexOf('*');
		if (star > 0) {
			String stem = name.substring(0, star);
			boolean covers = relocation.entrySet().stream()
					.anyMatch(e -> e.getKey().startsWith(stem) && e.getValue().equals(libRoot + e.getKey()));
			if (covers) return (libRoot + name).replace('/', '.');
		}
		return dotted;
	}

	/** The {@code .pro} files directly in {@code dir} of a folder or jar. */
	private static List<String> ruleFiles(Path root, String dir) {
		List<String> texts = new ArrayList<>();
		try {
			if (Files.isDirectory(root)) {
				Path folder = root.resolve(dir);
				if (!Files.isDirectory(folder)) return texts;
				try (Stream<Path> files = Files.list(folder)) {
					for (Path f : files.filter(p -> p.toString().endsWith(".pro")).sorted().toList()) texts.add(Files.readString(f));
				}
			} else if (Files.isRegularFile(root)) {
				try (ZipFile zip = new ZipFile(root.toFile())) {
					List<? extends ZipEntry> entries = zip.stream()
							.filter(e -> e.getName().startsWith(dir) && e.getName().endsWith(".pro") && e.getName().indexOf('/', dir.length()) < 0)
							.sorted(Comparator.comparing(ZipEntry::getName)).toList();
					for (ZipEntry e : entries) {
						try (var in = zip.getInputStream(e)) {
							texts.add(new String(in.readAllBytes(), StandardCharsets.UTF_8));
						}
					}
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read keep rules from " + root, e);
		}
		return texts;
	}
}
