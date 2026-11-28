package ytloom.api;

/**
 * Handed to an {@link Inject} handler of a non-void target. {@link #setReturnValue(Object)} cancels; a cancelled
 * target without a value returns 0, false or null.
 */
public class CallbackInfoReturnable<R> extends CallbackInfo {
	private R returnValue;

	public CallbackInfoReturnable(String id, boolean cancellable) {
		super(id, cancellable);
	}

	/** At a return: starts with the value being returned, not cancelled. */
	public CallbackInfoReturnable(String id, boolean cancellable, R returnValue) {
		super(id, cancellable);
		this.returnValue = returnValue;
	}

	public void setReturnValue(R value) {
		cancel();
		returnValue = value;
	}

	public R getReturnValue() {
		return returnValue;
	}

	// Unboxed getters, called by the injected code for primitive return types.

	public boolean getReturnValueZ() {
		return returnValue != null && (Boolean) returnValue;
	}

	public byte getReturnValueB() {
		return returnValue == null ? 0 : ((Number) returnValue).byteValue();
	}

	public char getReturnValueC() {
		return returnValue == null ? 0 : (Character) returnValue;
	}

	public short getReturnValueS() {
		return returnValue == null ? 0 : ((Number) returnValue).shortValue();
	}

	public int getReturnValueI() {
		return returnValue == null ? 0 : ((Number) returnValue).intValue();
	}

	public long getReturnValueJ() {
		return returnValue == null ? 0L : ((Number) returnValue).longValue();
	}

	public float getReturnValueF() {
		return returnValue == null ? 0f : ((Number) returnValue).floatValue();
	}

	public double getReturnValueD() {
		return returnValue == null ? 0d : ((Number) returnValue).doubleValue();
	}
}
