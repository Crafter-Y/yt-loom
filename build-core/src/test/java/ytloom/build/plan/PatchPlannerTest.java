package ytloom.build.plan;

import org.junit.jupiter.api.Test;
import ytloom.build.LoomBuildException;
import org.objectweb.asm.Opcodes;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.OptionDecl;
import ytloom.build.model.PatchDecl;
import ytloom.build.model.ProjectModel;
import ytloom.build.model.TransformDecl;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PatchPlannerTest {
	private static MixinDecl mixin(String name) {
		return new MixinDecl(name, List.of("com/example/Player"), List.of(), List.of(), List.of(), Set.of("()V"), List.of(), null);
	}

	private static PatchDecl patch(String cls, String name, List<String> include, List<String> dependsOn) {
		return new PatchDecl(cls, name, "", include, dependsOn);
	}

	private static ProjectModel model(List<MixinDecl> mixins, List<PatchDecl> patches) {
		return model(mixins, patches, List.of());
	}

	private static ProjectModel model(List<MixinDecl> mixins, List<PatchDecl> patches, List<String> transforms) {
		return new ProjectModel(mixins, patches, transforms.stream().map(TransformDecl::new).toList());
	}

	@Test
	void defaultModelIsOnePatch() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(mixin("x/M1"), mixin("y/M2")), List.of(), List.of("z/T")), "hide-ads",
				"Hides ads");
		assertEquals(List.of(new PlannedPatch("hide-ads", "hide-ads", "Hides ads", List.of("x/M1", "y/M2"), List.of("z/T"), List.of())),
				plan.patches());
	}

	@Test
	void packageOwnership() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(mixin("a/x/M1")), List.of(patch("a/HideAds", "Hide ads", List.of(), List.of()))), "p", "");
		assertEquals(List.of(new PlannedPatch("a.HideAds", "Hide ads", "", List.of("a/x/M1"), List.of(), List.of())), plan.patches());
	}

	@Test
	void packagePrefixIsNotOwnership() {
		// a/HideAds owns a/ and a/x/, not ab/.
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> PatchPlanner.plan(
				model(List.of(mixin("ab/M1")), List.of(patch("a/HideAds", "Hide ads", List.of(), List.of()))), "p", ""));
		assertTrue(e.getMessage().contains("ab.M1"), e.getMessage());
	}

	@Test
	void includeAddsOwner() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(mixin("common/M")),
				List.of(patch("a/HideAds", "Hide ads", List.of("common/M"), List.of()))), "p", "");
		assertEquals(List.of("common/M"), plan.patches().get(0).mixins());
	}

	@Test
	void sharedMixinBecomesHiddenPatch() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(mixin("common/M"), mixin("a/A")),
				List.of(patch("a/P1", "One", List.of("common/M"), List.of()), patch("b/P2", "Two", List.of("common/M"), List.of()))), "p", "");
		assertEquals(List.of(
				new PlannedPatch("a.P1", "One", "", List.of("a/A"), List.of(), List.of("shared-0")),
				new PlannedPatch("b.P2", "Two", "", List.of(), List.of(), List.of("shared-0")),
				new PlannedPatch("shared-0", null, "", List.of("common/M"), List.of(), List.of())), plan.patches());
	}

	@Test
	void unownedMixinFails() {
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> PatchPlanner.plan(
				model(List.of(mixin("z/Lonely")), List.of(patch("a/P", "P", List.of(), List.of()))), "p", ""));
		assertTrue(e.getMessage().contains("z.Lonely"), e.getMessage());
	}

	@Test
	void duplicateNamesFail() {
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> PatchPlanner.plan(
				model(List.of(), List.of(patch("a/P1", "Same", List.of(), List.of()), patch("b/P2", "Same", List.of(), List.of()))), "p", ""));
		assertTrue(e.getMessage().contains("Same"), e.getMessage());
	}

	@Test
	void dependsOnNonPatchFails() {
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> PatchPlanner.plan(
				model(List.of(), List.of(patch("a/P1", "One", List.of(), List.of("a/Helper")))), "p", ""));
		assertTrue(e.getMessage().contains("a.Helper"), e.getMessage());
	}

	@Test
	void dependsOnMapsToIds() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(),
				List.of(patch("a/P1", "One", List.of(), List.of("b/P2")), patch("b/P2", "Two", List.of(), List.of()))), "p", "");
		assertEquals(List.of("b.P2"), plan.patches().get(0).dependsOn());
	}

	@Test
	void transformOwnedByPackage() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(mixin("a/M")),
				List.of(patch("a/P1", "One", List.of(), List.of()), patch("b/P2", "Two", List.of(), List.of())),
				List.of("b/x/T")), "p", "");
		assertEquals(List.of(
				new PlannedPatch("a.P1", "One", "", List.of("a/M"), List.of(), List.of()),
				new PlannedPatch("b.P2", "Two", "", List.of(), List.of("b/x/T"), List.of())), plan.patches());
	}

	@Test
	void sharedTransformInHiddenPatch() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(mixin("common/M")),
				List.of(patch("a/P1", "One", List.of("common/M", "common/T"), List.of()),
						patch("b/P2", "Two", List.of("common/M", "common/T"), List.of())),
				List.of("common/T")), "p", "");
		assertEquals(new PlannedPatch("shared-0", null, "", List.of("common/M"), List.of("common/T"), List.of()),
				plan.patches().get(2));
		assertEquals(3, plan.patches().size());
	}

	@Test
	void unownedTransformFails() {
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> PatchPlanner.plan(
				model(List.of(), List.of(patch("a/P", "P", List.of(), List.of())), List.of("z/Lonely")), "p", ""));
		assertTrue(e.getMessage().contains("z.Lonely"), e.getMessage());
	}

	private static OptionDecl option(String cls, String field) {
		return option(cls, field, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Ljava/lang/String;", true);
	}

	private static OptionDecl option(String cls, String field, int access, String desc, boolean constantInit) {
		return new OptionDecl(cls, field, desc, access, field, "", "", false, null, constantInit);
	}

	private static ProjectModel withOptions(List<PatchDecl> patches, List<OptionDecl> options) {
		return new ProjectModel(List.of(), patches, List.of(), options);
	}

	@Test
	void projectWithoutPatchClassesOwnsEveryOption() {
		OptionDecl a = option("x/Opts", "a");
		OptionDecl b = option("y/Other", "b");

		PatchPlan plan = PatchPlanner.plan(withOptions(List.of(), List.of(a, b)), "clone", "");

		assertEquals(List.of(a, b), plan.patches().get(0).options());
	}

	@Test
	void optionOnPatchClassBelongsToThatPatch() {
		// a/sub/Inner lies in a/'s package too; the option is still Inner's own.
		OptionDecl o = option("a/sub/Inner", "x");
		PatchPlan plan = PatchPlanner.plan(withOptions(List.of(patch("a/Outer", "Outer", List.of(), List.of()),
				patch("a/sub/Inner", "Inner", List.of(), List.of())), List.of(o)), "p", "");

		assertEquals(List.of(), plan.patches().get(0).options());
		assertEquals(List.of(o), plan.patches().get(1).options());
	}

	@Test
	void optionClassBelongsToThePatchOfItsPackageOrInclude() {
		OptionDecl inPackage = option("a/Opts", "x");
		OptionDecl included = option("lib/Shared", "y");
		PatchPlan plan = PatchPlanner.plan(withOptions(List.of(patch("a/P", "P", List.of("lib/Shared"), List.of())),
				List.of(inPackage, included)), "p", "");

		assertEquals(List.of(inPackage, included), plan.patches().get(0).options());
	}

	@Test
	void optionClassOfSeveralPatchesFails() {
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> PatchPlanner.plan(withOptions(
				List.of(patch("a/P", "P", List.of(), List.of()), patch("b/Q", "Q", List.of("a/Opts"), List.of())),
				List.of(option("a/Opts", "x"))), "p", ""));
		assertTrue(e.getMessage().contains("a.Opts.x belongs to several patches"), e.getMessage());
	}

	@Test
	void optionWithoutPatchFails() {
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> PatchPlanner.plan(withOptions(
				List.of(patch("a/P", "P", List.of(), List.of())), List.of(option("z/Opts", "x"))), "p", ""));
		assertTrue(e.getMessage().contains("z.Opts.x belongs to no @Patch"), e.getMessage());
	}

	@Test
	void badOptionFieldsFail() {
		int publicStatic = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC;
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> PatchPlanner.plan(withOptions(List.of(), List.of(
				option("o/O", "fin", publicStatic | Opcodes.ACC_FINAL, "Ljava/lang/String;", true),
				option("o/O", "inst", Opcodes.ACC_PUBLIC, "I", true),
				option("o/O", "dbl", publicStatic, "D", true),
				option("o/O", "computed", publicStatic, "Ljava/lang/String;", false))), "p", ""));
		assertEquals(List.of(
				"Option o.O.fin must not be final: javac copies a final constant into the code that reads it, so the value"
						+ " set when patching would not reach it",
				"Option o.O.inst must be static",
				"Option o.O.dbl has type double; options are String, boolean, int or long",
				"Option o.O.computed must be initialized with a constant, which is its default"), e.problems());
	}

	@Test
	void duplicateKeyInOnePatchFails() {
		OptionDecl first = option("a/P", "x");
		OptionDecl second = new OptionDecl("a/Opts", "y", "I", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "x", "", "", false, 0, true);
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> PatchPlanner.plan(withOptions(
				List.of(patch("a/P", "P", List.of(), List.of())), List.of(first, second)), "p", ""));
		assertTrue(e.getMessage().contains("Patch a.P has two options with key \"x\": a.P.x and a.Opts.y"), e.getMessage());
	}
}
