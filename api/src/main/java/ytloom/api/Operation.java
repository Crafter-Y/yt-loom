package ytloom.api;

/** The original call or field access a {@link WrapOperation} handler wraps; pass the receiver first, then the arguments. */
public interface Operation<R> {
	R call(Object... args);
}
