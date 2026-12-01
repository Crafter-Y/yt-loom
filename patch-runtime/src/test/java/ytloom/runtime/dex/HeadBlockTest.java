package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HeadBlockTest {
	private static final String CALLBACK = "Lytloom/p/x/api/CallbackInfo;";

	private static MutableMethodImplementation withCancellableBlock() {
		MutableMethodImplementation impl = new MutableMethodImplementation(2);
		impl.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
		new HeadBlock(new ImmutableMethodReference("Lb/Bridge;", "inject$0", List.of("La;"), CALLBACK), true, CALLBACK)
				.insert(impl, 1, "V");
		return impl;
	}

	@Test
	void parsesACancellableBlock() {
		List<HeadBlock> blocks = new ArrayList<>();
		int end = HeadBlock.parse(withCancellableBlock().getInstructions(), blocks);
		assertEquals(6, end);
		assertEquals(1, blocks.size());
		assertTrue(blocks.get(0).cancellable);
		assertEquals(CALLBACK, blocks.get(0).callbackType);
	}

	@Test
	void changedCancelCheckFails() {
		MutableMethodImplementation impl = withCancellableBlock();
		impl.replaceInstruction(3, new BuilderInstruction10x(Opcode.NOP));
		IllegalStateException e = assertThrows(IllegalStateException.class,
				() -> HeadBlock.parse(impl.getInstructions(), new ArrayList<>()));
		assertTrue(e.getMessage().contains("MOVE_RESULT"), e.getMessage());
	}
}
