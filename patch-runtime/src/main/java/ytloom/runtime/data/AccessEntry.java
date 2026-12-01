package ytloom.runtime.data;

import java.util.Objects;

public final class AccessEntry implements Comparable<AccessEntry> {
	public enum Kind { CLASS, FIELD, METHOD, CALL }

	private final Kind kind;
	private final String owner;
	private final String name;
	private final String desc;
	private final boolean nonFinal;

	public AccessEntry(Kind kind, String owner, String name, String desc, boolean nonFinal) {
		this.kind = kind;
		this.owner = owner;
		this.name = name;
		this.desc = desc;
		this.nonFinal = nonFinal;
	}

	public Kind kind() {
		return kind;
	}

	public String owner() {
		return owner;
	}

	public String name() {
		return name;
	}

	public String desc() {
		return desc;
	}

	public boolean nonFinal() {
		return nonFinal;
	}

	@Override
	public int compareTo(AccessEntry o) {
		int c = kind.compareTo(o.kind);
		if (c == 0) c = owner.compareTo(o.owner);
		if (c == 0) c = String.valueOf(name).compareTo(String.valueOf(o.name));
		if (c == 0) c = String.valueOf(desc).compareTo(String.valueOf(o.desc));
		if (c == 0) c = Boolean.compare(nonFinal, o.nonFinal);
		return c;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof AccessEntry)) return false;
		AccessEntry a = (AccessEntry) o;
		return kind == a.kind && owner.equals(a.owner) && Objects.equals(name, a.name) && Objects.equals(desc, a.desc)
				&& nonFinal == a.nonFinal;
	}

	@Override
	public int hashCode() {
		return Objects.hash(kind, owner, name, desc, nonFinal);
	}

	@Override
	public String toString() {
		return kind + " " + owner + (name == null ? "" : "->" + name + (kind == Kind.FIELD ? ":" : "") + desc)
				+ (nonFinal ? " nonFinal" : "");
	}
}
