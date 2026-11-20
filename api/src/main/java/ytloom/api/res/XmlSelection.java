package ytloom.api.res;

import org.w3c.dom.Element;

import java.util.List;

/** Elements selected in an {@link XmlFile}; every operation applies to all of them. */
public interface XmlSelection {
	/** Sets an attribute; an {@code android:} prefix resolves to the Android namespace. */
	XmlSelection setAttribute(String qName, String value);

	void remove();

	/** Appends the parsed fragment (one or more elements) as children. */
	XmlSelection append(String xmlFragment);

	int count();

	List<Element> elements();
}
