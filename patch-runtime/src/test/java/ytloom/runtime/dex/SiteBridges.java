package ytloom.runtime.dex;

import ytloom.api.CallbackInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Stand-ins for mid-method bridges: record what they get, as {@code (name, values…)}. */
public final class SiteBridges {
	public static final String TYPE = "Lytloom/runtime/dex/SiteBridges;";

	public static final List<List<Object>> calls = new ArrayList<>();

	private SiteBridges() {
	}

	private static void record(Object... values) {
		calls.add(Arrays.asList(values));
	}

	public static int observe(int value, Object self, int x) {
		record("observe", value, x);
		return value;
	}

	public static int quadruple(int v, Object self, int param) {
		record("quadruple", v, param);
		return v * 4;
	}

	public static int observeA(int value, Object self, int a, long b) {
		record("observeA", value, a, b);
		return value;
	}

	public static long add(long x, long y, Object self, int a, long b) {
		record("add", x, y, a, b);
		return x + y;
	}

	public static String concat(String receiver, String arg, Object self, String s) {
		record("concat", receiver, arg, s);
		return receiver.concat(arg);
	}

	public static String mark(String value, Object self, String s) {
		record("mark", value, s);
		return value.concat("?");
	}

	public static int count(int v, Object self, boolean b) {
		record("count", v);
		return v * 2;
	}

	public static int fail(int v, Object self, int param) {
		throw new IllegalStateException("handler");
	}

	public static double scale(long a, double b, Object self, long pa, double pb, int pc) {
		record("scale", a, b, pa, pb, pc);
		return a * b;
	}

	public static long observeWide(long value, Object self, long pa, double pb, int pc) {
		record("observeWide", value, pa, pb, pc);
		return value;
	}

	public static CallbackInfo logSize(Object self) throws ReflectiveOperationException {
		record("logSize", ((List<?>) self.getClass().getField("log").get(null)).size());
		return new CallbackInfo("steps", false);
	}

	public static StringBuilder build(String s, Object self, int n) {
		record("build", s, n);
		return new StringBuilder("y");
	}

	public static int plusTen(int v, Object self, boolean c) {
		record("plusTen", v, c);
		return v + 10;
	}

	public static CallbackInfo afterInit(Object self) throws ReflectiveOperationException {
		record("afterInit", self.getClass().getField("made").get(self));
		return new CallbackInfo("<init>", false);
	}
}
