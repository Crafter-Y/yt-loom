package ytloom.runtime.res;

import org.w3c.dom.Document;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Reads and writes the decoded APK's XML without namespace awareness, as the patchers do; external DTDs are never
 * loaded. yt-loom does not use the patchers' documents: they write on close and fail later patches when one is left
 * open, so a failed transform would leave partial edits or break unrelated patches.
 */
final class Xml {
	static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";
	static final String EMPTY_RESOURCES = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n</resources>\n";

	private Xml() {
	}

	static DocumentBuilder documentBuilder() {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		try {
			factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
		} catch (ParserConfigurationException ignored) {
			// Not every platform parser (e.g. Android's) knows the feature; none of them loads DTDs here anyway.
		}
		try {
			return factory.newDocumentBuilder();
		} catch (ParserConfigurationException e) {
			throw new IllegalStateException(e);
		}
	}

	static Document parse(InputStream in) throws IOException {
		try {
			return documentBuilder().parse(in);
		} catch (SAXException e) {
			throw new IOException(e.getMessage(), e);
		}
	}

	static Document parse(String xml) throws IOException {
		return parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
	}

	static Document parse(File file) throws IOException {
		try (InputStream in = new FileInputStream(file)) {
			return parse(in);
		}
	}

	static void write(Document doc, File file) throws IOException {
		File parent = file.getParentFile();
		if (parent != null) Files.createDirectories(parent.toPath());
		try (OutputStream out = new FileOutputStream(file)) {
			Transformer transformer = TransformerFactory.newInstance().newTransformer();
			transformer.setOutputProperty(OutputKeys.ENCODING, "utf-8");
			transformer.transform(new DOMSource(doc), new StreamResult(out));
		} catch (TransformerException e) {
			throw new IOException("Could not write " + file + ": " + e.getMessage(), e);
		}
	}

	static SAXParser saxParser() {
		try {
			return SAXParserFactory.newInstance().newSAXParser();
		} catch (ParserConfigurationException | SAXException e) {
			throw new IllegalStateException(e);
		}
	}
}
