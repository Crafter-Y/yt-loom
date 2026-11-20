package ytloom.api.res;

/** The {@code <string>} entries of one {@code strings.xml} in a {@code values} directory, with Android's escaping handled. */
public interface Strings {
	/** The unescaped text; throws if the string does not exist. */
	String get(String name);

	/** Sets the text, escaping it; creates the entry if absent. */
	void set(String name, String value);

	/** Removes the entry; throws if it does not exist. */
	void remove(String name);

	boolean has(String name);
}
