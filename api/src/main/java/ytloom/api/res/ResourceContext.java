package ytloom.api.res;

/** The decoded APK during a transform. Paths are relative to the APK root, e.g. {@code res/raw/x.json}. */
public interface ResourceContext {
	/** The detected YouTube version. */
	String version();

	byte[] readFile(String path);

	void writeFile(String path, byte[] content);

	/** An XML file, saved after {@link ResourceTransformer#apply}. */
	XmlFile xml(String path);

	/** The strings of {@code res/<valuesDir>/strings.xml}, e.g. {@code "values"} or {@code "values-de"}. */
	Strings strings(String valuesDir);

	void delete(String path);
}
