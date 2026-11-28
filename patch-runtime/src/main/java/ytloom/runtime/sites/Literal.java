package ytloom.runtime.sites;

/** A constant written as a Java literal: {@code 5}, {@code 45368273L}, {@code 1.5f}, {@code 2.0d}, {@code true}, {@code "text"}. */
public final class Literal {
	private final char type;
	private final long bits;
	private final String text;

	private Literal(char type, long bits, String text) {
		this.type = type;
		this.bits = bits;
		this.text = text;
	}

	public static Literal parse(String s) {
		String v = s.trim();
		try {
			if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) return new Literal('S', 0, v.substring(1, v.length() - 1));
			if (v.equals("true") || v.equals("false")) return new Literal('Z', v.equals("true") ? 1 : 0, null);
			char last = Character.toLowerCase(v.charAt(v.length() - 1));
			String body = v.substring(0, v.length() - 1);
			if (last == 'l') return new Literal('J', Long.decode(body), null);
			if (last == 'f' && !isHex(v)) return new Literal('F', Float.floatToRawIntBits(Float.parseFloat(body)), null);
			if (last == 'd' && !isHex(v)) return new Literal('D', Double.doubleToRawLongBits(Double.parseDouble(body)), null);
			if (!isHex(v) && (v.contains(".") || v.contains("e") || v.contains("E"))) {
				return new Literal('D', Double.doubleToRawLongBits(Double.parseDouble(v)), null);
			}
			return new Literal('I', Integer.decode(v), null);
		} catch (RuntimeException e) {
			throw new IllegalArgumentException("not a Java literal: " + s, e);
		}
	}

	private static boolean isHex(String v) {
		return v.startsWith("0x") || v.startsWith("0X") || v.startsWith("-0x") || v.startsWith("-0X");
	}

	/** {@code I}, {@code J}, {@code F}, {@code D}, {@code Z}, or {@code S} for a string. */
	public char type() {
		return type;
	}

	/** The value as dex stores it: the number, or the raw bits of a float or double. */
	public long bits() {
		return bits;
	}

	public String text() {
		return text;
	}

	public boolean isWide() {
		return type == 'J' || type == 'D';
	}
}
