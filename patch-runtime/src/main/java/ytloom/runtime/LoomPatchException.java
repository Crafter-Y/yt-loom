package ytloom.runtime;

/** Patching fails; the message names the version, class and member involved. */
public class LoomPatchException extends RuntimeException {
	public LoomPatchException(String message) {
		super(message);
	}

	public LoomPatchException(String message, Throwable cause) {
		super(message, cause);
	}
}
