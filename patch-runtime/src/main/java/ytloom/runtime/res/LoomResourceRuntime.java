package ytloom.runtime.res;

import org.w3c.dom.Comment;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.Text;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import ytloom.api.res.ResourceTransformer;
import ytloom.runtime.LoomPatchException;
import ytloom.runtime.data.LoomDataCodec;
import ytloom.runtime.data.OptionEntry;
import ytloom.runtime.data.PatchEntry;
import ytloom.runtime.data.ResourceIndex;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class LoomResourceRuntime {
	private static final String MARKER = " added by yt-loom bundle ";

	private final ClassLoader resources;
	private final String prefixId;
	private final String bundleName;

	public LoomResourceRuntime(ClassLoader resources, String prefixId, String bundleName) {
		this.resources = resources;
		this.prefixId = prefixId;
		this.bundleName = bundleName;
	}

	private static final class Declared {
		final String type;
		final String name;
		final String path;

		Declared(String type, String name, String path) {
			this.type = type;
			this.name = name;
			this.path = path;
		}
	}

	public void addResources(ResourceAdapter adapter, String version) {
		ResourceIndex index = index();
		List<Declared> declared = new ArrayList<>();
		for (String path : index.files()) declared.add(new Declared(fileType(path), ResourceTypes.fileName(path), path));
		List<Document> valueDocs = new ArrayList<>();
		for (String path : index.values()) {
			Document doc = bundleXml(path);
			valueDocs.add(doc);
			for (Element element : resourceElements(doc)) {
				declared.add(new Declared(ResourceTypes.valueType(element.getTagName(), element.getAttribute("type")),
						element.getAttribute("name"), path));
			}
		}
		checkNotPresent(adapter, version, declared);
		for (String path : index.files()) ResourceContextImpl.write(adapter.file(path), bundleBytes(path));
		for (int i = 0; i < index.values().size(); i++) mergeValues(adapter, index.values().get(i), valueDocs.get(i));
	}

	private void checkNotPresent(ResourceAdapter adapter, String version, List<Declared> declared) {
		Set<String> existing = existingResources(adapter);
		for (Declared d : declared) {
			if (!existing.contains(d.type + "/" + d.name)) continue;
			String other = addedBy(adapter, d.type, d.name);
			String cause = other != null ? "patch bundle " + other + " already added it."
					: "the app already has it. YouTube " + version + " does not have it, so another patch bundle or"
					+ " patch added it.";
			throw new LoomPatchException("Patch bundle " + bundleName + " cannot add resource " + d.type + "/" + d.name
					+ " (" + d.path + "): " + cause + " Resource names must be unique; start them with the project's"
					+ " resource prefix.");
		}
	}

	private void mergeValues(ResourceAdapter adapter, String path, Document values) {
		File target = adapter.file(path);
		try {
			Document doc = target.exists() ? Xml.parse(target) : Xml.parse(Xml.EMPTY_RESOURCES);
			Element root = doc.getDocumentElement();
			copyNamespaceDeclarations(values.getDocumentElement(), root);
			for (Element element : resourceElements(values)) {
				root.appendChild(doc.createComment(MARKER + bundleName + " "));
				root.appendChild(doc.importNode(element, true));
			}
			Xml.write(doc, target);
		} catch (IOException e) {
			throw new LoomPatchException("Could not merge " + path + " of bundle " + bundleName + " into the app", e);
		}
	}

	public void setOptions(List<PatchEntry> patches, Map<String, Map<String, Object>> values) {
		for (PatchEntry patch : patches) {
			Map<String, Object> patchValues = values.getOrDefault(patch.id(), Map.of());
			for (OptionEntry option : patch.options()) {
				if (option.transformOwner() == null) continue;
				Object value = patchValues.containsKey(option.key()) ? option.coerce(patchValues.get(option.key()))
						: option.defaultValue();
				try {
					Class<?> cls = Class.forName(option.transformOwner().replace('/', '.'), true, resources);
					cls.getField(option.field()).set(null, value);
				} catch (ReflectiveOperationException | LinkageError e) {
					throw new LoomPatchException("Could not set option " + option.key() + " for the resource transforms of "
							+ bundleName, e);
				}
			}
		}
	}

	public void runTransforms(ResourceAdapter adapter, String version, List<String> transformClasses) {
		for (String internalName : transformClasses) {
			String className = internalName.replace('/', '.');
			ResourceContextImpl context = new ResourceContextImpl(adapter, version);
			try {
				Class<?> cls = Class.forName(className, true, resources);
				ResourceTransformer transformer = (ResourceTransformer) cls.getConstructor().newInstance();
				transformer.apply(context);
			} catch (InvocationTargetException e) {
				throw failed(className, version, e.getCause());
			} catch (Exception | LinkageError e) {
				throw failed(className, version, e);
			}
			context.saveAll();
		}
	}

	private static LoomPatchException failed(String className, String version, Throwable cause) {
		return new LoomPatchException("Resource transform " + className + " failed for YouTube " + version + ": " + cause,
				cause);
	}

	private ResourceIndex index() {
		try (Reader reader = new InputStreamReader(open(LoomDataCodec.resourceIndexPath(prefixId)), StandardCharsets.UTF_8)) {
			return LoomDataCodec.readResourceIndex(reader);
		} catch (IOException e) {
			throw new LoomPatchException("Could not read the resource index of bundle " + bundleName, e);
		}
	}

	private Document bundleXml(String path) {
		try (InputStream in = open(LoomDataCodec.resRoot(prefixId) + path)) {
			return Xml.parse(in);
		} catch (IOException e) {
			throw new LoomPatchException("Could not read " + path + " of bundle " + bundleName, e);
		}
	}

	private byte[] bundleBytes(String path) {
		try (InputStream in = open(LoomDataCodec.resRoot(prefixId) + path)) {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buffer = new byte[8192];
			for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
			return out.toByteArray();
		} catch (IOException e) {
			throw new LoomPatchException("Could not read " + path + " of bundle " + bundleName, e);
		}
	}

	private InputStream open(String resource) throws IOException {
		InputStream in = resources.getResourceAsStream(resource);
		if (in == null) throw new IOException(resource + " is missing");
		return in;
	}

	private static String addedBy(ResourceAdapter adapter, String type, String name) {
		File[] dirs = adapter.file("res").listFiles(d -> d.isDirectory() && d.getName().split("-", 2)[0].equals("values"));
		if (dirs == null) return null;
		for (File dir : dirs) {
			File[] files = dir.listFiles((d, n) -> n.endsWith(".xml"));
			if (files == null) continue;
			for (File file : files) {
				Document doc;
				try {
					doc = Xml.parse(file);
				} catch (IOException e) {
					continue;
				}
				for (Element element : resourceElements(doc)) {
					if (!element.getAttribute("name").equals(name)
							|| !ResourceTypes.valueType(element.getTagName(), element.getAttribute("type")).equals(type)) continue;
					Node previous = element.getPreviousSibling();
					while (previous instanceof Text && previous.getNodeValue().trim().isEmpty()) previous = previous.getPreviousSibling();
					if (previous instanceof Comment && previous.getNodeValue().startsWith(MARKER)) {
						return previous.getNodeValue().substring(MARKER.length()).trim();
					}
					return null;
				}
			}
		}
		return null;
	}

	private static void copyNamespaceDeclarations(Element from, Element to) {
		NamedNodeMap attributes = from.getAttributes();
		for (int i = 0; i < attributes.getLength(); i++) {
			Node attribute = attributes.item(i);
			String name = attribute.getNodeName();
			if (name.startsWith("xmlns:") && !to.hasAttribute(name)) to.setAttribute(name, attribute.getNodeValue());
		}
	}

	private static List<Element> resourceElements(Document doc) {
		List<Element> elements = new ArrayList<>();
		for (Node node = doc.getDocumentElement().getFirstChild(); node != null; node = node.getNextSibling()) {
			if (node instanceof Element && ResourceTypes.declaresResource(((Element) node).getTagName())) elements.add((Element) node);
		}
		return elements;
	}

	private static Set<String> existingResources(ResourceAdapter adapter) {
		Set<String> names = new HashSet<>();
		File[] dirs = adapter.file("res").listFiles(File::isDirectory);
		if (dirs == null) return names;
		for (File dir : dirs) {
			String type = dir.getName().split("-", 2)[0];
			File[] files = dir.listFiles(File::isFile);
			if (files == null) continue;
			for (File file : files) {
				if (type.equals("values")) {
					if (file.getName().endsWith(".xml")) readValueNames(file, names);
				} else {
					names.add(type + "/" + ResourceTypes.fileName(file.getName()));
				}
			}
		}
		return names;
	}

	private static void readValueNames(File file, Set<String> names) {
		try {
			Xml.saxParser().parse(file, new DefaultHandler() {
				private int depth;

				@Override
				public void startElement(String uri, String localName, String qName, Attributes attributes) {
					if (++depth == 2 && ResourceTypes.declaresResource(qName)) {
						names.add(ResourceTypes.valueType(qName, attributes.getValue("type")) + "/" + attributes.getValue("name"));
					}
				}

				@Override
				public void endElement(String uri, String localName, String qName) {
					depth--;
				}
			});
		} catch (SAXException | IOException e) {
			throw new LoomPatchException("Could not read " + file + " of the decoded app", e);
		}
	}

	private static String fileType(String path) {
		return path.split("/")[1].split("-", 2)[0];
	}
}
