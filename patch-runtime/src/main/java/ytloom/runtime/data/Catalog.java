package ytloom.runtime.data;

import java.util.List;
import java.util.Objects;

/** A bundle's patches and configured versions. */
public final class Catalog {
	private final String prefixId;
	private final String name;
	private final List<String> versions;
	private final List<PatchEntry> patches;
	private final boolean hasResources;

	/**
	 * @param name         the project name, shown in messages
	 * @param hasResources whether the bundle adds resources ({@link LoomDataCodec#resourceIndexPath})
	 */
	public Catalog(String prefixId, String name, List<String> versions, List<PatchEntry> patches, boolean hasResources) {
		this.prefixId = prefixId;
		this.name = name;
		this.versions = List.copyOf(versions);
		this.patches = List.copyOf(patches);
		this.hasResources = hasResources;
	}

	public String prefixId() {
		return prefixId;
	}

	/** The project name, shown in messages. */
	public String name() {
		return name;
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
		return prefixId.equals(c.prefixId) && name.equals(c.name) && versions.equals(c.versions) && patches.equals(c.patches)
				&& hasResources == c.hasResources;
	}

	@Override
	public int hashCode() {
		return Objects.hash(prefixId, name, versions, patches, hasResources);
	}

	@Override
	public String toString() {
		return "Catalog[" + prefixId + ", " + name + ", " + versions + ", " + patches + ", resources=" + hasResources + "]";
	}
}
