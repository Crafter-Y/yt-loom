package ytloom.runtime.data;

import java.util.Objects;

/** One bridge call inserted at the entry of a target method. Types are dex types, descriptors dex form. */
public final class InjectEntry {
	private final String patchId;
	private final String owner;
	private final String name;
	private final String desc;
	private final boolean isStatic;
	private final boolean cancellable;
	private final String bridgeOwner;
	private final String bridgeName;
	private final String bridgeDesc;
	private final String callbackType;

	public InjectEntry(String patchId, String owner, String name, String desc, boolean isStatic, boolean cancellable,
			String bridgeOwner, String bridgeName, String bridgeDesc, String callbackType) {
		this.patchId = patchId;
		this.owner = owner;
		this.name = name;
		this.desc = desc;
		this.isStatic = isStatic;
		this.cancellable = cancellable;
		this.bridgeOwner = bridgeOwner;
		this.bridgeName = bridgeName;
		this.bridgeDesc = bridgeDesc;
		this.callbackType = callbackType;
	}

	public String patchId() {
		return patchId;
	}

	/** Target class. */
	public String owner() {
		return owner;
	}

	/** Target method name. */
	public String name() {
		return name;
	}

	/** Target method descriptor, with return type. */
	public String desc() {
		return desc;
	}

	public boolean isStatic() {
		return isStatic;
	}

	public boolean cancellable() {
		return cancellable;
	}

	public String bridgeOwner() {
		return bridgeOwner;
	}

	public String bridgeName() {
		return bridgeName;
	}

	public String bridgeDesc() {
		return bridgeDesc;
	}

	/** {@code CallbackInfo} or {@code CallbackInfoReturnable}, relocated, as a dex type. */
	public String callbackType() {
		return callbackType;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof InjectEntry)) return false;
		InjectEntry i = (InjectEntry) o;
		return patchId.equals(i.patchId) && owner.equals(i.owner) && name.equals(i.name) && desc.equals(i.desc)
				&& isStatic == i.isStatic && cancellable == i.cancellable && bridgeOwner.equals(i.bridgeOwner)
				&& bridgeName.equals(i.bridgeName) && bridgeDesc.equals(i.bridgeDesc) && callbackType.equals(i.callbackType);
	}

	@Override
	public int hashCode() {
		return Objects.hash(patchId, owner, name, desc, isStatic, cancellable, bridgeOwner, bridgeName, bridgeDesc, callbackType);
	}

	@Override
	public String toString() {
		return "InjectEntry[" + patchId + ", " + owner + "->" + name + desc + " -> " + bridgeOwner + "->" + bridgeName
				+ bridgeDesc + (cancellable ? ", cancellable" : "") + "]";
	}
}
