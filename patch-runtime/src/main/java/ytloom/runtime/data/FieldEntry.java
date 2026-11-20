package ytloom.runtime.data;

import java.util.Objects;

/** A field a patch adds to a YouTube class (the mixin instance holder). */
public final class FieldEntry {
	private final String patchId;
	private final String owner;
	private final String name;
	private final String type;
	private final boolean isStatic;

	public FieldEntry(String patchId, String owner, String name, String type, boolean isStatic) {
		this.patchId = patchId;
		this.owner = owner;
		this.name = name;
		this.type = type;
		this.isStatic = isStatic;
	}

	public String patchId() {
		return patchId;
	}

	public String owner() {
		return owner;
	}

	public String name() {
		return name;
	}

	public String type() {
		return type;
	}

	public boolean isStatic() {
		return isStatic;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof FieldEntry)) return false;
		FieldEntry f = (FieldEntry) o;
		return patchId.equals(f.patchId) && owner.equals(f.owner) && name.equals(f.name) && type.equals(f.type)
				&& isStatic == f.isStatic;
	}

	@Override
	public int hashCode() {
		return Objects.hash(patchId, owner, name, type, isStatic);
	}

	@Override
	public String toString() {
		return "FieldEntry[" + patchId + ", " + owner + "->" + name + ":" + type + (isStatic ? " static" : "") + "]";
	}
}
