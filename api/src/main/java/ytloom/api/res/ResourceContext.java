package ytloom.api.res;

/** The decoded APK during a transform; paths are relative to its root, e.g. {@code res/raw/x.json}. */
public interface ResourceContext {
	/** The YouTube version being patched. */
	String version();

	/** The content of the file at {@code path}. */
	byte[] readFile(String path);

	/** Creates or replaces the file at {@code path}. */
	void writeFile(String path, byte[] content);

	/** The XML file at {@code path}, saved after {@link ResourceTransformer#apply} returns. */
	XmlFile xml(String path);

	/** The strings of {@code res/<valuesDir>/strings.xml}, e.g. {@code "values"} or {@code "values-de"}. */
	Strings strings(String valuesDir);

	/** Deletes the file at {@code path}. */
	void delete(String path);
}
