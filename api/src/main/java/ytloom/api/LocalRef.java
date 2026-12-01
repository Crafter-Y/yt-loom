package ytloom.api;

/** A value {@link Share}d by handlers; null at the start of every call of the target method. */
public final class LocalRef<T> {
	private T value;

	/** The current value. */
	public T get() {
		return value;
	}

	/** Replaces the value for the handlers that run later in this call. */
	public void set(T value) {
		this.value = value;
	}
}
