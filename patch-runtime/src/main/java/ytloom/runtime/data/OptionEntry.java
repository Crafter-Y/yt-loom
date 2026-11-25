package ytloom.runtime.data;

import java.util.Objects;

/**
 * A patch option: a static field of an extension class, set when patching.
 *
 * <p>Values are {@code String}, {@code Boolean}, {@code Integer} or {@code Long} by {@link #type()}; in the bundle data
 * they are written as text ({@link #format}, {@link #parse}).
 */
public final class OptionEntry {
	public static final String STRING = "Ljava/lang/String;";
	public static final String BOOLEAN = "Z";
	public static final String INT = "I";
	public static final String LONG = "J";

	private final String key;
	private final String type;
	private final String owner;
	private final String field;
	private final Object defaultValue;
	private final String title;
	private final String description;
	private final boolean required;
	private final String transformOwner;

	/**
	 * @param owner          internal name of the extension class that declares the field
	 * @param title          shown by the patchers; empty for the key
	 * @param transformOwner internal name of the field's class among the transform classes, or null if no transform
	 *                       reads the option
	 */
	public OptionEntry(String key, String type, String owner, String field, Object defaultValue, String title,
			String description, boolean required, String transformOwner) {
		this.key = key;
		this.type = type;
		this.owner = owner;
		this.field = field;
		this.defaultValue = defaultValue;
		this.title = title.isEmpty() ? key : title;
		this.description = description;
		this.required = required;
		this.transformOwner = transformOwner;
	}

	public String key() {
		return key;
	}

	/** The field's type descriptor, one of {@link #STRING}, {@link #BOOLEAN}, {@link #INT}, {@link #LONG}. */
	public String type() {
		return type;
	}

	public String owner() {
		return owner;
	}

	public String field() {
		return field;
	}

	public Object defaultValue() {
		return defaultValue;
	}

	public String title() {
		return title;
	}

	public String description() {
		return description;
	}

	public boolean required() {
		return required;
	}

	public String transformOwner() {
		return transformOwner;
	}

	/**
	 * A value from a patcher as this option's type; null stays null for a {@code String} and becomes the default
	 * otherwise.
	 */
	public Object coerce(Object value) {
		if (value == null) return type.equals(STRING) ? null : defaultValue;
		switch (type) {
			case BOOLEAN: return (Boolean) value;
			case INT: return ((Number) value).intValue();
			case LONG: return ((Number) value).longValue();
			default: return value.toString();
		}
	}

	public static String format(Object value) {
		return value == null ? null : value.toString();
	}

	public static Object parse(String type, String text) {
		if (text == null) return null;
		switch (type) {
			case BOOLEAN: return Boolean.parseBoolean(text);
			case INT: return Integer.parseInt(text);
			case LONG: return Long.parseLong(text);
			default: return text;
		}
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof OptionEntry)) return false;
		OptionEntry e = (OptionEntry) o;
		return key.equals(e.key) && type.equals(e.type) && owner.equals(e.owner) && field.equals(e.field)
				&& Objects.equals(defaultValue, e.defaultValue) && title.equals(e.title) && description.equals(e.description)
				&& required == e.required && Objects.equals(transformOwner, e.transformOwner);
	}

	@Override
	public int hashCode() {
		return Objects.hash(key, type, owner, field, defaultValue, title, description, required, transformOwner);
	}

	@Override
	public String toString() {
		return "OptionEntry[" + key + ", " + type + ", " + owner + "." + field + " = " + defaultValue + "]";
	}
}
