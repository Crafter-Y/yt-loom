package ytloom.runtime.sites;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LiteralTest {
	@Test
	void literalParsing() {
		assertLiteral(Literal.parse("5"), 'I', 5);
		assertLiteral(Literal.parse("-3"), 'I', -3);
		assertLiteral(Literal.parse("0x10"), 'I', 16);
		assertLiteral(Literal.parse("45368273L"), 'J', 45368273L);
		assertLiteral(Literal.parse("1.5f"), 'F', Float.floatToRawIntBits(1.5f));
		assertLiteral(Literal.parse("2.0d"), 'D', Double.doubleToRawLongBits(2.0));
		assertLiteral(Literal.parse("2.0"), 'D', Double.doubleToRawLongBits(2.0));
		assertLiteral(Literal.parse("true"), 'Z', 1);
		assertLiteral(Literal.parse("false"), 'Z', 0);
		Literal text = Literal.parse("\"x\"");
		assertEquals('S', text.type());
		assertEquals("x", text.text());
	}

	@Test
	void malformedLiteralIsRejected() {
		assertThrows(IllegalArgumentException.class, () -> Literal.parse("abc"));
	}

	static void assertLiteral(Literal literal, char type, long bits) {
		assertEquals(type, literal.type());
		assertEquals(bits, literal.bits());
	}
}
