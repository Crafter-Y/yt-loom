package ytloom.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CallbackInfoTest {
	@Test
	void cancelOnNonCancellableThrowsNamingTarget() {
		CallbackInfo ci = new CallbackInfo("play", false);
		IllegalStateException e = assertThrows(IllegalStateException.class, ci::cancel);
		assertTrue(e.getMessage().contains("play"), e.getMessage());
		assertFalse(ci.isCancelled());
	}

	@Test
	void cancelMarksCancelled() {
		CallbackInfo ci = new CallbackInfo("play", true);
		assertEquals("play", ci.getId());
		assertFalse(ci.isCancelled());
		ci.cancel();
		assertTrue(ci.isCancelled());
	}

	@Test
	void setReturnValueCancels() {
		CallbackInfoReturnable<String> ci = new CallbackInfoReturnable<>("name", true);
		ci.setReturnValue("x");
		assertTrue(ci.isCancelled());
		assertEquals("x", ci.getReturnValue());
	}

	@Test
	void setReturnValueOnNonCancellableThrows() {
		assertThrows(IllegalStateException.class, () -> new CallbackInfoReturnable<String>("name", false).setReturnValue("x"));
	}

	@Test
	void unboxedGettersReturnDefaultsWhenUnset() {
		CallbackInfoReturnable<Object> ci = new CallbackInfoReturnable<>("volume", true);
		ci.cancel();
		assertEquals(0, ci.getReturnValueI());
		assertFalse(ci.getReturnValueZ());
		assertEquals(0L, ci.getReturnValueJ());
		assertEquals(0.0, ci.getReturnValueD());
		assertEquals(0.0f, ci.getReturnValueF());
		assertEquals((byte) 0, ci.getReturnValueB());
		assertEquals((char) 0, ci.getReturnValueC());
		assertEquals((short) 0, ci.getReturnValueS());
		assertNull(ci.getReturnValue());
	}

	@Test
	void unboxedGettersReturnSetValue() {
		CallbackInfoReturnable<Integer> ci = new CallbackInfoReturnable<>("volume", true);
		ci.setReturnValue(5);
		assertEquals(5, ci.getReturnValueI());
		CallbackInfoReturnable<Boolean> z = new CallbackInfoReturnable<>("isAd", true);
		z.setReturnValue(true);
		assertTrue(z.getReturnValueZ());
	}

	@Test
	void returnableStartsWithTheReturnedValueUncancelled() {
		CallbackInfoReturnable<Integer> ci = new CallbackInfoReturnable<>("volume", true, 3);
		assertEquals(3, ci.getReturnValue());
		assertEquals(3, ci.getReturnValueI());
		assertFalse(ci.isCancelled());
	}
}
