package ytloom.runtime;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The patch runtime also runs inside the Android managers, down to Android 8 (API 26). JDK methods added after that
 * which D8 does not backport would fail there with NoSuchMethodError, though every JVM test passes.
 */
class AndroidApiTest {
	/** Methods missing on API 26 and not backported by D8 (checked with r8's BackportedMethodList --min-api 26). */
	private static final Set<String> MISSING_ON_API_26 = Set.of(
			"java/io/InputStream.readAllBytes", "java/io/InputStream.readNBytes", "java/io/InputStream.transferTo",
			"java/io/InputStream.nullInputStream", "java/io/OutputStream.nullOutputStream", "java/io/Reader.transferTo",
			"java/nio/file/Files.readString", "java/nio/file/Files.writeString", "java/nio/file/Path.of");

	@Test
	void usesNoMethodsMissingOnAndroid8() throws Exception {
		Path classes = Path.of(LoomPatchRuntime.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		List<String> found = new ArrayList<>();
		try (Stream<Path> walk = Files.walk(classes)) {
			for (Path file : walk.filter(p -> p.toString().endsWith(".class")).toList()) {
				scan(file, found);
			}
		}
		assertEquals(List.of(), found);
	}

	private static void scan(Path file, List<String> found) throws IOException {
		ClassReader reader = new ClassReader(Files.readAllBytes(file));
		reader.accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
				return new MethodVisitor(Opcodes.ASM9) {
					@Override
					public void visitMethodInsn(int opcode, String owner, String method, String desc, boolean isInterface) {
						if (MISSING_ON_API_26.contains(owner + "." + method)) {
							found.add(reader.getClassName() + "." + name + " calls " + owner + "." + method);
						}
					}
				};
			}
		}, 0);
	}
}
