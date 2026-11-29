package ytloom.build;

import org.junit.jupiter.api.Test;
import ytloom.build.ext.ProjectPrefix;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Injectors built from source, applied to the fixture APK by the patch runtime, run on the JVM (official names: Player = a). */
class InjectorEndToEndTest {
	static String mixin(String body) {
		return "package t;\nimport ytloom.api.*;\nimport com.example.*;\n@Mixin(Player.class)\npublic class M {\n"
				+ "\tpublic static Object seen;\n\tpublic static int calls;\n\tpublic M(Player p) {}\n" + body + "}\n";
	}

	static Patched patched(String body, String version) throws Exception {
		return Patched.of(LoomDataBuilderTest.input(Map.of("t.M", mixin(body)), List.of()), version);
	}

	/** A mixin on Video (official b in 1.0.0). */
	static Patched patchedVideo(String header, String body) throws Exception {
		String source = "package t;\nimport ytloom.api.*;\nimport com.example.*;\n" + header + "\npublic class M {\n"
				+ "\tpublic static int calls;\n\tpublic M(Video v) {}\n" + body + "}\n";
		return Patched.of(LoomDataBuilderTest.input(Map.of("t.M", source), List.of()), "1.0.0");
	}

	static Object render(Patched p) throws Exception {
		Object video = p.create("b");
		p.call(p.create("a"), "k", video);
		return video;
	}

	@Test
	void headInjectRunsInPatchedCode() throws Exception {
		Patched p = patched("\t@Inject(method = \"play\", at = @At(\"HEAD\")) void onPlay(Video v, CallbackInfo ci) { seen = v; }\n", "1.0.0");
		Object video = p.create("b");
		p.call(p.create("a"), "a", video);
		assertSame(video, p.get("t.M", "seen"));
	}

	@Test
	void modifyReturnValueReplacesTheReturnedValue() throws Exception {
		String body = "\t@ModifyReturnValue(method = \"volume\", at = @At(\"RETURN\")) int doubled(int v) { return v * 2; }\n";
		Patched old = patched(body, "1.0.0");
		assertEquals(14, old.call(old.create("a"), "d"));
		Patched newer = patched(body, "1.1.0");
		assertEquals(14, newer.call(newer.create("c"), "e"));
	}

	@Test
	void modifyExpressionValueOnFlagCall() throws Exception {
		Patched p = patched("\t@ModifyExpressionValue(method = \"render\", at = @At(value = \"INVOKE\","
				+ " target = \"Lcom/example/Player;flag(JZ)Z\", constant = \"222L\"))\n"
				+ "\tboolean force(boolean original) { calls++; seen = original; return true; }\n", "1.0.0");
		render(p);
		assertEquals(true, p.get("a", "b"));
		assertEquals(1, p.get("t.M", "calls"));
		assertEquals(false, p.get("t.M", "seen"));
	}

	@Test
	void modifyExpressionValueOnFieldGetAndNew() throws Exception {
		Patched p = patched("\tpublic static Object made;\n"
				+ "\t@ModifyExpressionValue(method = \"render\", at = @At(value = \"NEW\", target = \"com/example/Video\"))\n"
				+ "\tVideo replace(Video original) { made = new Video(); return (Video) made; }\n"
				+ "\t@ModifyExpressionValue(method = \"render\", at = @At(value = \"FIELD\","
				+ " target = \"Lcom/example/Player;lastPlayed:Lcom/example/Video;\", opcode = At.GETSTATIC))\n"
				+ "\tVideo read(Video original) { seen = original; return original; }\n", "1.0.0");
		render(p);
		Object first = p.get("t.M", "made");
		assertSame(first, p.get("a", "a"));
		render(p);
		assertSame(first, p.get("t.M", "seen"), "the second render reads what the first stored");
		assertSame(p.get("t.M", "made"), p.get("a", "a"));
	}

	@Test
	void modifyExpressionValueLongAndDouble() throws Exception {
		Patched p = patched("\tpublic static long id;\n\tpublic static double speed;\n"
				+ "\t@ModifyExpressionValue(method = \"render\", at = @At(value = \"CONSTANT\", constant = \"111L\")) long id(long v) { id = v; return v; }\n"
				+ "\t@ModifyExpressionValue(method = \"render\", at = @At(value = \"CONSTANT\", constant = \"1.5\")) double speed(double v) { speed = v; return v * 2; }\n",
				"1.0.0");
		render(p);
		assertEquals(111L, p.get("t.M", "id"));
		assertEquals(1.5, p.get("t.M", "speed"));
	}

	@Test
	void handlerMayTakeTargetParameters() throws Exception {
		Patched p = patched("\t@ModifyExpressionValue(method = \"render\", at = @At(value = \"INVOKE\","
				+ " target = \"Lcom/example/Video;isAd()Z\", ordinal = 0)) boolean first(boolean v, Video video) { seen = video; return v; }\n",
				"1.0.0");
		Object video = render(p);
		assertSame(video, p.get("t.M", "seen"));
	}

	@Test
	void wrapOperationCallsOriginalWithChangedArgs() throws Exception {
		Patched p = patched("\t@WrapOperation(method = \"render\", at = @At(value = \"INVOKE\","
				+ " target = \"Lcom/example/Player;flag(JZ)Z\", constant = \"222L\"))\n"
				+ "\tboolean wrap(long id, boolean def, Operation<Boolean> original) { calls++; return original.call(id, true); }\n", "1.0.0");
		render(p);
		assertEquals(true, p.get("a", "b"));
		assertEquals(1, p.get("t.M", "calls"));
	}

	@Test
	void wrapOperationOnPrivateTargetUsesAccessor() throws Exception {
		Patched p = patched("\t@WrapOperation(method = \"render\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Player;secret()I\"))\n"
				+ "\tint wrap(Player player, Operation<Integer> original) { seen = original.call(player); return 9; }\n", "1.0.0");
		render(p);
		assertEquals(3, p.get("t.M", "seen"));
		assertEquals(9, p.get("a", "c"));
	}

	@Test
	void redirectReplacesCall() throws Exception {
		Patched p = patched("\t@Redirect(method = \"render\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Player;load(I)V\", ordinal = 1))\n"
				+ "\tvoid redirect(Player player, int id) { seen = id; }\n", "1.0.0");
		render(p);
		assertEquals(3, p.get("t.M", "seen"));
		assertEquals(5, p.get("a", "c"));
	}

	@Test
	void wrapWithConditionSkipsVoidCall() throws Exception {
		Patched p = patched("\t@WrapWithCondition(method = \"render\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Player;load(I)V\"))\n"
				+ "\tboolean onlyFive(Player player, int id) { return id == 5; }\n", "1.0.0");
		render(p);
		assertEquals(5, p.get("a", "c"));
	}

	@Test
	void wrapWithConditionSkipsFieldPut() throws Exception {
		Patched p = patched("\t@WrapWithCondition(method = \"render\", at = @At(value = \"FIELD\","
				+ " target = \"Lcom/example/Player;lastPlayed:Lcom/example/Video;\", opcode = At.PUTSTATIC))\n"
				+ "\tboolean keep(Video video) { calls++; return false; }\n", "1.0.0");
		render(p);
		assertEquals(1, p.get("t.M", "calls"));
		assertEquals(null, p.get("a", "a"));
	}

	static final String FLAG_222 = "at = @At(value = \"INVOKE\", target = \"Lcom/example/Player;flag(JZ)Z\", constant = \"222L\")";

	@Test
	void modifyArgChangesOneArgument() throws Exception {
		Patched p = patched("\t@ModifyArg(method = \"render\", " + FLAG_222 + ", index = 1) boolean def(boolean v) { calls++; return true; }\n", "1.0.0");
		render(p);
		assertEquals(true, p.get("a", "b"));
		assertEquals(1, p.get("t.M", "calls"));
	}

	@Test
	void modifyArgsSetsSeveral() throws Exception {
		Patched p = patched("\t@ModifyArgs(method = \"render\", " + FLAG_222 + ")\n"
				+ "\tvoid all(Args args) { seen = args.get(0); args.set(0, 7L); args.set(1, true); }\n", "1.0.0");
		render(p);
		assertEquals(222L, p.get("t.M", "seen"));
		assertEquals(true, p.get("a", "b"));
	}

	@Test
	void modifyReceiverSwapsReceiver() throws Exception {
		Patched p = patched("\t@ModifyReceiver(method = \"render\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Video;isAd()Z\", ordinal = 0))\n"
				+ "\tVideo swap(Video original) { seen = original; return null; }\n", "1.0.0");
		InvocationTargetException e = assertThrows(InvocationTargetException.class, () -> render(p));
		assertTrue(e.getCause() instanceof NullPointerException, e.getCause().toString());
		assertNotNull(p.get("t.M", "seen"));
	}

	@Test
	void overwriteReplacesBody() throws Exception {
		String body = "\t@Overwrite(method = \"volume\") int replaced() { return 42; }\n";
		Patched old = patched(body, "1.0.0");
		assertEquals(42, old.call(old.create("a"), "d"));
		Patched newer = patched(body, "1.1.0");
		assertEquals(42, newer.call(newer.create("c"), "e"));
	}

	@Test
	void wrapMethodCanCallOriginalTwice() throws Exception {
		Patched p = patched("\t@WrapMethod(method = \"volume\") int twice(Operation<Integer> original) { return original.call() + original.call(); }\n",
				"1.0.0");
		assertEquals(14, p.call(p.create("a"), "d"));
	}

	@Test
	void wrapMethodPassesArguments() throws Exception {
		Patched p = patched("\t@WrapMethod(method = \"play\") void wrap(Video v, Operation<Void> original) { seen = v; original.call(v); }\n",
				"1.0.0");
		Object video = p.create("b");
		p.call(p.create("a"), "a", video);
		assertSame(video, p.get("t.M", "seen"));
		assertSame(video, p.get("a", "a"));
	}

	@Test
	void twoWrapMethodsNest() throws Exception {
		Patched p = patched("\t@WrapMethod(method = \"volume\") int plusOne(Operation<Integer> original) { return original.call() + 1; }\n"
				+ "\t@WrapMethod(method = \"volume\") int doubled(Operation<Integer> original) { return original.call() * 2; }\n", "1.0.0");
		assertEquals(16, p.call(p.create("a"), "d"), "the wrap applied later wraps the earlier one");
	}

	@Test
	void headInjectStillRunsAfterOverwrite() throws Exception {
		Patched p = patched("\t@Inject(method = \"volume\", at = @At(\"HEAD\")) void head(CallbackInfoReturnable<Integer> ci) { calls++; }\n"
				+ "\t@Overwrite(method = \"volume\") int replaced() { return 42; }\n", "1.0.0");
		assertEquals(42, p.call(p.create("a"), "d"));
		assertEquals(1, p.get("t.M", "calls"));
	}

	static final String NEW_VIDEO = "at = @At(value = \"NEW\", target = \"com/example/Video\")";

	@Test
	void redirectNewReturnsOtherInstance() throws Exception {
		Patched p = patched("\tpublic static Object made;\n"
				+ "\t@Redirect(method = \"render\", " + NEW_VIDEO + ") Video make() { made = new Video(); return (Video) made; }\n", "1.0.0");
		render(p);
		assertSame(p.get("t.M", "made"), p.get("a", "a"));
	}

	@Test
	void wrapNewCallsOriginalConstructor() throws Exception {
		Patched p = patched("\t@WrapOperation(method = \"render\", " + NEW_VIDEO + ")\n"
				+ "\tVideo make(Operation<Video> original) { calls++; Video v = original.call(); seen = v; return v; }\n", "1.0.0");
		render(p);
		assertEquals(1, p.get("t.M", "calls"));
		assertSame(p.get("t.M", "seen"), p.get("a", "a"));
	}

	@Test
	void addedMethodOverridesSuperclassMethod() throws Exception {
		Patched p = patchedVideo("@Mixin(Video.class)", "\t@Add(method = \"toString\") String describe() { return \"video!\"; }\n");
		Object video = p.create("b");
		assertEquals("video!", video.toString());
	}

	@Test
	void superCallReachesSuperImplementation() throws Exception {
		Patched p = patchedVideo("@Mixin(Video.class)", "\t@Add(method = \"hashCode\") int hash(Operation<Integer> superCall) { return superCall.call() + 1; }\n");
		Object video = p.create("b");
		assertEquals(System.identityHashCode(video) + 1, video.hashCode());
	}

	@Test
	void implementAddsInterface() throws Exception {
		Patched p = patchedVideo("@Mixin(value = Video.class, implement = Runnable.class)", "\t@Add(method = \"run\") void run() { calls++; }\n");
		Object video = p.create("b");
		assertTrue(video instanceof Runnable);
		((Runnable) video).run();
		assertEquals(1, p.get("t.M", "calls"));
	}

	static final String SHARE_PAIR = "\t@Inject(method = \"volume\", at = @At(\"HEAD\"))\n"
			+ "\tvoid start(CallbackInfoReturnable<Integer> ci, @Share(\"x\") LocalRef<Integer> x) { x.set(ADD); }\n"
			+ "\t@ModifyReturnValue(method = \"volume\", at = @At(\"RETURN\"))\n"
			+ "\tint end(int v, @Share(\"x\") LocalRef<Integer> x) { return v + x.get(); }\n";

	@Test
	void shareCarriesValueFromHeadToReturn() throws Exception {
		Patched p = patched(SHARE_PAIR.replace("ADD", "35"), "1.0.0");
		assertEquals(42, p.call(p.create("a"), "d"));
	}

	@Test
	void shareIsFreshPerInvocation() throws Exception {
		Patched p = patched("\t@Inject(method = \"volume\", at = @At(\"HEAD\"))\n"
				+ "\tvoid start(CallbackInfoReturnable<Integer> ci, @Share(\"n\") LocalRef<Integer> n) { if (n.get() != null) calls++; n.set(1); }\n",
				"1.0.0");
		Object player = p.create("a");
		p.call(player, "d");
		p.call(player, "d");
		assertEquals(0, p.get("t.M", "calls"));
	}

	@Test
	void sharesOfTwoBundlesDoNotMix() throws Exception {
		LoomBuildInput first = LoomDataBuilderTest.input(Map.of("t.M", mixin(SHARE_PAIR.replace("ADD", "1"))), List.of());
		LoomBuildInput second = LoomDataBuilderTest.input(Map.of("u.M", mixin(SHARE_PAIR.replace("ADD", "10")).replace("package t;", "package u;")), List.of());
		second = new LoomBuildInput(ProjectPrefix.of("com.example", "other"), "other", "Other", second.versions(), second.compileVersion(),
				second.classRoots(), second.runtimeJars(), second.apiJar(), second.namedJar(), second.androidJar(), second.namedV2(),
				second.snapshots(), second.apks(), second.apkMd5s(), second.resDir(), "other_", second.aapt2(), second.resourceCacheDir());
		Patched p = Patched.of(List.of(first, second), "1.0.0", Map.of());
		assertEquals(18, p.call(p.create("a"), "d"));
	}

	static final String GATED = "\t@Option public static boolean on = true;\n"
			+ "\t@IfOption(\"on\") @Inject(method = \"volume\", at = @At(\"HEAD\")) void head(CallbackInfoReturnable<Integer> ci) { calls++; }\n";

	@Test
	void ifOptionFalseSkipsInject() throws Exception {
		LoomBuildInput input = LoomDataBuilderTest.input(Map.of("t.M", mixin(GATED)), List.of());
		Patched off = Patched.of(input, "1.0.0", Map.of("*", Map.of("on", false)));
		off.call(off.create("a"), "d");
		assertEquals(0, off.get("t.M", "calls"));
		Patched on = Patched.of(input, "1.0.0", Map.of());
		on.call(on.create("a"), "d");
		assertEquals(1, on.get("t.M", "calls"));
	}

	@Test
	void injectsThatBreakEachOtherFailTheBuild() {
		// the first replaces the literal 222L, so the second's constant-argument match finds nothing at patch time
		String body = "\t@ModifyExpressionValue(method = \"render\", at = @At(value = \"CONSTANT\", constant = \"222L\")) long id(long v) { return v; }\n"
				+ "\t@ModifyArg(method = \"render\", " + FLAG_222 + ", index = 1) boolean def(boolean v) { return v; }\n";
		LoomBuildInput input = LoomDataBuilderTest.input(Map.of("t.M", mixin(body)), List.of());
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> Patched.of(input, "1.0.0"));
		assertTrue(e.getMessage().contains("t.M.def") && e.getMessage().contains("matches 0 sites"), e.getMessage());
	}

	@Test
	void ifOptionNamingNonBooleanOptionIsError() {
		LoomBuildInput input = LoomDataBuilderTest.input(Map.of("t.M", mixin(GATED.replace("boolean on = true", "String on = \"x\""))), List.of());
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> Patched.of(input, "1.0.0"));
		assertTrue(e.getMessage().contains("@IfOption(\"on\")"), e.getMessage());
	}

	@Test
	void finalFieldWriteWorksAfterPatching() throws Exception {
		String source = "package t;\nimport ytloom.api.*;\nimport com.example.*;\n@Mixin(Player.class)\npublic class M {\n"
				+ "\tprivate final Player target;\n\tpublic M(Player p) { target = p; }\n"
				+ "\t@Inject(method = \"nop\", at = @At(\"HEAD\")) void raise(CallbackInfo ci) { target.level = 9; }\n}\n";
		Patched p = Patched.of(LoomDataBuilderTest.input(Map.of("t.M", source), List.of()), "1.0.0");
		Object player = p.create("a");
		p.call(player, "f");
		assertEquals(9, player.getClass().getField("d").get(player));
	}

	@Test
	void addedMethodOverridesFinalSuperMethod() throws Exception {
		String source = "package t;\nimport ytloom.api.*;\nimport com.example.*;\n@Mixin(Clip.class)\npublic class M {\n"
				+ "\t@Add(method = \"title\") String title(Operation<String> superCall) { return \"clip \" + superCall.call(); }\n}\n";
		Patched p = Patched.of(LoomDataBuilderTest.input(Map.of("t.M", source), List.of()), "1.0.0");
		Object clip = p.create("i");
		assertEquals("clip video", p.call(clip, "b"));
	}

	@Test
	void returnInjectAfterCancellableInjectInSameMethod() throws Exception {
		String first = mixin("\t@Inject(method = \"render\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Video;isAd()Z\", ordinal = 0),"
				+ " cancellable = true) void maybe(Video v, CallbackInfo ci) {}\n").replace("class M", "class A").replace("public M(", "public A(");
		String second = mixin("\t@Inject(method = \"render\", at = @At(\"RETURN\")) void end(Video v, CallbackInfo ci) { calls++; }\n");
		Patched p = Patched.of(LoomDataBuilderTest.input(Map.of("t.A", first, "t.M", second), List.of()), "1.0.0");
		render(p);
		assertEquals(1, p.get("t.M", "calls"));
	}
}
