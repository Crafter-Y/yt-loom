package ytloom.runtime;

public class LoomPatchException extends RuntimeException {
	public LoomPatchException(String message) {
		super(message);
	}

	public LoomPatchException(String message, Throwable cause) {
		super(message, cause);
	}
}
