package ytloom.api;

/** The arguments of a call a {@link ModifyArgs} handler may change; {@link #set} keeps each argument's type. */
public final class Args {
	private final String types;
	private final Object[] values;

	/** {@code types}: one descriptor character per argument ({@code I}, {@code J}, {@code L} for references, …). */
	public Args(String types, Object... values) {
		this.types = types;
		this.values = values;
	}

	public int size() {
		return values.length;
	}

	@SuppressWarnings("unchecked")
	public <T> T get(int index) {
		return (T) values[index];
	}

	public void set(int index, Object value) {
		Class<?> box = box(types.charAt(index));
		if (box != null && !box.isInstance(value)) {
			throw new ClassCastException("argument " + index + " is a " + box.getSimpleName() + ", not "
					+ (value == null ? "null" : value.getClass().getSimpleName()));
		}
		values[index] = value;
	}

	private static Class<?> box(char type) {
		switch (type) {
			case 'Z': return Boolean.class;
			case 'B': return Byte.class;
			case 'C': return Character.class;
			case 'S': return Short.class;
			case 'I': return Integer.class;
			case 'J': return Long.class;
			case 'F': return Float.class;
			case 'D': return Double.class;
			default: return null;
		}
	}
}
