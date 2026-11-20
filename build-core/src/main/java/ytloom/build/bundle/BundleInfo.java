package ytloom.build.bundle;

/** Manifest metadata of a bundle, as the patchers' own bundles carry it. */
public record BundleInfo(String name, String description, String version, String source, String author, String contact,
		String website, String license, String patcherVersion) {
}
