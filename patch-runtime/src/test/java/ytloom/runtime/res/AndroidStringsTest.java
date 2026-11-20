package ytloom.runtime.res;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AndroidStringsTest {
	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '`', value = {
			"It's | It\\'s",
			"say \"hi\" | say \\\"hi\\\"",
			"back\\slash | back\\\\slash",
			"@x | \\@x",
			"?x | \\?x",
			"a@b | a@b",
	})
	void escapeRoundTrip(String text, String escaped) {
		assertEquals(escaped, AndroidStrings.escape(text));
		assertEquals(text, AndroidStrings.unescape(escaped));
	}

	@Test
	void newlineAndTab() {
		assertEquals("a\\nb\\tc", AndroidStrings.escape("a\nb\tc"));
		assertEquals("a\nb\tc", AndroidStrings.unescape("a\\nb\\tc"));
	}

	@Test
	void unescapeCollapsesWhitespaceOutsideQuotes() {
		assertEquals("a b", AndroidStrings.unescape("  a \n  b "));
		assertEquals("  a  ", AndroidStrings.unescape("\"  a  \""));
		assertEquals("\"  a  \"", AndroidStrings.escape("  a  "));
	}

	@Test
	void unescapeDropsQuotesAndReadsUnicode() {
		assertEquals("Don't  stop é", AndroidStrings.unescape("\"Don't  stop\" \\u00e9"));
	}
}
