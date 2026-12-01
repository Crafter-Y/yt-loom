package ytloom.api;

/** The arguments of a call, for a {@link ModifyArgs} handler. */
public final class Args {
	private final String types;
	private final Object[] values;

	/** Created by the injected code; {@code types} has one descriptor character per argument. */
	public Args(String types, Object... values) {
		this.types = types;
		this.values = values;
	}

	/** The number of arguments, without the receiver. */
	public int size() {
		return values.length;
	}

	/** The argument at {@code index}, counted from 0. */
	@SuppressWarnings("unchecked")
	public <T> T get(int index) {
		return (T) values[index];
	}

	/** Replaces the argument at {@code index}; throws if {@code value} does not fit its type. */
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
