package ytloom.runtime.data;

import java.util.List;
import java.util.Objects;

/** A bundle's patches and configured versions. */
public final class Catalog {
	private final String prefixId;
	private final List<String> versions;
	private final List<PatchEntry> patches;
	private final boolean hasResources;

	/** @param hasResources whether the bundle adds resources ({@link LoomDataCodec#resourceIndexPath}) */
	public Catalog(String prefixId, List<String> versions, List<PatchEntry> patches, boolean hasResources) {
		this.prefixId = prefixId;
		this.versions = List.copyOf(versions);
		this.patches = List.copyOf(patches);
		this.hasResources = hasResources;
	}

	public String prefixId() {
		return prefixId;
	}

	public List<String> versions() {
		return versions;
	}

	public List<PatchEntry> patches() {
		return patches;
	}

	public boolean hasResources() {
		return hasResources;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof Catalog)) return false;
		Catalog c = (Catalog) o;
		return prefixId.equals(c.prefixId) && versions.equals(c.versions) && patches.equals(c.patches)
				&& hasResources == c.hasResources;
	}

	@Override
	public int hashCode() {
		return Objects.hash(prefixId, versions, patches, hasResources);
	}

	@Override
	public String toString() {
		return "Catalog[" + prefixId + ", " + versions + ", " + patches + ", resources=" + hasResources + "]";
	}
}
