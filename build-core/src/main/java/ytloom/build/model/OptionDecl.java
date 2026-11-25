package ytloom.build.model;

/**
 * An {@code @Option} field.
 *
 * @param className    internal name of the declaring class
 * @param desc         the field's type descriptor
 * @param defaultValue the constant {@code <clinit>} assigns ({@code String}, {@code Integer}, {@code Long}), or null
 * @param constantInit false if {@code <clinit>} assigns something other than a constant
 */
public record OptionDecl(String className, String field, String desc, int access, String key, String title,
		String description, boolean required, Object defaultValue, boolean constantInit) {
}
