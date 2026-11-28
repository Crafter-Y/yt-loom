package ytloom.build.ext;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import ytloom.api.CallbackInfo;
import ytloom.api.CallbackInfoReturnable;
import ytloom.build.resolve.CtorKind;
import ytloom.build.model.InjectorKind;
import ytloom.build.resolve.ResolvedInject;
import ytloom.runtime.sites.AtEntry;
import ytloom.build.testing.Compiled;
import ytloom.build.testing.World;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class BridgeGeneratorTest {
	static final ProjectPrefix PREFIX = ProjectPrefix.of("com.example", "test");

	static final String MIXIN = "package t;\nimport ytloom.api.*;\nimport com.example.*;\n"
			+ "@Mixin(Player.class)\npublic class M {\n"
			+ "\tpublic static Object seen;\n\tpublic static Object lastThis;\n\tpublic static int created;\n"
			+ "\tpublic M(Player p) { created++; }\n\tpublic M() { created++; }\n"
			+ "\t@Inject(method = \"play\", at = @At(\"HEAD\")) HANDLER_ACCESS void onPlay(Video v, CallbackInfo ci) { seen = v; lastThis = this; }\n"
			+ "\t@Inject(method = \"create\", at = @At(\"HEAD\")) void onCreate(CallbackInfoReturnable<Player> ci) { lastThis = this; }\n"
			+ "}\n";

	static ResolvedInject play(CtorKind ctor) {
		return play(ctor, false);
	}

	static final AtEntry HEAD = new AtEntry(AtEntry.Point.HEAD, null, 0, null, -1, AtEntry.Shift.BEFORE, null, null);
	static final AtEntry RETURN = new AtEntry(AtEntry.Point.RETURN, null, 0, null, -1, AtEntry.Shift.BEFORE, null, null);

	static ResolvedInject play(CtorKind ctor, boolean cancellable) {
		return new ResolvedInject("t/M", "onPlay", "(Lcom/example/Video;Lytloom/api/CallbackInfo;)V", "com/example/Player",
				"play", "(Lcom/example/Video;)V", "a", "a", "(Lb;)V", false, cancellable, ctor, InjectorKind.INJECT, HEAD, false, 1, null, -1, List.of());
	}

	static ResolvedInject create() {
		return new ResolvedInject("t/M", "onCreate", "(Lytloom/api/CallbackInfoReturnable;)V", "com/example/Player",
				"create", "()Lcom/example/Player;", "a", "c", "()La;", true, false, CtorKind.NO_ARG, InjectorKind.INJECT, HEAD, false, 1, null, -1, List.of());
	}

	/** Named fixture classes, the mixin and its bridge, with the mixin field added to Player. */
	static ClassLoader load(boolean privateHandler, boolean open, List<ResolvedInject> injects, List<BridgeMethod> out) throws IOException {
		return load(MIXIN.replace("HANDLER_ACCESS", privateHandler ? "private" : ""), open, injects, out);
	}

	static ClassLoader load(String mixinSource, boolean open, List<ResolvedInject> injects, List<BridgeMethod> out) throws IOException {
		Map<String, byte[]> classes = new HashMap<>();
		try (ZipFile jar = new ZipFile(World.get().namedJar().toFile())) {
			for (var e : Collections.list(jar.entries())) {
				classes.put(e.getName().replace(".class", ""), jar.getInputStream(e).readAllBytes());
			}
		}
		Map<String, byte[]> mixin = Compiled.classes(Map.of("t.M", mixinSource),
				World.get().namedJar());
		byte[] m = mixin.get("t/M");
		classes.put("t/M", open ? HandlerAccess.open(m) : m);
		BridgeGenerator.Bridge bridge = BridgeGenerator.generate("t/M", injects, PREFIX);
		out.addAll(bridge.methods());
		classes.put(bridge.name(), bridge.classFile());
		boolean anyStatic = injects.stream().anyMatch(ResolvedInject::isStatic);
		boolean anyInstance = injects.stream().anyMatch(i -> !i.isStatic());
		classes.put("com/example/Player", addField(classes.get("com/example/Player"), anyStatic, anyInstance));
		return new ClassLoader(BridgeGeneratorTest.class.getClassLoader()) {
			@Override
			protected Class<?> findClass(String name) throws ClassNotFoundException {
				byte[] bytes = classes.get(name.replace('.', '/'));
				if (bytes == null) throw new ClassNotFoundException(name);
				return defineClass(name, bytes, 0, bytes.length);
			}
		};
	}

	/** Adds the mixin fields as the patch would (public; static and/or instance). */
	static byte[] addField(byte[] cls, boolean asStatic, boolean asInstance) {
		ClassWriter writer = new ClassWriter(0);
		new ClassReader(cls).accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public void visitEnd() {
				if (asInstance) visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_VOLATILE, FieldNames.mixinField(PREFIX, "t/M", false),
						"Lt/M;", null, null).visitEnd();
				if (asStatic) visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_VOLATILE,
						FieldNames.mixinField(PREFIX, "t/M", true), "Lt/M;", null, null).visitEnd();
				super.visitEnd();
			}
		}, 0);
		return writer.toByteArray();
	}

	static Object call(ClassLoader loader, String method, Object... args) throws Exception {
		Class<?> bridge = loader.loadClass("t.M$LoomBridge");
		for (Method m : bridge.getMethods()) {
			if (m.getName().equals(method)) return m.invoke(null, args);
		}
		throw new NoSuchMethodException(method);
	}

	static Object field(ClassLoader loader, String name) throws Exception {
		return loader.loadClass("t.M").getField(name).get(null);
	}

	@Test
	void bridgeRunsHandlerWithArgs() throws Exception {
		List<BridgeMethod> out = new ArrayList<>();
		ClassLoader loader = load(false, true, List.of(play(CtorKind.TARGET)), out);
		Object player = loader.loadClass("com.example.Player").getConstructor().newInstance();
		Object video = loader.loadClass("com.example.Video").getConstructor().newInstance();

		CallbackInfo ci = (CallbackInfo) call(loader, "inject$0", player, video);
		assertSame(video, field(loader, "seen"));
		assertEquals("play", ci.getId());
		assertFalse(ci.isCancellable());
		assertEquals(List.of(new BridgeMethod("t/M$LoomBridge", "inject$0",
				"(Lcom/example/Player;Lcom/example/Video;)Lytloom/api/CallbackInfo;", play(CtorKind.TARGET))), out);
	}

	@Test
	void cancellableInjectGivesCancellableCallback() throws Exception {
		ClassLoader loader = load(false, true, List.of(play(CtorKind.TARGET, true)), new ArrayList<>());
		Object player = loader.loadClass("com.example.Player").getConstructor().newInstance();
		Object video = loader.loadClass("com.example.Video").getConstructor().newInstance();

		CallbackInfo ci = (CallbackInfo) call(loader, "inject$0", player, video);

		assertTrue(ci.isCancellable());
	}

	@Test
	void instanceReusedPerTarget() throws Exception {
		ClassLoader loader = load(false, true, List.of(play(CtorKind.TARGET)), new ArrayList<>());
		Class<?> playerClass = loader.loadClass("com.example.Player");
		Object one = playerClass.getConstructor().newInstance();
		Object two = playerClass.getConstructor().newInstance();
		Object video = loader.loadClass("com.example.Video").getConstructor().newInstance();

		call(loader, "inject$0", one, video);
		Object first = field(loader, "lastThis");
		call(loader, "inject$0", one, video);
		assertSame(first, field(loader, "lastThis"));
		call(loader, "inject$0", two, video);
		assertNotSame(first, field(loader, "lastThis"));
		assertEquals(2, field(loader, "created"));
	}

	@Test
	void staticTargetUsesNoArgSingleton() throws Exception {
		List<BridgeMethod> out = new ArrayList<>();
		ClassLoader loader = load(false, true, List.of(create()), out);
		assertEquals("()Lytloom/api/CallbackInfoReturnable;", out.get(0).namedDesc());
		Object ci = call(loader, "inject$0");
		assertTrue(ci instanceof CallbackInfoReturnable);
		Object first = field(loader, "lastThis");
		call(loader, "inject$0");
		assertSame(first, field(loader, "lastThis"));
		assertEquals(1, field(loader, "created"));
	}

	@Test
	void privateHandlerIsCallableOnceOpened() throws Exception {
		Object[] args = new Object[2];
		ClassLoader closed = load(true, false, List.of(play(CtorKind.TARGET)), new ArrayList<>());
		args[0] = closed.loadClass("com.example.Player").getConstructor().newInstance();
		args[1] = closed.loadClass("com.example.Video").getConstructor().newInstance();
		InvocationTargetException e = assertThrows(InvocationTargetException.class, () -> call(closed, "inject$0", args));
		assertInstanceOf(IllegalAccessError.class, e.getCause());

		ClassLoader opened = load(true, true, List.of(play(CtorKind.TARGET)), new ArrayList<>());
		Object video = opened.loadClass("com.example.Video").getConstructor().newInstance();
		call(opened, "inject$0", opened.loadClass("com.example.Player").getConstructor().newInstance(), video);
		assertSame(video, field(opened, "seen"));
	}

	static final String REENTRANT = "package t;\nimport ytloom.api.*;\nimport com.example.*;\nimport java.util.*;\n"
			+ "@Mixin(Player.class)\npublic class M {\n"
			+ "\tpublic static List<Object> seen = new ArrayList<>();\n\tpublic static boolean reenter = true;\n"
			+ "\tpublic M(Player p) throws Exception {\n"
			+ "\t\tif (reenter) {\n\t\t\treenter = false;\n"
			+ "\t\t\tClass.forName(\"t.M$LoomBridge\", true, M.class.getClassLoader())"
			+ ".getMethod(\"inject$0\", Player.class, Video.class).invoke(null, p, null);\n"
			+ "\t\t}\n\t}\n"
			+ "\t@Inject(method = \"play\", at = @At(\"HEAD\")) void onPlay(Video v, CallbackInfo ci) { seen.add(this); }\n"
			+ "}\n";

	@Test
	void reentrantConstructionKeepsOneInstance() throws Exception {
		// The mixin's constructor runs a target of the same mixin on the same object (the monitor is reentrant).
		ClassLoader loader = load(REENTRANT, true, List.of(play(CtorKind.TARGET)), new ArrayList<>());
		Object player = loader.loadClass("com.example.Player").getConstructor().newInstance();
		call(loader, "inject$0", player, null);
		call(loader, "inject$0", player, null);
		List<?> seen = (List<?>) field(loader, "seen");
		assertEquals(3, seen.size());
		assertSame(seen.get(0), seen.get(1), "the outer call must use the instance the inner call stored");
		assertSame(seen.get(0), seen.get(2));
	}

	@Test
	void holderFieldsOfStaticAndInstanceTargetDiffer() throws Exception {
		ClassLoader loader = load(false, true, List.of(play(CtorKind.TARGET), create()), new ArrayList<>());
		Object player = loader.loadClass("com.example.Player").getConstructor().newInstance();
		Object video = loader.loadClass("com.example.Video").getConstructor().newInstance();
		call(loader, "inject$0", player, video);
		call(loader, "inject$1");
		assertEquals(2, field(loader, "created"), "one instance for the object, one for the class");
	}

	@Test
	void staticHandlerNeedsNoInstance() throws Exception {
		String source = MIXIN.replace("HANDLER_ACCESS void onPlay(Video v, CallbackInfo ci) { seen = v; lastThis = this; }",
				"static void onPlay(Video v, CallbackInfo ci) { seen = v; }");
		ResolvedInject inject = new ResolvedInject("t/M", "onPlay", "(Lcom/example/Video;Lytloom/api/CallbackInfo;)V",
				"com/example/Player", "play", "(Lcom/example/Video;)V", "a", "a", "(Lb;)V", false, false, CtorKind.NONE,
				InjectorKind.INJECT, HEAD, true, 1, null, -1, List.of());
		ClassLoader loader = load(source, true, List.of(inject), new ArrayList<>());
		Object player = loader.loadClass("com.example.Player").getConstructor().newInstance();
		Object video = loader.loadClass("com.example.Video").getConstructor().newInstance();
		call(loader, "inject$0", player, video);
		assertSame(video, field(loader, "seen"));
		assertEquals(0, field(loader, "created"));
	}

	@Test
	void returnBridgeHandsValueAndTakesReplacement() throws Exception {
		String source = MIXIN.replace("HANDLER_ACCESS ", "").replace("lastThis = this; }\n}\n", "lastThis = this; }\n"
				+ "\t@Inject(method = \"volume\", at = @At(\"RETURN\"), cancellable = true) void onVolume(CallbackInfoReturnable<Integer> ci) {"
				+ " seen = ci.getReturnValue(); if (ci.getReturnValue() == 3) ci.setReturnValue(7); }\n}\n");
		ResolvedInject inject = new ResolvedInject("t/M", "onVolume", "(Lytloom/api/CallbackInfoReturnable;)V", "com/example/Player",
				"volume", "()I", "a", "d", "()I", false, true, CtorKind.TARGET, InjectorKind.INJECT, RETURN, false, 1, null, -1, List.of());
		List<BridgeMethod> out = new ArrayList<>();
		ClassLoader loader = load(source, true, List.of(inject), out);
		assertEquals("(ILcom/example/Player;)I", out.get(0).namedDesc());
		Object player = loader.loadClass("com.example.Player").getConstructor().newInstance();
		assertEquals(7, call(loader, "inject$0", 3, player));
		assertEquals(3, field(loader, "seen"));
		assertEquals(5, call(loader, "inject$0", 5, player));
	}
}
