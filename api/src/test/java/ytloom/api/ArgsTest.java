package ytloom.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArgsTest {
	@Test
	void getAndSet() {
		Args args = new Args("JZ", 5L, false);
		assertEquals(2, args.size());
		assertEquals(5L, (long) args.get(0));
		args.set(1, true);
		assertEquals(true, args.get(1));
	}

	@Test
	void setRejectsWrongType() {
		Args args = new Args("JZ", 5L, false);
		ClassCastException e = assertThrows(ClassCastException.class, () -> args.set(0, 5));
		assertTrue(e.getMessage().contains("0"), e.getMessage());
	}
}
