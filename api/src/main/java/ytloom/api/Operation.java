package ytloom.api;

/** The original operation a {@link WrapOperation}, {@link WrapMethod} or {@link Add} handler gets. */
public interface Operation<R> {
	/** Performs it: pass the receiver (if any), then the arguments. */
	R call(Object... args);
}
