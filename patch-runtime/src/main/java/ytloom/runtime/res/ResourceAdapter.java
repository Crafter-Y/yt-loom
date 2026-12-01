package ytloom.runtime.res;

import java.io.File;

public interface ResourceAdapter {
	File file(String path);

	void delete(String path);
}
