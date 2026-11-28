package ytloom.runtime.data;

import java.util.List;
import java.util.Objects;

/** Everything the patch-time runtime needs for one version. Types are in dex form ({@code Lcom/a;}). */
public final class VersionData {
	private final String version;
	private final List<String> fingerprint;
	private final List<AccessEntry> access;
	private final List<FieldEntry> fields;
	private final List<InjectEntry> injects;
	private final List<InterfaceEntry> interfaces;

	public VersionData(String version, List<String> fingerprint, List<AccessEntry> access, List<FieldEntry> fields,
			List<InjectEntry> injects) {
		this(version, fingerprint, access, fields, injects, List.of());
	}

	public VersionData(String version, List<String> fingerprint, List<AccessEntry> access, List<FieldEntry> fields,
			List<InjectEntry> injects, List<InterfaceEntry> interfaces) {
		this.version = version;
		this.fingerprint = List.copyOf(fingerprint);
		this.access = List.copyOf(access);
		this.fields = List.copyOf(fields);
		this.injects = List.copyOf(injects);
		this.interfaces = List.copyOf(interfaces);
	}

	public String version() {
		return version;
	}

	/** Method signatures {@code Lcls;->name(desc)ret} that exist only in this version. */
	public List<String> fingerprint() {
		return fingerprint;
	}

	public List<AccessEntry> access() {
		return access;
	}

	public List<FieldEntry> fields() {
		return fields;
	}

	public List<InjectEntry> injects() {
		return injects;
	}

	public List<InterfaceEntry> interfaces() {
		return interfaces;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof VersionData)) return false;
		VersionData v = (VersionData) o;
		return version.equals(v.version) && fingerprint.equals(v.fingerprint) && access.equals(v.access)
				&& fields.equals(v.fields) && injects.equals(v.injects) && interfaces.equals(v.interfaces);
	}

	@Override
	public int hashCode() {
		return Objects.hash(version, fingerprint, access, fields, injects, interfaces);
	}

	@Override
	public String toString() {
		return "VersionData[" + version + ", " + fingerprint + ", " + access + ", " + fields + ", " + injects + ", " + interfaces + "]";
	}
}
