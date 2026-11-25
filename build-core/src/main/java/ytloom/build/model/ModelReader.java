package ytloom.build.model;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import ytloom.build.ApiNames;
import ytloom.build.ClassFiles;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Reads {@code @Mixin}, {@code @Inject}, {@code @Patch} and {@code @ResourceTransform} from compiled classes (folders or jars) with ASM. */
public final class ModelReader {
	private ModelReader() {
	}

	public static ProjectModel read(List<Path> classRoots) {
		List<MixinDecl> mixins = new ArrayList<>();
		List<PatchDecl> patches = new ArrayList<>();
		List<TransformDecl> transforms = new ArrayList<>();
		for (Path root : classRoots) {
			ClassFiles.forEach(root, bytes -> {
				Collector collector = new Collector();
				new ClassReader(bytes).accept(collector, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
				if (collector.mixin != null) mixins.add(collector.mixinDecl());
				if (collector.patch != null) patches.add(collector.patchDecl());
				if (collector.transform) transforms.add(collector.transformDecl());
			});
		}
		mixins.sort(Comparator.comparing(MixinDecl::className));
		patches.sort(Comparator.comparing(PatchDecl::className));
		transforms.sort(Comparator.comparing(TransformDecl::className));
		return new ProjectModel(List.copyOf(mixins), List.copyOf(patches), List.copyOf(transforms));
	}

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
		final List<InjectDecl> injects = new ArrayList<>();
		final Set<String> publicCtors = new LinkedHashSet<>();

		Collector() {
			super(Opcodes.ASM9);
		}

		@Override
		public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
			this.name = name;
		}

		@Override
		public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
			if (descriptor.equals(ApiNames.MIXIN_DESC)) return mixin = new Values();
			if (descriptor.equals(ApiNames.PATCH_DESC)) return patch = new Values();
			if (descriptor.equals(ApiNames.TRANSFORM_DESC)) transform = true;
			return null;
		}

		@Override
		public MethodVisitor visitMethod(int access, String methodName, String descriptor, String signature, String[] exceptions) {
			if (methodName.equals("<init>") && (access & Opcodes.ACC_PUBLIC) != 0) publicCtors.add(descriptor);
			return new MethodVisitor(Opcodes.ASM9) {
				Values inject;
				String cancelCall;

				@Override
				public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
					if (!annotation.equals(ApiNames.INJECT_DESC)) return null;
					return inject = new Values();
				}

				@Override
				public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
					if (cancelCall == null && isCancelCall(owner, name, desc)) cancelCall = name;
				}

				@Override
				public void visitEnd() {
					if (inject == null) return;
					injects.add(new InjectDecl(methodName, descriptor, access, inject.method, inject.at,
							inject.cancellable, List.copyOf(inject.versions), cancelCall));
				}
			};
		}

		private static boolean isCancelCall(String owner, String name, String desc) {
			boolean callback = owner.equals(ApiNames.CALLBACK_INFO) || owner.equals(ApiNames.CALLBACK_RETURNABLE);
			return callback && (name.equals("cancel") && desc.equals("()V")
					|| name.equals("setReturnValue") && desc.equals("(Ljava/lang/Object;)V"));
		}

		MixinDecl mixinDecl() {
			return new MixinDecl(name, List.copyOf(mixin.classes), List.copyOf(mixin.strings), List.copyOf(mixin.versions),
					List.copyOf(injects), Set.copyOf(publicCtors));
		}

		TransformDecl transformDecl() {
			return new TransformDecl(name);
		}

		PatchDecl patchDecl() {
			return new PatchDecl(name, patch.name, patch.description, List.copyOf(patch.include), List.copyOf(patch.dependsOn));
		}
	}
}
