package ytloom.runtime.res;

import org.w3c.dom.Document;

import java.io.File;

/** The decoded APK of one patcher's resource patch. Paths are relative to the APK root, e.g. {@code res/values/strings.xml}. */
public interface ResourceAdapter {
	/** The file at {@code path}; it may not exist. Callers create parent folders when writing. */
	File file(String path);

	/** An existing XML file, editable until {@link #saveXml}. */
	Document openXml(String path);

	/** Writes a document from {@link #openXml} back; the document must not be used afterwards. */
	void saveXml(String path, Document doc);

	void delete(String path);
}
