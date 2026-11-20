package ytloom.runtime.res;

import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** A temp folder standing in for the decoded APK. Parses XML without namespace awareness, as ReVanced does. */
final class FakeResourceAdapter implements ResourceAdapter {
	static final String LAYOUT = "<FrameLayout xmlns:android=\"http://schemas.android.com/apk/res/android\""
			+ " android:id=\"@+id/player\" android:layout_height=\"100dp\">"
			+ "<TextView android:id=\"@+id/title\"/></FrameLayout>";

	final Path root;

	FakeResourceAdapter(Path root) {
		this.root = root;
	}

	/** A decoded YouTube with {@code string/app_name}, {@code string/greeting}, {@code drawable/existing} and a layout. */
	static FakeResourceAdapter youtube(Path root) throws IOException {
		FakeResourceAdapter a = new FakeResourceAdapter(root);
		a.write("res/values/strings.xml", "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n"
				+ "<string name=\"app_name\">YouTube</string>\n<string name=\"greeting\">Hello</string>\n</resources>\n");
		a.write("res/values-de/strings.xml", "<resources><string name=\"greeting\">Hallo</string></resources>");
		a.write("res/drawable/existing.xml", "<vector/>");
		a.write("res/layout/main.xml", LAYOUT);
		return a;
	}

	void write(String path, String text) throws IOException {
		Path file = root.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	String read(String path) throws IOException {
		return Files.readString(root.resolve(path));
	}

	/** Every file and its content, to compare before and after. */
	Map<String, String> snapshot() throws IOException {
		Map<String, String> files = new TreeMap<>();
		try (Stream<Path> walk = Files.walk(root)) {
			for (Path p : walk.filter(Files::isRegularFile).sorted(Comparator.naturalOrder()).toList()) {
				files.put(root.relativize(p).toString().replace('\\', '/'), Files.readString(p));
			}
		}
		return files;
	}

	@Override
	public File file(String path) {
		return root.resolve(path).toFile();
	}

	@Override
	public Document openXml(String path) {
		try {
			return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file(path));
		} catch (Exception e) {
			throw new IllegalStateException("Could not parse " + path, e);
		}
	}

	@Override
	public void saveXml(String path, Document doc) {
		try {
			TransformerFactory.newInstance().newTransformer().transform(new DOMSource(doc), new StreamResult(file(path)));
		} catch (Exception e) {
			throw new IllegalStateException("Could not write " + path, e);
		}
	}

	@Override
	public void delete(String path) {
		try {
			Files.delete(root.resolve(path));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
