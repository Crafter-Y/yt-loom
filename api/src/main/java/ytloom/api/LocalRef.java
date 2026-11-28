package ytloom.api;

/** A value {@link Share}d by the handlers of one method call; starts as null for every call. */
public final class LocalRef<T> {
	private T value;

	public T get() {
		return value;
	}

	public void set(T value) {
		this.value = value;
	}
}
