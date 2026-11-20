package ytloom.runtime.res;

import org.w3c.dom.Document;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Parsers without namespace awareness, as the patchers' documents; external DTDs are never loaded. */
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

	static SAXParser saxParser() {
		try {
			return SAXParserFactory.newInstance().newSAXParser();
		} catch (ParserConfigurationException | SAXException e) {
			throw new IllegalStateException(e);
		}
	}
}
