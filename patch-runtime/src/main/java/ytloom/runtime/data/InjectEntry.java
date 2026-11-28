package ytloom.runtime.data;

import ytloom.runtime.sites.AtEntry;

import java.util.List;
import java.util.Objects;

/** One injector applied to a target method. Types are dex types, descriptors dex form. */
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
	private final String kind;
	private final AtEntry at;
	private final int argIndex;
	private final String ifOption;
	private final int expectedMatches;
	private final List<String> shares;

	/** An {@code @Inject} at method entry. */
	public InjectEntry(String patchId, String owner, String name, String desc, boolean isStatic, boolean cancellable,
			String bridgeOwner, String bridgeName, String bridgeDesc, String callbackType) {
		this(patchId, owner, name, desc, isStatic, cancellable, bridgeOwner, bridgeName, bridgeDesc, callbackType, "INJECT",
				new AtEntry(AtEntry.Point.HEAD, null, 0, null, -1, AtEntry.Shift.BEFORE, null, null), -1, null, 1);
	}

	/** {@code kind}: the injector annotation's name in upper snake case, e.g. {@code MODIFY_ARG}. */
	public InjectEntry(String patchId, String owner, String name, String desc, boolean isStatic, boolean cancellable,
			String bridgeOwner, String bridgeName, String bridgeDesc, String callbackType, String kind, AtEntry at, int argIndex,
			String ifOption, int expectedMatches) {
		this(patchId, owner, name, desc, isStatic, cancellable, bridgeOwner, bridgeName, bridgeDesc, callbackType, kind, at, argIndex,
				ifOption, expectedMatches, List.of());
	}

	/** {@code shares}: the keys of the {@code @Share}d values the bridge takes after the site values. */
	public InjectEntry(String patchId, String owner, String name, String desc, boolean isStatic, boolean cancellable,
			String bridgeOwner, String bridgeName, String bridgeDesc, String callbackType, String kind, AtEntry at, int argIndex,
			String ifOption, int expectedMatches, List<String> shares) {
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
		this.kind = kind;
		this.at = at;
		this.argIndex = argIndex;
		this.ifOption = ifOption;
		this.expectedMatches = expectedMatches;
		this.shares = List.copyOf(shares);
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

	public String kind() {
		return kind;
	}

	public AtEntry at() {
		return at;
	}

	/** {@code @ModifyArg}'s argument index; for {@code @Add} 1 when the handler calls super; -1 otherwise. */
	public int argIndex() {
		return argIndex;
	}

	/** The boolean option that must be on for this inject, or null. */
	public String ifOption() {
		return ifOption;
	}

	/** How many sites the build matched in the unpatched method. */
	public int expectedMatches() {
		return expectedMatches;
	}

	public List<String> shares() {
		return shares;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof InjectEntry)) return false;
		InjectEntry i = (InjectEntry) o;
		return patchId.equals(i.patchId) && owner.equals(i.owner) && name.equals(i.name) && desc.equals(i.desc)
				&& isStatic == i.isStatic && cancellable == i.cancellable && bridgeOwner.equals(i.bridgeOwner)
				&& bridgeName.equals(i.bridgeName) && bridgeDesc.equals(i.bridgeDesc) && callbackType.equals(i.callbackType)
				&& kind.equals(i.kind) && at.equals(i.at) && argIndex == i.argIndex && Objects.equals(ifOption, i.ifOption)
				&& expectedMatches == i.expectedMatches && shares.equals(i.shares);
	}

	@Override
	public int hashCode() {
		return Objects.hash(patchId, owner, name, desc, isStatic, cancellable, bridgeOwner, bridgeName, bridgeDesc, callbackType, kind, at,
				argIndex, ifOption, expectedMatches, shares);
	}

	@Override
	public String toString() {
		return "InjectEntry[" + kind + " " + at + ", " + patchId + ", " + owner + "->" + name + desc + " -> " + bridgeOwner + "->" + bridgeName
				+ bridgeDesc + (cancellable ? ", cancellable" : "") + "]";
	}
}
