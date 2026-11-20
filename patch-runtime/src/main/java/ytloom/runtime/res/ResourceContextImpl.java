package ytloom.runtime.res;

import ytloom.api.res.ResourceContext;
import ytloom.api.res.Strings;
import ytloom.api.res.XmlFile;
import ytloom.runtime.LoomPatchException;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One transform's view of the decoded APK. XML files it opens are parsed here and written by {@link #saveAll} only
 * after {@code apply} returns, so a failing transform changes no XML file.
 */
final class ResourceContextImpl implements ResourceContext {
	private final ResourceAdapter adapter;
	private final String version;
	private final Map<String, XmlFileImpl> opened = new LinkedHashMap<>();
	private final Map<String, StringsImpl> strings = new LinkedHashMap<>();

	ResourceContextImpl(ResourceAdapter adapter, String version) {
		this.adapter = adapter;
		this.version = version;
	}

	@Override
	public String version() {
		return version;
	}

	@Override
	public byte[] readFile(String path) {
		File file = existing(path);
		try {
			return Files.readAllBytes(file.toPath());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Override
	public void writeFile(String path, byte[] content) {
		opened.remove(path);
		write(adapter.file(path), content);
	}

	@Override
	public XmlFile xml(String path) {
		XmlFileImpl file = opened.get(path);
		if (file == null) {
			try {
				file = new XmlFileImpl(path, Xml.parse(existing(path)), version);
			} catch (IOException e) {
				throw new LoomPatchException(path + " is not valid XML in YouTube " + version + ": " + e.getMessage(), e);
			}
			opened.put(path, file);
		}
		return file;
	}

	/** Like {@link #xml}, starting from an empty {@code <resources>} if the file does not exist; written by {@link #saveAll}. */
	XmlFileImpl xmlOrCreate(String path) {
		if (!opened.containsKey(path) && !adapter.file(path).exists()) {
			try {
				opened.put(path, new XmlFileImpl(path, Xml.parse(Xml.EMPTY_RESOURCES), version));
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
		return (XmlFileImpl) xml(path);
	}

	boolean exists(String path) {
		return opened.containsKey(path) || adapter.file(path).exists();
	}

	@Override
	public Strings strings(String valuesDir) {
		String path = "res/" + valuesDir + "/strings.xml";
		return strings.computeIfAbsent(path, p -> new StringsImpl(this, p));
	}

	@Override
	public void delete(String path) {
		opened.remove(path);
		existing(path);
		adapter.delete(path);
	}

	void saveAll() {
		for (Map.Entry<String, XmlFileImpl> e : opened.entrySet()) {
			try {
				Xml.write(e.getValue().document(), adapter.file(e.getKey()));
			} catch (IOException ex) {
				throw new UncheckedIOException(ex);
			}
		}
		opened.clear();
	}

	private File existing(String path) {
		File file = adapter.file(path);
		if (!file.exists()) throw new LoomPatchException(path + " does not exist in YouTube " + version);
		return file;
	}

	static void write(File file, byte[] content) {
		try {
			File parent = file.getParentFile();
			if (parent != null) Files.createDirectories(parent.toPath());
			Files.write(file.toPath(), content);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not write " + file, e);
		}
	}
}
