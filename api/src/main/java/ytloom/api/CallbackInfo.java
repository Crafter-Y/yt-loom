package ytloom.api;

/** Handed to an {@link Inject} handler of a void target; {@link #cancel()} skips the rest of the target. */
public class CallbackInfo {
	private final String id;
	private final boolean cancellable;
	private boolean cancelled;

	public CallbackInfo(String id, boolean cancellable) {
		this.id = id;
		this.cancellable = cancellable;
	}

	/** The target method's name. */
	public String getId() {
		return id;
	}

	public boolean isCancellable() {
		return cancellable;
	}

	public boolean isCancelled() {
		return cancelled;
	}

	public void cancel() {
		if (!cancellable) throw new IllegalStateException(id + " is not cancellable");
		cancelled = true;
	}
}
