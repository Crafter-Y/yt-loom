package ytloom.runtime.data;

import java.util.List;
import java.util.Objects;

/** One patch of a bundle; a {@code null} name marks a hidden patch. */
public final class PatchEntry {
	private final String id;
	private final String name;
	private final String description;
	private final List<String> dependsOn;
	private final List<String> versions;

	public PatchEntry(String id, String name, String description, List<String> dependsOn, List<String> versions) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.dependsOn = List.copyOf(dependsOn);
		this.versions = List.copyOf(versions);
	}

	public String id() {
		return id;
	}

	/** Null for a hidden patch. */
	public String name() {
		return name;
	}

	public String description() {
		return description;
	}

	/** Ids of the patches this one depends on. */
	public List<String> dependsOn() {
		return dependsOn;
	}

	/** Versions the patch lists as compatible. */
	public List<String> versions() {
		return versions;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof PatchEntry)) return false;
		PatchEntry p = (PatchEntry) o;
		return id.equals(p.id) && Objects.equals(name, p.name) && description.equals(p.description)
				&& dependsOn.equals(p.dependsOn) && versions.equals(p.versions);
	}

	@Override
	public int hashCode() {
		return Objects.hash(id, name, description, dependsOn, versions);
	}

	@Override
	public String toString() {
		return "PatchEntry[" + id + ", " + name + ", " + dependsOn + ", " + versions + "]";
	}
}
