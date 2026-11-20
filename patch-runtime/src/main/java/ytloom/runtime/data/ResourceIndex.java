package ytloom.runtime.data;

import java.util.List;
import java.util.Objects;

/**
 * The resources a bundle adds, as {@code res/...} paths under {@link LoomDataCodec#resRoot}: files to copy and
 * {@code values*} files whose elements are merged.
 */
public final class ResourceIndex {
	private final List<String> files;
	private final List<String> values;

	public ResourceIndex(List<String> files, List<String> values) {
		this.files = List.copyOf(files);
		this.values = List.copyOf(values);
	}

	public List<String> files() {
		return files;
	}

	public List<String> values() {
		return values;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof ResourceIndex)) return false;
		ResourceIndex r = (ResourceIndex) o;
		return files.equals(r.files) && values.equals(r.values);
	}

	@Override
	public int hashCode() {
		return Objects.hash(files, values);
	}

	@Override
	public String toString() {
		return "ResourceIndex[" + files + ", " + values + "]";
	}
}
