package ytloom.runtime.res;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import ytloom.api.res.Strings;
import ytloom.runtime.LoomPatchException;

/** The {@code <string>} entries of one strings.xml; the file is opened on first use and created by {@link #set}. */
final class StringsImpl implements Strings {
	private final ResourceContextImpl context;
	private final String path;

	StringsImpl(ResourceContextImpl context, String path) {
		this.context = context;
		this.path = path;
	}

	@Override
	public String get(String name) {
		return AndroidStrings.unescape(require(name).getTextContent());
	}

	@Override
	public void set(String name, String value) {
		Element element = find(name);
		if (element == null) {
			Document doc = context.xmlOrCreate(path).document();
			element = doc.createElement("string");
			element.setAttribute("name", name);
			doc.getDocumentElement().appendChild(element);
		}
		while (element.getFirstChild() != null) element.removeChild(element.getFirstChild());
		element.setTextContent(AndroidStrings.escape(value));
		// aapt2 rejects text with several non-positional format specifiers ("%s and %d") unless it is not a format.
		if (value.indexOf('%') >= 0) element.setAttribute("formatted", "false");
	}

	@Override
	public void remove(String name) {
		Element element = require(name);
		element.getParentNode().removeChild(element);
	}

	@Override
	public boolean has(String name) {
		return find(name) != null;
	}

	private Element require(String name) {
		Element element = find(name);
		if (element == null) {
			throw new LoomPatchException(path + ": no string " + name + " in YouTube " + context.version());
		}
		return element;
	}

	private Element find(String name) {
		if (!context.exists(path)) return null;
		Element root = context.xml(path).document().getDocumentElement();
		for (Node node = root.getFirstChild(); node != null; node = node.getNextSibling()) {
			if (node instanceof Element && ((Element) node).getTagName().equals("string")
					&& ((Element) node).getAttribute("name").equals(name)) {
				return (Element) node;
			}
		}
		return null;
	}
}
