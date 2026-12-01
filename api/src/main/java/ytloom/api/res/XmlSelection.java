package ytloom.api.res;

import org.w3c.dom.Element;

import java.util.List;

/** Selected elements of an {@link XmlFile}; every change applies to all of them. */
public interface XmlSelection {
	/** Sets an attribute; an {@code android:} prefix means the Android namespace. */
	XmlSelection setAttribute(String qName, String value);

	/** Removes the elements. */
	void remove();

	/** Appends the parsed fragment, one or more elements, as children of each element. */
	XmlSelection append(String xmlFragment);

	/** The number of selected elements. */
	int count();

	/** The selected elements. */
	List<Element> elements();
}
