package ytloom.gradle.jar;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PublicizerTest {
	@TempDir
	Path tmp;

	@Test
	void makesEverythingPublicAndFieldsWritable() throws Exception {
		Path in = tmp.resolve("in.jar");
		try (OutputStream out = Files.newOutputStream(in); ZipOutputStream zip = new ZipOutputStream(out)) {
			zip.putNextEntry(new ZipEntry("com/example/Outer.class"));
			zip.write(outerClass());
			zip.putNextEntry(new ZipEntry("com/example/Outer$Nested.class"));
			zip.write(nestedClass());
			zip.putNextEntry(new ZipEntry("META-INF/x.txt"));
			zip.write(new byte[]{42});
		}
		Path out = tmp.resolve("out.jar");
		Publicizer.publicize(in, out);

		Map<String, Integer> access = new LinkedHashMap<>();
		try (ZipFile zip = new ZipFile(out.toFile())) {
			for (String name : new String[]{"com/example/Outer.class", "com/example/Outer$Nested.class"}) {
				try (InputStream stream = zip.getInputStream(zip.getEntry(name))) {
					new ClassReader(stream).accept(new ClassVisitor(Opcodes.ASM9) {
						@Override
						public void visit(int version, int acc, String n, String signature, String superName, String[] interfaces) {
							access.put("class " + n, acc);
						}

						@Override
						public void visitInnerClass(String n, String outerName, String innerName, int acc) {
							access.put("inner " + n + " in " + name, acc);
						}

						@Override
						public FieldVisitor visitField(int acc, String n, String descriptor, String signature, Object value) {
							access.put("field " + n, acc);
							return null;
						}

						@Override
						public MethodVisitor visitMethod(int acc, String n, String descriptor, String signature, String[] exceptions) {
							access.put("method " + n, acc);
							return null;
						}
					}, 0);
				}
			}
			assertArrayEquals(new byte[]{42}, zip.getInputStream(zip.getEntry("META-INF/x.txt")).readAllBytes());
		}

		assertFalse(access.isEmpty());
		access.forEach((what, acc) -> {
			assertTrue((acc & Opcodes.ACC_PUBLIC) != 0, what + " not public");
			assertEquals(0, acc & (Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED), what + " still private/protected");
		});
		assertTrue((access.get("method locked") & Opcodes.ACC_FINAL) != 0, "final method lost final");
		assertTrue((access.get("class com/example/Outer") & Opcodes.ACC_FINAL) != 0, "final class lost final");
		assertEquals(0, access.get("field fixed") & Opcodes.ACC_FINAL, "final field kept final");
		assertTrue(access.containsKey("inner com/example/Outer$Nested in com/example/Outer.class"));
		assertTrue(access.containsKey("field secret"));
		assertTrue(access.containsKey("method helper"));
	}

	private static byte[] outerClass() {
		ClassWriter cw = new ClassWriter(0);
		cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, "com/example/Outer", null, "java/lang/Object", null);
		cw.visitInnerClass("com/example/Outer$Nested", "com/example/Outer", "Nested", Opcodes.ACC_STATIC);
		cw.visitField(Opcodes.ACC_PRIVATE, "secret", "I", null, null).visitEnd();
		cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "fixed", "I", null, null).visitEnd();
		emptyMethod(cw, Opcodes.ACC_PROTECTED, "helper");
		emptyMethod(cw, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, "locked");
		cw.visitEnd();
		return cw.toByteArray();
	}

	private static byte[] nestedClass() {
		ClassWriter cw = new ClassWriter(0);
		cw.visit(Opcodes.V1_8, Opcodes.ACC_SUPER, "com/example/Outer$Nested", null, "java/lang/Object", null);
		cw.visitInnerClass("com/example/Outer$Nested", "com/example/Outer", "Nested", Opcodes.ACC_STATIC);
		cw.visitEnd();
		return cw.toByteArray();
	}

	private static void emptyMethod(ClassWriter cw, int access, String name) {
		MethodVisitor mv = cw.visitMethod(access, name, "()V", null, null);
		mv.visitCode();
		mv.visitInsn(Opcodes.RETURN);
		mv.visitMaxs(0, 1);
		mv.visitEnd();
	}

	@Test
	void interfaceFieldsKeepFinal() throws Exception {
		ClassWriter cw = new ClassWriter(0);
		cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, "com/example/Constants", null, "java/lang/Object", null);
		cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "LIMIT", "I", null, 3).visitEnd();
		cw.visitEnd();
		int[] fieldAccess = new int[1];
		new ClassReader(Publicizer.publicizeClass(cw.toByteArray())).accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public FieldVisitor visitField(int acc, String n, String descriptor, String signature, Object value) {
				fieldAccess[0] = acc;
				return null;
			}
		}, 0);
		assertTrue((fieldAccess[0] & Opcodes.ACC_FINAL) != 0);
	}
}
