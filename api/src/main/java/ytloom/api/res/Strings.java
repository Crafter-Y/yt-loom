package ytloom.api.res;

/** The {@code <string>} entries of one {@code strings.xml}; text is escaped and unescaped as Android does. */
public interface Strings {
	/** The text of {@code name}; throws if it does not exist. */
	String get(String name);

	/** Sets the text of {@code name}, adding the entry if absent. */
	void set(String name, String value);

	/** Removes {@code name}; throws if it does not exist. */
	void remove(String name);

	/** Whether {@code name} exists. */
	boolean has(String name);
}
