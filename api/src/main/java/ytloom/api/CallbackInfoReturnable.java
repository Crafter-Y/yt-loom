package ytloom.api;

/** Passed to an {@link Inject} handler of a target method that returns a value. */
public class CallbackInfoReturnable<R> extends CallbackInfo {
	private R returnValue;

	/** Created by the injected code. */
	public CallbackInfoReturnable(String id, boolean cancellable) {
		super(id, cancellable);
	}

	/** Created by the injected code at a return, with the value being returned. */
	public CallbackInfoReturnable(String id, boolean cancellable, R returnValue) {
		super(id, cancellable);
		this.returnValue = returnValue;
	}

	/** Cancels the target method so that it returns {@code value}. */
	public void setReturnValue(R value) {
		cancel();
		returnValue = value;
	}

	/** The value set, or at {@code RETURN} the value being returned; null when cancelled without one. */
	public R getReturnValue() {
		return returnValue;
	}

	/** Used by the injected code for primitive return types. */
	public boolean getReturnValueZ() {
		return returnValue != null && (Boolean) returnValue;
	}

	/** Used by the injected code for primitive return types. */
	public byte getReturnValueB() {
		return returnValue == null ? 0 : ((Number) returnValue).byteValue();
	}

	/** Used by the injected code for primitive return types. */
	public char getReturnValueC() {
		return returnValue == null ? 0 : (Character) returnValue;
	}

	/** Used by the injected code for primitive return types. */
	public short getReturnValueS() {
		return returnValue == null ? 0 : ((Number) returnValue).shortValue();
	}

	/** Used by the injected code for primitive return types. */
	public int getReturnValueI() {
		return returnValue == null ? 0 : ((Number) returnValue).intValue();
	}

	/** Used by the injected code for primitive return types. */
	public long getReturnValueJ() {
		return returnValue == null ? 0L : ((Number) returnValue).longValue();
	}

	/** Used by the injected code for primitive return types. */
	public float getReturnValueF() {
		return returnValue == null ? 0f : ((Number) returnValue).floatValue();
	}

	/** Used by the injected code for primitive return types. */
	public double getReturnValueD() {
		return returnValue == null ? 0d : ((Number) returnValue).doubleValue();
	}
}
