package ytloom.build.model;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads {@code @Mixin}, {@code @Inject}, {@code @Patch} and {@code @ResourceTransform} from compiled classes (folders or jars) with ASM. */
public final class ModelReader {
	static final String MIXIN = "Lytloom/api/Mixin;";
	static final String INJECT = "Lytloom/api/Inject;";
	static final String PATCH = "Lytloom/api/Patch;";
	static final String TRANSFORM = "Lytloom/api/res/ResourceTransform;";
	static final String TRANSFORMER = "ytloom/api/res/ResourceTransformer";

	private ModelReader() {
	}

	public static ProjectModel read(List<Path> classRoots) {
		List<MixinDecl> mixins = new ArrayList<>();
		List<PatchDecl> patches = new ArrayList<>();
		List<TransformDecl> transforms = new ArrayList<>();
		Set<String> classes = new TreeSet<>();
		for (Path root : classRoots) {
			forEachClass(root, bytes -> {
				Collector collector = new Collector();
				new ClassReader(bytes).accept(collector, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
				classes.add(collector.name);
				if (collector.mixin != null) mixins.add(collector.mixinDecl());
				if (collector.patch != null) patches.add(collector.patchDecl());
				if (collector.transform) transforms.add(collector.transformDecl());
			});
		}
		mixins.sort(Comparator.comparing(MixinDecl::className));
		patches.sort(Comparator.comparing(PatchDecl::className));
		transforms.sort(Comparator.comparing(TransformDecl::className));
		return new ProjectModel(List.copyOf(mixins), List.copyOf(patches), Set.copyOf(classes), List.copyOf(transforms));
	}

	public interface ClassConsumer {
		void accept(byte[] bytes) throws IOException;
	}

	/** Visits every {@code .class} under a folder or in a jar, in a stable order. */
	public static void forEachClass(Path root, ClassConsumer consumer) {
		try {
			if (Files.isDirectory(root)) {
				List<Path> files;
				try (Stream<Path> walk = Files.walk(root)) {
					files = walk.filter(p -> p.toString().endsWith(".class") && !p.getFileName().toString().equals("module-info.class")).sorted().toList();
				}
				for (Path file : files) consumer.accept(Files.readAllBytes(file));
			} else if (Files.isRegularFile(root)) {
				try (ZipFile zip = new ZipFile(root.toFile())) {
					List<? extends ZipEntry> entries = zip.stream().filter(e -> e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/") && !e.getName().endsWith("module-info.class"))
							.sorted(Comparator.comparing(ZipEntry::getName)).toList();
					for (ZipEntry entry : entries) {
						try (var in = zip.getInputStream(entry)) {
							consumer.accept(in.readAllBytes());
						}
					}
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read classes from " + root, e);
		}
	}

	/** Values of one annotation. */
	private static final class Values extends AnnotationVisitor {
		final List<String> classes = new ArrayList<>();
		final List<String> strings = new ArrayList<>();
		final List<String> versions = new ArrayList<>();
		final List<String> include = new ArrayList<>();
		final List<String> dependsOn = new ArrayList<>();
		String method;
		String name;
		String description = "";
		String at;
		boolean cancellable;

		Values() {
			super(Opcodes.ASM9);
		}

		@Override
		public void visit(String key, Object value) {
			switch (key) {
				case "method" -> method = (String) value;
				case "name" -> name = (String) value;
				case "description" -> description = (String) value;
				case "cancellable" -> cancellable = (Boolean) value;
				default -> {
				}
			}
		}

		@Override
		public AnnotationVisitor visitAnnotation(String key, String descriptor) {
			if (!key.equals("at")) return null;
			return new AnnotationVisitor(Opcodes.ASM9) {
				@Override
				public void visit(String k, Object value) {
					if (k.equals("value")) at = (String) value;
				}
			};
		}

		@Override
		public AnnotationVisitor visitArray(String key) {
			List<String> target = switch (key) {
				case "value" -> classes;
				case "targets" -> strings;
				case "versions" -> versions;
				case "include" -> include;
				case "dependsOn" -> dependsOn;
				default -> null;
			};
			if (target == null) return null;
			return new AnnotationVisitor(Opcodes.ASM9) {
				@Override
				public void visit(String k, Object value) {
					target.add(value instanceof Type type ? type.getInternalName() : (String) value);
				}
			};
		}
	}

	private static final class Collector extends ClassVisitor {
		String name;
		Values mixin;
		Values patch;
		boolean transform;
		boolean implementsTransformer;
		final List<InjectDecl> injects = new ArrayList<>();
		final Set<String> publicCtors = new LinkedHashSet<>();

		Collector() {
			super(Opcodes.ASM9);
		}

		@Override
		public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
			this.name = name;
			implementsTransformer = interfaces != null && List.of(interfaces).contains(TRANSFORMER);
		}

		@Override
		public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
			if (descriptor.equals(MIXIN)) return mixin = new Values();
			if (descriptor.equals(PATCH)) return patch = new Values();
			if (descriptor.equals(TRANSFORM)) transform = true;
			return null;
		}

		@Override
		public MethodVisitor visitMethod(int access, String methodName, String descriptor, String signature, String[] exceptions) {
			if (methodName.equals("<init>") && (access & Opcodes.ACC_PUBLIC) != 0) publicCtors.add(descriptor);
			return new MethodVisitor(Opcodes.ASM9) {
				@Override
				public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
					if (!annotation.equals(INJECT)) return null;
					Values values = new Values();
					return new AnnotationVisitor(Opcodes.ASM9, values) {
						@Override
						public void visitEnd() {
							injects.add(new InjectDecl(methodName, descriptor, access, values.method, values.at,
									values.cancellable, List.copyOf(values.versions)));
						}
					};
				}
			};
		}

		MixinDecl mixinDecl() {
			return new MixinDecl(name, List.copyOf(mixin.classes), List.copyOf(mixin.strings), List.copyOf(mixin.versions),
					List.copyOf(injects), Set.copyOf(publicCtors));
		}

		TransformDecl transformDecl() {
			return new TransformDecl(name, implementsTransformer, publicCtors.contains("()V"));
		}

		PatchDecl patchDecl() {
			return new PatchDecl(name, patch.name, patch.description, List.copyOf(patch.include), List.copyOf(patch.dependsOn));
		}
	}
}
