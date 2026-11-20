package ytloom.runtime.res;

import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import ytloom.api.res.XmlSelection;
import ytloom.runtime.LoomPatchException;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

final class XmlSelectionImpl implements XmlSelection {
	private final XmlFileImpl file;
	private final List<Element> elements;

	XmlSelectionImpl(XmlFileImpl file, List<Element> elements) {
		this.file = file;
		this.elements = Collections.unmodifiableList(elements);
	}

	@Override
	public XmlSelection setAttribute(String qName, String value) {
		for (Element element : elements) {
			// Matches by qualified name whether or not the patcher parsed with namespaces, so no duplicate is added.
			Attr existing = element.getAttributeNode(qName);
			if (existing != null) {
				existing.setValue(value);
			} else if (qName.startsWith("android:")) {
				element.setAttributeNS(Xml.ANDROID_NS, qName, value);
			} else {
				element.setAttribute(qName, value);
			}
		}
		return this;
	}

	@Override
	public void remove() {
		for (Element element : elements) element.getParentNode().removeChild(element);
	}

	@Override
	public XmlSelection append(String xmlFragment) {
		Element wrapper;
		try {
			wrapper = Xml.parse("<loom-fragment>" + xmlFragment + "</loom-fragment>").getDocumentElement();
		} catch (IOException e) {
			throw new LoomPatchException(file.path() + ": the fragment to append is not valid XML in YouTube " + file.version()
					+ ": " + e.getMessage(), e);
		}
		Document doc = file.document();
		for (Element element : elements) {
			for (Node child = wrapper.getFirstChild(); child != null; child = child.getNextSibling()) {
				element.appendChild(doc.importNode(child, true));
			}
		}
		return this;
	}

	@Override
	public int count() {
		return elements.size();
	}

	@Override
	public List<Element> elements() {
		return elements;
	}
}
