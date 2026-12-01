package ytloom.api.res;

import org.w3c.dom.Document;

/** An XML file of the decoded APK; XPath ignores namespaces, so {@code @android:id} matches by attribute name. */
public interface XmlFile {
	/** The elements matching {@code xpath}; throws when none match, naming file, XPath and version. */
	XmlSelection find(String xpath);

	/** The elements matching {@code xpath}, possibly none. */
	XmlSelection findAll(String xpath);

	/** The parsed document, for edits the selections do not cover. */
	Document document();
}
