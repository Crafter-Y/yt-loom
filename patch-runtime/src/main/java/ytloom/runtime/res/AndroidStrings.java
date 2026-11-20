package ytloom.runtime.res;

/**
 * Escaping of string resource text as aapt2 reads it. XML escaping ({@code &}, {@code <}) is the DOM serializer's
 * job; this covers the backslash escapes and quoting on top of it.
 */
public final class AndroidStrings {
	private AndroidStrings() {
	}

	/**
	 * Text → resource value: backslash, quotes, newline and tab escaped, and a leading {@code @} or {@code ?}. Text whose
	 * whitespace aapt2 would collapse or trim (leading, trailing or repeated) is wrapped in double quotes.
	 */
	public static String escape(String text) {
		boolean quote = needsQuotes(text);
		StringBuilder out = new StringBuilder(text.length() + 8);
		if (quote) out.append('"');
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
		if (quote) out.append('"');
		return out.toString();
	}

	private static boolean needsQuotes(String text) {
		if (text.isEmpty()) return false;
		if (text.charAt(0) == ' ' || text.charAt(text.length() - 1) == ' ') return true;
		return text.contains("  ");
	}

	/**
	 * Resource value → text, as aapt2 reads it: resolves backslash escapes (including {@code \\uXXXX}), drops unescaped
	 * quotes, and outside quotes collapses whitespace runs to one space and trims the ends.
	 */
	public static String unescape(String value) {
		StringBuilder out = new StringBuilder(value.length());
		boolean quoted = false;
		boolean pendingSpace = false;
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c == '"') {
				quoted = !quoted;
				continue;
			}
			if (!quoted && Character.isWhitespace(c)) {
				pendingSpace = out.length() > 0;
				continue;
			}
			if (pendingSpace) {
				out.append(' ');
				pendingSpace = false;
			}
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
