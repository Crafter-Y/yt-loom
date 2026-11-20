package ytloom.runtime.dex;

import ytloom.api.CallbackInfo;
import ytloom.api.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Stand-ins for generated bridges: record their arguments and cancel, set a value or throw as configured. */
public final class Bridges {
	public static final String TYPE = "Lytloom/runtime/dex/Bridges;";
	public static final String CI = "Lytloom/api/CallbackInfo;";
	public static final String CIR = "Lytloom/api/CallbackInfoReturnable;";

	public static final List<List<Object>> calls = new ArrayList<>();
	public static boolean cancel;
	public static boolean setValue;
	public static Object value;
	public static RuntimeException toThrow;

	private Bridges() {
	}

	public static void reset() {
		calls.clear();
		cancel = false;
		setValue = false;
		value = null;
		toThrow = null;
	}

	private static <T extends CallbackInfo> T handle(T ci, Object... args) {
		calls.add(Arrays.asList(args));
		if (toThrow != null) throw toThrow;
		if (cancel) {
			if (setValue) ((CallbackInfoReturnable<Object>) ci).setReturnValue(value);
			else ci.cancel();
		}
		return ci;
	}

	// (Lt/Target;Ljava/lang/String;) → CallbackInfo
	public static CallbackInfo withString(Object self, String s) {
		return handle(new CallbackInfo("withString", true), self, s);
	}

	// (Lt/Target;) → CallbackInfo
	public static CallbackInfo second(Object self, String s) {
		// Recorded as ("second", s); never cancels.
		calls.add(Arrays.asList("second", s));
		return new CallbackInfo("second", false);
	}

	public static CallbackInfo self(Object self) {
		return handle(new CallbackInfo("self", true), self);
	}

	// () → CallbackInfo
	public static CallbackInfo none() {
		return handle(new CallbackInfo("none", true));
	}

	// (Lt/Target;) → CallbackInfoReturnable
	public static CallbackInfoReturnable<Object> returnable(Object self) {
		return handle(new CallbackInfoReturnable<>("returnable", true), self);
	}

	// (Lt/Target;JDLjava/lang/Object;IJ) → CallbackInfo
	public static CallbackInfo many(Object self, long a, double b, Object c, int d, long e) {
		return handle(new CallbackInfo("many", true), self, a, b, c, d, e);
	}
}
