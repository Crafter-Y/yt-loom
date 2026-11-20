package ytloom.runtime.res;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import ytloom.api.res.XmlFile;
import ytloom.api.res.XmlSelection;
import ytloom.runtime.LoomPatchException;

import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class XmlFileImpl implements XmlFile {
	/** {@code @android:id} → {@code @*[name()='android:id']}: attributes match by name, with or without namespaces. */
	private static final Pattern PREFIXED_ATTRIBUTE = Pattern.compile("@([A-Za-z_][A-Za-z0-9_.-]*):([A-Za-z_][A-Za-z0-9_.-]*)");

	private final String path;
	private final Document document;
	private final String version;

	XmlFileImpl(String path, Document document, String version) {
		this.path = path;
		this.document = document;
		this.version = version;
	}

	String path() {
		return path;
	}

	String version() {
		return version;
	}

	@Override
	public XmlSelection find(String xpath) {
		XmlSelection selection = findAll(xpath);
		if (selection.count() == 0) {
			throw new LoomPatchException(path + ": " + xpath + " matched nothing in YouTube " + version);
		}
		return selection;
	}

	@Override
	public XmlSelection findAll(String xpath) {
		NodeList nodes;
		try {
			String expression = PREFIXED_ATTRIBUTE.matcher(xpath).replaceAll("@*[name()='$1:$2']");
			nodes = (NodeList) XPathFactory.newInstance().newXPath().evaluate(expression, document, XPathConstants.NODESET);
		} catch (XPathExpressionException e) {
			throw new LoomPatchException(path + ": invalid XPath " + xpath + ": " + e.getMessage(), e);
		}
		List<Element> elements = new ArrayList<>();
		for (int i = 0; i < nodes.getLength(); i++) {
			Node node = nodes.item(i);
			if (node instanceof Element) elements.add((Element) node);
		}
		return new XmlSelectionImpl(this, elements);
	}

	@Override
	public Document document() {
		return document;
	}
}
