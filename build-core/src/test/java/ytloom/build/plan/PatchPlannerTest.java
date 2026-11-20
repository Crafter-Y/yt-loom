package ytloom.build.plan;

import org.junit.jupiter.api.Test;
import ytloom.build.LoomBuildException;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.PatchDecl;
import ytloom.build.model.ProjectModel;
import ytloom.build.model.TransformDecl;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PatchPlannerTest {
	private static MixinDecl mixin(String name) {
		return new MixinDecl(name, List.of("com/example/Player"), List.of(), List.of(), List.of(), Set.of("()V"));
	}

	private static PatchDecl patch(String cls, String name, List<String> include, List<String> dependsOn) {
		return new PatchDecl(cls, name, "", include, dependsOn);
	}

	private static ProjectModel model(List<MixinDecl> mixins, List<PatchDecl> patches) {
		return model(mixins, patches, List.of());
	}

	private static ProjectModel model(List<MixinDecl> mixins, List<PatchDecl> patches, List<String> transforms) {
		return new ProjectModel(mixins, patches, Set.of(),
				transforms.stream().map(t -> new TransformDecl(t, true, true)).toList());
	}

	@Test
	void defaultModelIsOnePatch() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(mixin("x/M1"), mixin("y/M2")), List.of()), "hide-ads", "Hides ads");
		assertEquals(List.of(new PlannedPatch("hide-ads", "hide-ads", "Hides ads", List.of("x/M1", "y/M2"), List.of(), List.of())),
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
		assertThrows(LoomBuildException.class, () -> PatchPlanner.plan(
				model(List.of(mixin("ab/M1")), List.of(patch("a/HideAds", "Hide ads", List.of(), List.of()))), "p", ""));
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
	void transformInDefaultModel() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(), List.of(), List.of("x/T")), "p", "");
		assertEquals(List.of("x/T"), plan.patches().get(0).transforms());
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
}
