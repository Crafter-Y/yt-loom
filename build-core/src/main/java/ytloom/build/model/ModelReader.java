package ytloom.build.model;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import ytloom.build.ApiNames;
import ytloom.build.ClassFiles;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Reads {@code @Mixin}, {@code @Inject}, {@code @Patch}, {@code @ResourceTransform} and {@code @Option} from compiled
 * classes (folders or jars) with ASM.
 */
public final class ModelReader {
	private ModelReader() {
	}

	public static ProjectModel read(List<Path> classRoots) {
		List<MixinDecl> mixins = new ArrayList<>();
		List<PatchDecl> patches = new ArrayList<>();
		List<TransformDecl> transforms = new ArrayList<>();
		List<OptionDecl> options = new ArrayList<>();
		for (Path root : classRoots) {
			ClassFiles.forEach(root, bytes -> {
				Collector collector = new Collector();
				new ClassReader(bytes).accept(collector, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
				if (collector.mixin != null) mixins.add(collector.mixinDecl());
				if (collector.patch != null) patches.add(collector.patchDecl());
				if (collector.transform) transforms.add(collector.transformDecl());
				options.addAll(collector.optionDecls());
			});
		}
		mixins.sort(Comparator.comparing(MixinDecl::className));
		patches.sort(Comparator.comparing(PatchDecl::className));
		transforms.sort(Comparator.comparing(TransformDecl::className));
		options.sort(Comparator.comparing(OptionDecl::className).thenComparing(OptionDecl::field));
		return new ProjectModel(List.copyOf(mixins), List.copyOf(patches), List.copyOf(transforms), List.copyOf(options));
	}

	private static final class Values extends AnnotationVisitor {
		final List<String> classes = new ArrayList<>();
		final List<String> strings = new ArrayList<>();
		final List<String> versions = new ArrayList<>();
		final List<String> include = new ArrayList<>();
		final List<String> dependsOn = new ArrayList<>();
		final List<String> implement = new ArrayList<>();
		String method;
		String name;
		String description = "";
		AtDecl at;
		AtDecl sliceFrom;
		AtDecl sliceTo;
		String key = "";
		String title = "";
		boolean cancellable;
		boolean required;
		int index = -1;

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
				case "key" -> this.key = (String) value;
				case "title" -> title = (String) value;
				case "required" -> required = (Boolean) value;
				case "index" -> index = (Integer) value;
				default -> {
				}
			}
		}

		@Override
		public AnnotationVisitor visitAnnotation(String key, String descriptor) {
			if (key.equals("at")) return new AtValues(decl -> at = decl);
			if (!key.equals("slice")) return null;
			return new AnnotationVisitor(Opcodes.ASM9) {
				@Override
				public AnnotationVisitor visitAnnotation(String k, String d) {
					if (k.equals("from")) return new AtValues(decl -> sliceFrom = decl);
					if (k.equals("to")) return new AtValues(decl -> sliceTo = decl);
					return null;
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
				case "implement" -> implement;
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

	/** One {@code @At}; unset attributes keep the annotation's defaults. */
	private static final class AtValues extends AnnotationVisitor {
		final Consumer<AtDecl> done;
		String point;
		String target;
		int opcode;
		String constant;
		int ordinal = -1;
		String shift = "BEFORE";

		AtValues(Consumer<AtDecl> done) {
			super(Opcodes.ASM9);
			this.done = done;
		}

		@Override
		public void visit(String key, Object value) {
			switch (key) {
				case "value" -> point = (String) value;
				case "target" -> target = ((String) value).isEmpty() ? null : (String) value;
				case "opcode" -> opcode = (Integer) value;
				case "constant" -> constant = ((String) value).isEmpty() ? null : (String) value;
				case "ordinal" -> ordinal = (Integer) value;
				default -> {
				}
			}
		}

		@Override
		public void visitEnum(String key, String descriptor, String value) {
			if (key.equals("shift")) shift = value;
		}

		@Override
		public void visitEnd() {
			done.accept(new AtDecl(point, target, opcode, constant, ordinal, shift));
		}
	}

	/** An {@code @Option} field while its class is read. */
	private static final class OptionField {
		final int access;
		final String desc;
		final Values values = new Values();
		/** The ConstantValue attribute, which only {@code static final} constants have. */
		final Object constantValue;
		Object assigned;
		boolean constantInit = true;

		OptionField(int access, String desc, Object constantValue) {
			this.access = access;
			this.desc = desc;
			this.constantValue = constantValue;
		}

		/** javac pushes booleans as ints; a field nothing assigns has its type's zero. */
		Object defaultValue() {
			Object value = assigned != null ? assigned : constantValue;
			return switch (desc) {
				case "Z" -> value != null && value instanceof Integer i && i != 0;
				case "I" -> value != null ? value : 0;
				case "J" -> value != null ? value : 0L;
				default -> value;
			};
		}
	}

	private static final class Collector extends ClassVisitor {
		String name;
		Values mixin;
		Values patch;
		String ifOption;
		boolean transform;
		final List<InjectorDecl> injects = new ArrayList<>();
		final Set<String> publicCtors = new LinkedHashSet<>();
		final Map<String, OptionField> options = new LinkedHashMap<>();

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
			if (descriptor.equals(ApiNames.IF_OPTION_DESC)) return valueOf(key -> ifOption = key);
			return null;
		}

		@Override
		public FieldVisitor visitField(int access, String fieldName, String descriptor, String signature, Object value) {
			return new FieldVisitor(Opcodes.ASM9) {
				@Override
				public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
					if (!annotation.equals(ApiNames.OPTION_DESC)) return null;
					OptionField option = new OptionField(access, descriptor, value);
					options.put(fieldName, option);
					return option.values;
				}
			};
		}

		@Override
		public MethodVisitor visitMethod(int access, String methodName, String descriptor, String signature, String[] exceptions) {
			Map<Integer, String> shareNames = new TreeMap<>();
			if (methodName.equals("<init>") && (access & Opcodes.ACC_PUBLIC) != 0) publicCtors.add(descriptor);
			if (methodName.equals("<clinit>")) return new InitializerReader();
			return new MethodVisitor(Opcodes.ASM9) {
				Values inject;
				InjectorKind kind;
				String cancelCall;
				String handlerIfOption;

				@Override
				public AnnotationVisitor visitAnnotation(String annotation, boolean visible) {
					if (annotation.equals(ApiNames.IF_OPTION_DESC)) return valueOf(key -> handlerIfOption = key);
					InjectorKind k = ApiNames.INJECTORS.get(annotation);
					if (k == null) return null;
					kind = k;
					return inject = new Values();
				}

				@Override
				public AnnotationVisitor visitParameterAnnotation(int parameter, String annotation, boolean visible) {
					if (!annotation.equals(ApiNames.SHARE_DESC)) return null;
					return new AnnotationVisitor(Opcodes.ASM9) {
						@Override
						public void visit(String key, Object value) {
							if (key.equals("value")) shareNames.put(parameter, (String) value);
						}
					};
				}

				@Override
				public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
					if (cancelCall == null && isCancelCall(owner, name, desc)) cancelCall = name;
				}

				@Override
				public void visitEnd() {
					if (inject == null) return;
					injects.add(new InjectorDecl(methodName, descriptor, access, kind, inject.method,
							inject.at != null ? inject.at : AtDecl.HEAD, inject.sliceFrom != null ? inject.sliceFrom : AtDecl.HEAD,
							inject.sliceTo != null ? inject.sliceTo : AtDecl.TAIL, inject.cancellable, List.copyOf(inject.versions),
							cancelCall, inject.index, handlerIfOption, shares(shareNames, signature)));
				}
			};
		}

		/** The handlers' own {@code @IfOption} wins over the class's. */
		List<InjectorDecl> injectsWithClassOption() {
			List<InjectorDecl> out = new ArrayList<>();
			for (InjectorDecl i : injects) {
				out.add(i.ifOption() != null || ifOption == null ? i : new InjectorDecl(i.handlerName(), i.handlerDesc(), i.handlerAccess(),
						i.kind(), i.method(), i.at(), i.sliceFrom(), i.sliceTo(), i.cancellable(), i.versions(), i.cancelCall(), i.argIndex(),
						ifOption, i.shares()));
			}
			return List.copyOf(out);
		}

		/** An annotation visitor that hands its {@code value} string to {@code done}. */
		private static AnnotationVisitor valueOf(Consumer<String> done) {
			return new AnnotationVisitor(Opcodes.ASM9) {
				@Override
				public void visit(String key, Object value) {
					if (key.equals("value")) done.accept((String) value);
				}
			};
		}

		/** The {@code @Share} parameters in order, each with its {@code LocalRef} type argument from the generic signature. */
		private static List<ShareDecl> shares(Map<Integer, String> names, String signature) {
			List<String> params = signature == null ? List.of() : parameterSignatures(signature);
			List<ShareDecl> shares = new ArrayList<>();
			names.forEach((index, name) -> {
				String param = index < params.size() ? params.get(index) : "";
				int open = param.indexOf('<');
				shares.add(new ShareDecl(name, open < 0 ? "Ljava/lang/Object;" : param.substring(open + 1, param.lastIndexOf('>'))));
			});
			return List.copyOf(shares);
		}

		/** The parameter parts of a generic method signature, nesting kept: {@code (La<Lb;>;I)V} → {@code La<Lb;>;}, {@code I}. */
		private static List<String> parameterSignatures(String signature) {
			List<String> params = new ArrayList<>();
			int i = signature.indexOf('(') + 1;
			while (signature.charAt(i) != ')') {
				int start = i;
				while (signature.charAt(i) == '[') i++;
				char c = signature.charAt(i);
				if (c == 'L' || c == 'T') {
					int depth = 0;
					while (true) {
						char d = signature.charAt(i++);
						if (d == '<') depth++;
						else if (d == '>') depth--;
						else if (d == ';' && depth == 0) break;
					}
				} else {
					i++;
				}
				params.add(signature.substring(start, i));
			}
			return params;
		}

		private static boolean isCancelCall(String owner, String name, String desc) {
			boolean callback = owner.equals(ApiNames.CALLBACK_INFO) || owner.equals(ApiNames.CALLBACK_RETURNABLE);
			return callback && (name.equals("cancel") && desc.equals("()V")
					|| name.equals("setReturnValue") && desc.equals("(Ljava/lang/Object;)V"));
		}

		MixinDecl mixinDecl() {
			return new MixinDecl(name, List.copyOf(mixin.classes), List.copyOf(mixin.strings), List.copyOf(mixin.versions),
					injectsWithClassOption(), Set.copyOf(publicCtors), List.copyOf(mixin.implement), ifOption);
		}

		TransformDecl transformDecl() {
			return new TransformDecl(name);
		}

		PatchDecl patchDecl() {
			return new PatchDecl(name, patch.name, patch.description, List.copyOf(patch.include), List.copyOf(patch.dependsOn));
		}

		List<OptionDecl> optionDecls() {
			List<OptionDecl> decls = new ArrayList<>();
			options.forEach((field, o) -> decls.add(new OptionDecl(name, field, o.desc, o.access,
					o.values.key.isEmpty() ? field : o.values.key, o.values.title, o.values.description, o.values.required,
					o.defaultValue(), o.constantInit)));
			return decls;
		}

		/**
		 * Reads the option defaults from {@code <clinit>}: javac assigns a constant initializer with one instruction that
		 * pushes the constant, then {@code putstatic}. Any other value marks the option as not constantly initialized.
		 */
		private final class InitializerReader extends MethodVisitor {
			private static final Object NONE = new Object();
			private Object pending = NONE;

			InitializerReader() {
				super(Opcodes.ASM9);
			}

			@Override
			public void visitInsn(int opcode) {
				if (opcode == Opcodes.ACONST_NULL) pending = null;
				else if (opcode >= Opcodes.ICONST_M1 && opcode <= Opcodes.ICONST_5) pending = opcode - Opcodes.ICONST_0;
				else if (opcode == Opcodes.LCONST_0 || opcode == Opcodes.LCONST_1) pending = (long) (opcode - Opcodes.LCONST_0);
				else pending = NONE;
			}

			@Override
			public void visitIntInsn(int opcode, int operand) {
				pending = opcode == Opcodes.BIPUSH || opcode == Opcodes.SIPUSH ? (Object) operand : NONE;
			}

			@Override
			public void visitLdcInsn(Object value) {
				pending = value instanceof String || value instanceof Integer || value instanceof Long ? value : NONE;
			}

			@Override
			public void visitFieldInsn(int opcode, String owner, String fieldName, String descriptor) {
				OptionField option = options.get(fieldName);
				if (opcode == Opcodes.PUTSTATIC && owner.equals(name) && option != null && option.desc.equals(descriptor)) {
					if (pending == NONE) option.constantInit = false;
					else option.assigned = pending;
				}
				pending = NONE;
			}

			@Override
			public void visitVarInsn(int opcode, int varIndex) {
				pending = NONE;
			}

			@Override
			public void visitTypeInsn(int opcode, String type) {
				pending = NONE;
			}

			@Override
			public void visitMethodInsn(int opcode, String owner, String methodName, String descriptor, boolean itf) {
				pending = NONE;
			}

			@Override
			public void visitInvokeDynamicInsn(String methodName, String descriptor, Handle bootstrap, Object... args) {
				pending = NONE;
			}

			@Override
			public void visitJumpInsn(int opcode, Label label) {
				pending = NONE;
			}

			@Override
			public void visitIincInsn(int varIndex, int increment) {
				pending = NONE;
			}

			@Override
			public void visitTableSwitchInsn(int min, int max, Label dflt, Label... labels) {
				pending = NONE;
			}

			@Override
			public void visitLookupSwitchInsn(Label dflt, int[] keys, Label[] labels) {
				pending = NONE;
			}

			@Override
			public void visitMultiANewArrayInsn(String descriptor, int numDimensions) {
				pending = NONE;
			}
		}
	}
}
