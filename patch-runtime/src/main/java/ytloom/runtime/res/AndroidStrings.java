package ytloom.runtime.res;

/**
 * Escaping of string resource text as aapt2 reads it. XML escaping ({@code &}, {@code <}) is the DOM serializer's
 * job; this covers the backslash escapes and quoting on top of it.
 */
public final class AndroidStrings {
	private AndroidStrings() {
	}

	/** Text → resource value: backslash, quotes, newline and tab escaped, and a leading {@code @} or {@code ?}. */
	public static String escape(String text) {
		StringBuilder out = new StringBuilder(text.length() + 8);
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			switch (c) {
				case '\\':
					out.append("\\\\");
					break;
				case '\'':
					out.append("\\'");
					break;
				case '"':
					out.append("\\\"");
					break;
				case '\n':
					out.append("\\n");
					break;
				case '\t':
					out.append("\\t");
					break;
				case '@':
				case '?':
					if (i == 0) out.append('\\');
					out.append(c);
					break;
				default:
					out.append(c);
			}
		}
		return out.toString();
	}

	/** Resource value → text: resolves backslash escapes (including {@code \\uXXXX}) and drops unescaped quotes. */
	public static String unescape(String value) {
		StringBuilder out = new StringBuilder(value.length());
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c == '"') continue;
			if (c != '\\' || i + 1 == value.length()) {
				out.append(c);
				continue;
			}
			char e = value.charAt(++i);
			if (e == 'n') {
				out.append('\n');
			} else if (e == 't') {
				out.append('\t');
			} else if (e == 'u' && isHex(value, i + 1)) {
				out.append((char) Integer.parseInt(value.substring(i + 1, i + 5), 16));
				i += 4;
			} else {
				out.append(e);
			}
		}
		return out.toString();
	}

	private static boolean isHex(String s, int from) {
		if (from + 4 > s.length()) return false;
		for (int i = from; i < from + 4; i++) {
			if (Character.digit(s.charAt(i), 16) < 0) return false;
		}
		return true;
	}
}
