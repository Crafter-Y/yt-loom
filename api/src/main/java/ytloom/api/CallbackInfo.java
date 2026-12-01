package ytloom.api;

/** Passed to an {@link Inject} handler of a void target method. */
public class CallbackInfo {
	private final String id;
	private final boolean cancellable;
	private boolean cancelled;

	/** Created by the injected code. */
	public CallbackInfo(String id, boolean cancellable) {
		this.id = id;
		this.cancellable = cancellable;
	}

	/** The target method's name. */
	public String getId() {
		return id;
	}

	/** Whether {@link #cancel()} is allowed; see {@link Inject#cancellable()}. */
	public boolean isCancellable() {
		return cancellable;
	}

	/** Whether a handler cancelled the target method. */
	public boolean isCancelled() {
		return cancelled;
	}

	/** Returns from the target method right after the handler; throws unless the inject is cancellable. */
	public void cancel() {
		if (!cancellable) throw new IllegalStateException(id + " is not cancellable");
		cancelled = true;
	}
}
