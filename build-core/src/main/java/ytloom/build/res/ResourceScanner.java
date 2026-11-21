package ytloom.build.res;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import ytloom.build.Problems;
import ytloom.build.res.ProjectResources.Resource;
import ytloom.runtime.res.ResourceTypes;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Reads a project's {@code src/main/res} in the standard Android layout. */
public final class ResourceScanner {
	private static final Set<String> TYPES = Set.of("anim", "animator", "color", "drawable", "font", "interpolator",
			"layout", "menu", "mipmap", "raw", "transition", "values", "xml");
	private static final Set<String> SYSTEM_FILES = Set.of("thumbs.db", "desktop.ini");
	/** aapt2 needs lowercase file names; value names may use capitals and dots ({@code Theme.Loom}, {@code loomColor}). */
	private static final Pattern FILE_NAME = Pattern.compile("[a-z0-9_]+");
	private static final Pattern VALUE_NAME = Pattern.compile("[A-Za-z0-9_.]+");

	private ResourceScanner() {
	}

	/**
	 * @return the resources, empty if {@code resDir} does not exist
	 * @throws ytloom.build.LoomBuildException listing every unknown directory, malformed values file and invalid name
	 */
	public static ProjectResources scan(Path resDir) {
		List<Resource> files = new ArrayList<>();
		List<Resource> values = new ArrayList<>();
		if (!Files.isDirectory(resDir)) return new ProjectResources(files, values);
		Problems problems = new Problems();
		for (Path entry : sorted(resDir)) {
			String dir = entry.getFileName().toString();
			if (!Files.isDirectory(entry)) {
				problems.add("res/" + dir + ": files must be inside a resource directory such as res/drawable/");
				continue;
			}
			String type = dir.split("-", 2)[0];
			if (!TYPES.contains(type)) {
				problems.add("res/" + dir + ": unknown resource directory type '" + type + "', expected one of "
						+ String.join(", ", TYPES.stream().sorted().toList()));
				continue;
			}
			for (Path file : sorted(entry)) {
				String path = "res/" + dir + "/" + file.getFileName();
				if (Files.isDirectory(file)) {
					problems.add(path + ": resource directories cannot contain directories");
				} else if (type.equals("values")) {
					readValues(file, path, values, problems);
				} else {
					String name = ResourceTypes.fileName(path);
					checkName(path, name, FILE_NAME, "a-z, 0-9 and _", problems);
					files.add(new Resource(type, name, path));
				}
			}
		}
		problems.throwIfAny();
		return new ProjectResources(files, values);
	}

	private static void readValues(Path file, String path, List<Resource> values, Problems problems) {
		Document doc;
		try {
			doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file.toFile());
		} catch (SAXException e) {
			problems.add(path + ": not valid XML: " + e.getMessage());
			return;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (ParserConfigurationException e) {
			throw new IllegalStateException(e);
		}
		Element root = doc.getDocumentElement();
		if (!root.getTagName().equals("resources")) {
			problems.add(path + ": the root element must be <resources>, not <" + root.getTagName() + ">");
			return;
		}
		for (Node node = root.getFirstChild(); node != null; node = node.getNextSibling()) {
			if (!(node instanceof Element)) continue;
			Element element = (Element) node;
			String tag = element.getTagName();
			if (!ResourceTypes.declaresResource(tag)) continue;
			String name = element.getAttribute("name");
			checkName(path, name, VALUE_NAME, "letters, digits, _ and .", problems);
			values.add(new Resource(ResourceTypes.valueType(tag, element.getAttribute("type")), name, path));
		}
	}

	private static void checkName(String path, String name, Pattern pattern, String allowed, Problems problems) {
		if (!pattern.matcher(name).matches()) {
			problems.add(path + ": invalid resource name '" + name + "', use only " + allowed);
		}
	}

	/** Entries of {@code dir}, without hidden files and the files Windows Explorer leaves behind. */
	private static List<Path> sorted(Path dir) {
		try (Stream<Path> entries = Files.list(dir)) {
			return entries.filter(p -> !isSystemFile(p.getFileName().toString())).sorted().toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static boolean isSystemFile(String name) {
		return name.startsWith(".") || SYSTEM_FILES.contains(name.toLowerCase(Locale.ROOT));
	}
}
