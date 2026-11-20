package ytloom.runtime.res;

import ytloom.api.res.ResourceContext;
import ytloom.api.res.Strings;
import ytloom.api.res.XmlFile;
import ytloom.runtime.LoomPatchException;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/** One transform's view of the decoded APK; XML files it opens are saved by {@link #saveAll} after {@code apply}. */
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
			existing(path);
			file = new XmlFileImpl(path, adapter.openXml(path), version);
			opened.put(path, file);
		}
		return file;
	}

	/** Like {@link #xml}, creating the file as an empty {@code <resources>} first if it does not exist. */
	XmlFileImpl xmlOrCreate(String path) {
		if (!opened.containsKey(path) && !adapter.file(path).exists()) {
			write(adapter.file(path), Xml.EMPTY_RESOURCES.getBytes(StandardCharsets.UTF_8));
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
		opened.forEach((path, file) -> adapter.saveXml(path, file.document()));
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
