package ytloom.gradle.jar;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Makes every class, field, method and inner-class entry of a jar public, so project code compiles against private and
 * package-private YouTube members (a blanket access widener; the patch adds matching access at patch time). Fields of
 * classes also lose {@code final}, so mixins can write them; other flags stay. Output is deterministic: sorted entries,
 * fixed timestamps.
 */
public final class Publicizer {
	/** Changes whenever the output changes, so cached jars of an older publicizer are rebuilt. */
	static final int FORMAT = 2;

	/** Same constant time Gradle (and yt-re's named-jar library) use for reproducible archives. */
	static final LocalDateTime FIXED_TIME = LocalDateTime.of(1980, 2, 1, 0, 0);

	private Publicizer() {
	}

	public static void publicize(Path inputJar, Path outputJar) throws IOException {
		try (ZipFile zip = new ZipFile(inputJar.toFile());
			 OutputStream out = Files.newOutputStream(outputJar);
			 ZipOutputStream zipOut = new ZipOutputStream(out)) {
			List<String> names = new ArrayList<>();
			for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
				ZipEntry entry = e.nextElement();
				if (!entry.isDirectory()) names.add(entry.getName());
			}
			Collections.sort(names);
			for (String name : names) {
				byte[] bytes;
				try (InputStream in = zip.getInputStream(zip.getEntry(name))) {
					bytes = in.readAllBytes();
				}
				if (name.endsWith(".class")) bytes = publicizeClass(bytes);
				ZipEntry entry = new ZipEntry(name);
				entry.setTimeLocal(FIXED_TIME);
				zipOut.putNextEntry(entry);
				zipOut.write(bytes);
				zipOut.closeEntry();
			}
		}
	}

	static int open(int access) {
		return (access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC;
	}

	static byte[] publicizeClass(byte[] bytes) {
		ClassReader reader = new ClassReader(bytes);
		ClassWriter writer = new ClassWriter(reader, 0);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			boolean isInterface;

			@Override
			public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
				isInterface = (access & Opcodes.ACC_INTERFACE) != 0;
				super.visit(version, open(access), name, signature, superName, interfaces);
			}

			@Override
			public void visitInnerClass(String name, String outerName, String innerName, int access) {
				super.visitInnerClass(name, outerName, innerName, open(access));
			}

			@Override
			public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
				return super.visitField(isInterface ? open(access) : open(access) & ~Opcodes.ACC_FINAL, name, descriptor, signature, value);
			}

			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
				return super.visitMethod(open(access), name, descriptor, signature, exceptions);
			}
		}, 0);
		return writer.toByteArray();
	}
}
