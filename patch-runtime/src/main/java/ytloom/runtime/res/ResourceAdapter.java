package ytloom.runtime.res;

import java.io.File;

/** The decoded APK of one patcher's resource patch. Paths are relative to the APK root, e.g. {@code res/values/strings.xml}. */
public interface ResourceAdapter {
	/** The file at {@code path}; it may not exist. Callers create parent folders when writing. */
	File file(String path);

	void delete(String path);
}
