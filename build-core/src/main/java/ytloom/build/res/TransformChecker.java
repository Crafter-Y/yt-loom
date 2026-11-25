package ytloom.build.res;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import ytloom.build.ApiNames;
import ytloom.build.Problems;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Checks that a {@code @ResourceTransform} is self-contained patch code: it and its nested classes reference only the
 * JDK, the XML APIs, {@code ytloom.api.res} and the classes declaring options, never YouTube classes, mixins or other
 * extension code. Of an option class, the bundle ships only the option fields.
 */
public final class TransformChecker {
	private static final List<String> ALLOWED = List.of("java/", "javax/xml/", "org/w3c/dom/", "org/xml/sax/",
			"ytloom/api/res/");
	/** Within {@link #ALLOWED} but missing on Android, where the managers run transforms. */
	private static final List<String> MISSING_ON_ANDROID = List.of("javax/xml/stream/");
	/** Morphe's patcher refuses bundles with newer class files, since its Android manager cannot load them. */
	public static final int MAX_JAVA = 17;

	private TransformChecker() {
	}

	/** @param projectClasses internal name → class file, for the transform and its nested classes */
	public static void check(String transformClass, Map<String, byte[]> projectClasses, Problems problems) {
		check(transformClass, projectClasses, Set.of(), problems);
	}

	/** @param optionClasses classes declaring options, whose option fields a transform may read */
	public static void check(String transformClass, Map<String, byte[]> projectClasses, Set<String> optionClasses,
			Problems problems) {
		byte[] bytes = projectClasses.get(transformClass);
		if (bytes == null) {
			problems.add("Resource transform " + binary(transformClass) + " is not among the project classes");
			return;
		}
		Shape shape = new Shape();
		new ClassReader(bytes).accept(shape, ClassReader.SKIP_CODE);
		if (!shape.implementsTransformer) {
			problems.add("Resource transform " + binary(transformClass) + " must implement " + binary(ApiNames.RESOURCE_TRANSFORMER));
		}
		if (!shape.publicNoArgCtor) {
			problems.add("Resource transform " + binary(transformClass) + " needs a public no-arg constructor");
		}

		Set<String> visited = new LinkedHashSet<>();
		Deque<String> queue = new ArrayDeque<>(List.of(transformClass));
		while (!queue.isEmpty()) {
			String cls = queue.removeFirst();
			if (!visited.add(cls)) continue;
			byte[] classBytes = projectClasses.get(cls);
			if (classBytes == null) {
				problems.add("Resource transform " + binary(transformClass) + " uses " + binary(cls) + ", which is missing");
				continue;
			}
			int javaVersion = new ClassReader(classBytes).readUnsignedShort(6) - 44;
			if (javaVersion > MAX_JAVA) {
				problems.add("Resource transform class " + binary(cls) + " is compiled for Java " + javaVersion
						+ "; transforms run inside the patcher, which loads Java " + MAX_JAVA + " at most. Compile the"
						+ " project for Java " + MAX_JAVA + " (yt-loom's default; check compileJava's options.release)");
			}
			for (String ref : references(classBytes)) {
				if (ref.equals(transformClass) || ref.equals(cls) || optionClasses.contains(ref)) continue;
				if (ref.startsWith(transformClass + "$")) {
					queue.add(ref);
				} else if (ALLOWED.stream().noneMatch(ref::startsWith) || MISSING_ON_ANDROID.stream().anyMatch(ref::startsWith)) {
					String via = cls.equals(transformClass) ? "" : " (in " + binary(cls) + ")";
					problems.add("Resource transform " + binary(transformClass) + via + " references " + binary(ref)
							+ "; transforms run inside the patcher and may only use the JDK, javax.xml (without"
							+ " javax.xml.stream, which Android lacks), org.w3c.dom, org.xml.sax, ytloom.api.res and option fields");
				}
			}
		}
	}

	/**
	 * Every class a class file uses: supertypes, descriptors, owners, constants, annotations. Nesting attributes
	 * (InnerClasses, NestHost, NestMembers, EnclosingMethod) are skipped: they only say where a class is declared, so
	 * a transform nested in a mixin is not a use of the mixin.
	 */
	private static Set<String> references(byte[] bytes) {
		Set<String> refs = new TreeSet<>();
		Remapper collector = new Remapper(Opcodes.ASM9) {
			@Override
			public String map(String internalName) {
				int start = 0;
				while (start < internalName.length() && internalName.charAt(start) == '[') start++;
				String element = internalName.substring(start);
				if (element.startsWith("L") && element.endsWith(";")) element = element.substring(1, element.length() - 1);
				if (element.length() > 1 || start == 0) refs.add(element);
				return internalName;
			}
		};
		// ClassRemapper only descends into members whose delegate visitor is non-null.
		ClassVisitor remapper = new ClassRemapper(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
				return new MethodVisitor(Opcodes.ASM9) {
				};
			}

			@Override
			public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
				return new FieldVisitor(Opcodes.ASM9) {
				};
			}
		}, collector);
		new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9, remapper) {
			@Override
			public void visitInnerClass(String name, String outerName, String innerName, int access) {
			}

			@Override
			public void visitNestHost(String nestHost) {
			}

			@Override
			public void visitNestMember(String nestMember) {
			}

			@Override
			public void visitOuterClass(String owner, String name, String descriptor) {
			}
		}, 0);
		return refs;
	}

	private static String binary(String internalName) {
		return internalName.replace('/', '.');
	}

	private static final class Shape extends ClassVisitor {
		boolean implementsTransformer;
		boolean publicNoArgCtor;

		Shape() {
			super(Opcodes.ASM9);
		}

		@Override
		public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
			implementsTransformer = interfaces != null && List.of(interfaces).contains(ApiNames.RESOURCE_TRANSFORMER);
		}

		@Override
		public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
			if (name.equals("<init>") && descriptor.equals("()V") && (access & Opcodes.ACC_PUBLIC) != 0) publicNoArgCtor = true;
			return null;
		}
	}
}
