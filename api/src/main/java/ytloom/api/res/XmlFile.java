package ytloom.api.res;

import org.w3c.dom.Document;

/** An XML file of the decoded APK. XPath is not namespace aware: {@code @android:id} matches by attribute name. */
public interface XmlFile {
	/** Elements matching {@code xpath}; at least one must match, otherwise this throws naming file, xpath and version. */
	XmlSelection find(String xpath);

	/** Elements matching {@code xpath}, possibly none. */
	XmlSelection findAll(String xpath);

	Document document();
}
