package ytloom.build.resolve;

import ytloom.build.Problems;
import org.junit.jupiter.api.Test;
import ytloom.build.LoomBuildException;
import ytloom.build.apk.ApkIndex;
import ytloom.build.mappings.VersionMappings;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.ModelReader;
import ytloom.build.testing.Compiled;
import ytloom.build.testing.World;
import ytloom.runtime.sites.AtEntry;
import ytloom.testing.FixtureWorld;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TargetResolverTest {
	private static final List<String> CONFIGURED = List.of("1.0.0", "1.1.0");
	private static final Map<String, VersionMappings> MAPPINGS = new HashMap<>();
	private static final Map<String, ApkIndex> APKS = new HashMap<>();

	private static int counter;

	private static MixinDecl mixin(String annotation, String body) {
		Path dir = Compiled.toDir(Path.of("build/resolve-test/" + counter++), Map.of("t.M",
				"package t;\nimport ytloom.api.*;\nimport com.example.*;\n" + annotation + "\npublic class M {\n" + body + "\n}\n"),
				World.get().namedJar());
		return ModelReader.read(List.of(dir)).mixins().get(0);
	}

	private static synchronized VersionMappings mappings(String v) {
		FixtureWorld w = World.get();
		return MAPPINGS.computeIfAbsent(v, k -> VersionMappings.load(k, w.namedV2(), w.snapshots().get(k)));
	}

	private static synchronized ApkIndex apk(String v) {
		return APKS.computeIfAbsent(v, k -> ApkIndex.read(World.get().apks().get(k)));
	}

	private static List<ResolvedInject> resolve(MixinDecl m, String v, Problems problems) {
		return TargetResolver.resolve(m, v, mappings(v), apk(v), problems);
	}

	private static String problemsOf(MixinDecl m, String v) {
		Problems problems = new Problems();
		resolve(m, v, problems);
		LoomBuildException e = assertThrows(LoomBuildException.class, problems::throwIfAny);
		return e.getMessage();
	}

	private static final String TARGET_CTOR = "public M(Player p) {}\n";

	@Test
	void resolvesPerVersion() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"play\", at = @At(\"HEAD\"), cancellable = true) void onPlay(Video v, CallbackInfo ci) {}");
		Problems problems = new Problems();
		ResolvedInject r100 = resolve(m, "1.0.0", problems).get(0);
		ResolvedInject r110 = resolve(m, "1.1.0", problems).get(0);
		problems.throwIfAny();
		assertEquals(List.of("a", "a", "(Lb;)V"), List.of(r100.officialOwner(), r100.officialName(), r100.officialDesc()));
		assertEquals(List.of("c", "b", "(Ld;)V"), List.of(r110.officialOwner(), r110.officialName(), r110.officialDesc()));
		assertEquals("com/example/Player", r110.namedOwner());
		assertEquals("play", r110.namedMethod());
		assertEquals("(Lcom/example/Video;)V", r110.namedDesc());
		assertTrue(r110.cancellable());
		assertFalse(r110.isStatic());
		assertEquals(CtorKind.TARGET, r110.ctor());
		assertEquals("t/M", r110.mixin());
		assertEquals("onPlay", r110.handlerName());
	}

	@Test
	void missingMethodInOneVersion() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"legacy\", at = @At(\"HEAD\")) void onLegacy(CallbackInfo ci) {}");
		Problems ok = new Problems();
		assertEquals(1, resolve(m, "1.0.0", ok).size());
		ok.throwIfAny();
		String message = problemsOf(m, "1.1.0");
		assertTrue(message.contains("legacy") && message.contains("1.1.0") && message.contains("t.M"), message);
	}

	@Test
	void missingClass() {
		MixinDecl m = mixin("@Mixin(Gone.class)", "public M() {}\n"
				+ "@Inject(method = \"run\", at = @At(\"HEAD\")) void onRun(CallbackInfo ci) {}");
		String message = problemsOf(m, "1.1.0");
		assertTrue(message.contains("com.example.Gone") && message.contains("1.1.0"), message);
	}

	@Test
	void ambiguousMethodListsCandidates() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"load\", at = @At(\"HEAD\")) void onLoad(int id, CallbackInfo ci) {}");
		String message = problemsOf(m, "1.0.0");
		assertTrue(message.contains("load(I)V") && message.contains("load(Ljava/lang/String;)V"), message);

		MixinDecl exact = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"load(I)V\", at = @At(\"HEAD\")) void onLoad(int id, CallbackInfo ci) {}");
		Problems problems = new Problems();
		assertEquals("h", resolve(exact, "1.0.0", problems).get(0).officialName());
		problems.throwIfAny();
	}

	@Test
	void targetsByIntermediaryId() {
		MixinDecl m = mixin("@Mixin(targets = \"class_9\", versions = \"1.1.0\")", "public M() {}\n"
				+ "@Inject(method = \"method_11\", at = @At(\"HEAD\")) void onRun(CallbackInfo ci) {}");
		Problems problems = new Problems();
		ResolvedInject r = resolve(m, "1.1.0", problems).get(0);
		problems.throwIfAny();
		assertEquals("f", r.officialOwner());
		assertEquals("a", r.officialName());
	}

	@Test
	void targetsByNamedString() {
		MixinDecl m = mixin("@Mixin(targets = \"com.example.Player\")", TARGET_CTOR.replace("Player p", "Object p")
				+ "@Inject(method = \"nop\", at = @At(\"HEAD\")) void onNop(CallbackInfo ci) {}");
		Problems problems = new Problems();
		assertEquals("f", resolve(m, "1.0.0", problems).get(0).officialName());
		problems.throwIfAny();
	}

	@Test
	void unknownTargetsString() {
		MixinDecl m = mixin("@Mixin(targets = \"com.example.Nowhere\")", "public M() {}\n"
				+ "@Inject(method = \"run\", at = @At(\"HEAD\")) void onRun(CallbackInfo ci) {}");
		String message = problemsOf(m, "1.0.0");
		assertTrue(message.contains("com.example.Nowhere"), message);
	}

	@Test
	void wrongHandlerSignatureShowsExpected() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"play\", at = @At(\"HEAD\")) void onPlay(CallbackInfo ci) {}");
		String message = problemsOf(m, "1.0.0");
		assertTrue(message.contains("(Video, CallbackInfo)") && message.contains("onPlay"), message);
	}

	@Test
	void nonVoidNeedsReturnable() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"volume\", at = @At(\"HEAD\")) void onVolume(CallbackInfo ci) {}");
		String message = problemsOf(m, "1.0.0");
		assertTrue(message.contains("CallbackInfoReturnable<Integer>"), message);

		MixinDecl ok = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"volume\", at = @At(\"HEAD\")) void onVolume(CallbackInfoReturnable<Integer> ci) {}");
		Problems problems = new Problems();
		resolve(ok, "1.0.0", problems);
		problems.throwIfAny();
	}

	@Test
	void staticHandlerResolvesWithoutInstance() {
		MixinDecl m = mixin("@Mixin(Player.class)", "public M(String s) {}\n"
				+ "@Inject(method = \"nop\", at = @At(\"HEAD\")) static void onNop(CallbackInfo ci) {}");
		Problems problems = new Problems();
		ResolvedInject r = resolve(m, "1.0.0", problems).get(0);
		problems.throwIfAny();
		assertTrue(r.staticHandler());
	}

	@Test
	void headInjectInConstructorIsError() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"<init>()V\", at = @At(\"HEAD\")) void onInit(CallbackInfo ci) {}");
		String problems = problemsOf(m, "1.0.0");
		assertTrue(problems.contains("<init>") && problems.contains("HEAD"), problems);
	}

	@Test
	void returnInjectInConstructorResolves() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"<init>()V\", at = @At(\"RETURN\")) void onInit(CallbackInfo ci) {}");
		Problems problems = new Problems();
		ResolvedInject r = resolve(m, "1.1.0", problems).get(0);
		problems.throwIfAny();
		assertEquals("<init>", r.officialName());
		assertEquals(AtEntry.Point.RETURN, r.at().point());
	}

	@Test
	void invokeTargetMissingInVersionIsError() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"render\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Gone;run()V\")) void onRender(Video v, CallbackInfo ci) {}");
		String problems = problemsOf(m, "1.1.0");
		assertTrue(problems.contains("Gone") && problems.contains("1.1.0"), problems);
	}

	@Test
	void ordinalOutOfRangeInOneVersionIsError() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"render\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Video;isAd()Z\", ordinal = 2))"
				+ " void onRender(Video v, CallbackInfo ci) {}");
		String problems = problemsOf(m, "1.0.0");
		assertTrue(problems.contains("ordinal 2") && problems.contains("2 matches"), problems);
		Problems newer = new Problems();
		assertEquals(3, resolve(m, "1.1.0", newer).get(0).expectedMatches());
		newer.throwIfAny();
	}

	@Test
	void flagCallByConstantMatchesInBothVersions() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"render\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Player;flag(JZ)Z\", constant = \"222L\"))"
				+ " void onRender(Video v, CallbackInfo ci) {}");
		Problems problems = new Problems();
		ResolvedInject r100 = resolve(m, "1.0.0", problems).get(0);
		ResolvedInject r110 = resolve(m, "1.1.0", problems).get(0);
		problems.throwIfAny();
		assertEquals("La;->j(JZ)Z", r100.at().target());
		assertEquals("Lc;->j(JZ)Z", r110.at().target());
		assertEquals(1, r100.expectedMatches());
		assertEquals(1, r110.expectedMatches());
	}

	@Test
	void siteBeforeSuperCallIsError() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"<init>(Lcom/example/Video;)V\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Video;isAd()Z\"))"
				+ " void onInit(Video v, CallbackInfo ci) {}");
		String problems = problemsOf(m, "1.0.0");
		assertTrue(problems.contains("super"), problems);
	}

	@Test
	void constantTypeMismatchIsError() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@ModifyExpressionValue(method = \"render\", at = @At(value = \"CONSTANT\", constant = \"5\")) String five(String v) { return v; }");
		String problems = problemsOf(m, "1.0.0");
		assertTrue(problems.contains("used as int") && problems.contains("String"), problems);
	}

	@Test
	void superCallWrapIsError() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@WrapOperation(method = \"toString\", at = @At(value = \"INVOKE\", target = \"Ljava/lang/Object;toString()Ljava/lang/String;\"))"
				+ " String wrap(Object self, Operation<String> original) { return \"\"; }");
		String problems = problemsOf(m, "1.0.0");
		assertTrue(problems.contains("super"), problems);
	}

	@Test
	void modifyArgIndexOutOfRangeIsError() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@ModifyArg(method = \"render\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Player;flag(JZ)Z\", ordinal = 0), index = 2)"
				+ " boolean arg(boolean v) { return v; }");
		String problems = problemsOf(m, "1.0.0");
		assertTrue(problems.contains("index 2"), problems);
	}

	@Test
	void wrapMethodOnConstructorIsError() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@WrapMethod(method = \"<init>()V\") void wrap(Operation<Void> original) {}");
		String problems = problemsOf(m, "1.0.0");
		assertTrue(problems.contains("constructor"), problems);
	}

	@Test
	void addExistingMethodIsError() {
		MixinDecl m = mixin("@Mixin(Video.class)", "public M(Video v) {}\n@Add(method = \"isAd\") boolean ad() { return true; }");
		String problems = problemsOf(m, "1.0.0");
		assertTrue(problems.contains("isAd") && problems.contains("already"), problems);
	}

	@Test
	void shareTypeConflictIsError() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"volume\", at = @At(\"HEAD\")) void a(CallbackInfoReturnable<Integer> ci, @Share(\"x\") LocalRef<Long> x) {}\n"
				+ "@Inject(method = \"volume\", at = @At(\"RETURN\")) void b(CallbackInfoReturnable<Integer> ci, @Share(\"x\") LocalRef<String> x) {}");
		String problems = problemsOf(m, "1.0.0");
		assertTrue(problems.contains("@Share(\"x\")"), problems);
	}

	@Test
	void rangeMatchingNoConfiguredVersionIsError() {
		MixinDecl m = mixin("@Mixin(value = Player.class, versions = \"2.0.0..\")", TARGET_CTOR
				+ "@Inject(method = \"nop\", at = @At(\"HEAD\")) void onNop(CallbackInfo ci) {}");
		Problems problems = new Problems();
		TargetResolver.effectiveVersions(m, m.injects().get(0), CONFIGURED, problems);
		String message = assertThrows(LoomBuildException.class, problems::throwIfAny).getMessage();
		assertTrue(message.contains("2.0.0..") && message.contains("no configured version"), message);
	}

	@Test
	void rangeSelectsVersions() {
		MixinDecl m = mixin("@Mixin(value = Player.class, versions = \"1.1.0..\")", TARGET_CTOR
				+ "@Inject(method = \"nop\", at = @At(\"HEAD\")) void onNop(CallbackInfo ci) {}");
		Problems problems = new Problems();
		assertEquals(List.of("1.1.0"), TargetResolver.effectiveVersions(m, m.injects().get(0), CONFIGURED, problems));
		assertEquals(List.of(), resolve(m, "1.0.0", problems));
		problems.throwIfAny();
	}

	@Test
	void replacingAConstructorCallIsError() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Redirect(method = \"render\", at = @At(value = \"INVOKE\", target = \"Lcom/example/Video;<init>()V\")) void make(Video v) {}");
		String problems = problemsOf(m, "1.0.0");
		assertTrue(problems.contains("constructor call") && problems.contains("NEW"), problems);
	}

	@Test
	void methodNamedOnlyByItsInterfaceResolves() {
		MixinDecl m = mixin("@Mixin(Clip.class)", "public M(Clip c) {}\n"
				+ "@Inject(method = \"onEvent\", at = @At(\"HEAD\")) void on(Video v, CallbackInfo ci) {}");
		Problems problems = new Problems();
		ResolvedInject r100 = resolve(m, "1.0.0", problems).get(0);
		ResolvedInject r110 = resolve(m, "1.1.0", problems).get(0);
		problems.throwIfAny();
		assertEquals(List.of("i", "a"), List.of(r100.officialOwner(), r100.officialName()));
		assertEquals(List.of("i", "b"), List.of(r110.officialOwner(), r110.officialName()));
	}

	@Test
	void invalidCtorFails() {
		MixinDecl m = mixin("@Mixin(Player.class)", "public M(String s) {}\n"
				+ "@Inject(method = \"nop\", at = @At(\"HEAD\")) void onNop(CallbackInfo ci) {}");
		assertTrue(problemsOf(m, "1.0.0").contains("constructor"));
	}

	@Test
	void staticTargetNeedsNoArg() {
		MixinDecl targetCtor = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"create\", at = @At(\"HEAD\")) void onCreate(CallbackInfoReturnable<Player> ci) {}");
		assertTrue(problemsOf(targetCtor, "1.0.0").contains("constructor"));

		MixinDecl noArg = mixin("@Mixin(Player.class)", "public M() {}\n"
				+ "@Inject(method = \"create\", at = @At(\"HEAD\")) void onCreate(CallbackInfoReturnable<Player> ci) {}");
		Problems problems = new Problems();
		ResolvedInject r = resolve(noArg, "1.0.0", problems).get(0);
		problems.throwIfAny();
		assertTrue(r.isStatic());
		assertEquals(CtorKind.NO_ARG, r.ctor());
	}

	@Test
	void injectVersionsNarrow() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"nop\", at = @At(\"HEAD\"), versions = \"1.1.0\") void onNop(CallbackInfo ci) {}");
		Problems problems = new Problems();
		assertEquals(List.of(), resolve(m, "1.0.0", problems));
		assertEquals(1, resolve(m, "1.1.0", problems).size());
		problems.throwIfAny();
	}

	@Test
	void unknownVersionFails() {
		MixinDecl m = mixin("@Mixin(value = Player.class, versions = \"9.9.9\")", TARGET_CTOR
				+ "@Inject(method = \"nop\", at = @At(\"HEAD\")) void onNop(CallbackInfo ci) {}");
		Problems problems = new Problems();
		TargetResolver.effectiveVersions(m, m.injects().get(0), CONFIGURED, problems);
		LoomBuildException e = assertThrows(LoomBuildException.class, problems::throwIfAny);
		assertTrue(e.getMessage().contains("9.9.9"), e.getMessage());
	}

	@Test
	void malformedVersionFailsBeforeAnythingIsResolved() {
		MixinDecl m = mixin("@Mixin(value = Player.class, versions = \"1.x..\")", TARGET_CTOR
				+ "@Inject(method = \"nop\", at = @At(\"HEAD\"), versions = \"..\") void onNop(CallbackInfo ci) {}");
		String message = assertThrows(LoomBuildException.class, () -> TargetResolver.checkVersionSyntax(List.of(m))).getMessage();
		assertTrue(message.contains("@Mixin(versions) names 1.x..") && message.contains("@Inject(versions) names .."), message);
	}

	private static String effectiveVersionsProblems(MixinDecl m) {
		Problems problems = new Problems();
		TargetResolver.effectiveVersions(m, m.injects().get(0), CONFIGURED, problems);
		return problems.isEmpty() ? "" : problems.list().toString();
	}

	@Test
	void cancelWithoutCancellableFails() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"nop\", at = @At(\"HEAD\")) void onNop(CallbackInfo ci) { ci.cancel(); }");
		String message = effectiveVersionsProblems(m);
		assertTrue(message.contains("t.M.onNop") && message.contains("cancellable = true"), message);
	}

	@Test
	void setReturnValueWithoutCancellableFails() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"volume\", at = @At(\"HEAD\")) void onVolume(CallbackInfoReturnable<Integer> ci) { ci.setReturnValue(3); }");
		String message = effectiveVersionsProblems(m);
		assertTrue(message.contains("t.M.onVolume") && message.contains("setReturnValue"), message);
	}

	@Test
	void cancelWithCancellablePasses() {
		MixinDecl m = mixin("@Mixin(Player.class)", TARGET_CTOR
				+ "@Inject(method = \"nop\", at = @At(\"HEAD\"), cancellable = true) void onNop(CallbackInfo ci) { ci.cancel(); }");
		assertEquals("", effectiveVersionsProblems(m));
	}
}
