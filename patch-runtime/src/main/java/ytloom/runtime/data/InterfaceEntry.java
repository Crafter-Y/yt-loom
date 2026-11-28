package ytloom.runtime.data;

import java.util.Objects;

/** An interface a patch adds to a YouTube class ({@code @Mixin(implement = …)}). Types in dex form. */
public final class InterfaceEntry {
	private final String patchId;
	private final String owner;
	private final String iface;

	public InterfaceEntry(String patchId, String owner, String iface) {
		this.patchId = patchId;
		this.owner = owner;
		this.iface = iface;
	}

	public String patchId() {
		return patchId;
	}

	public String owner() {
		return owner;
	}

	public String iface() {
		return iface;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof InterfaceEntry)) return false;
		InterfaceEntry i = (InterfaceEntry) o;
		return patchId.equals(i.patchId) && owner.equals(i.owner) && iface.equals(i.iface);
	}

	@Override
	public int hashCode() {
		return Objects.hash(patchId, owner, iface);
	}

	@Override
	public String toString() {
		return "InterfaceEntry[" + patchId + ", " + owner + " implements " + iface + "]";
	}
}
