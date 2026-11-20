package ytloom.build.plan;

import org.junit.jupiter.api.Test;
import ytloom.build.LoomBuildException;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.PatchDecl;
import ytloom.build.model.ProjectModel;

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
		return new ProjectModel(mixins, patches, Set.of());
	}

	@Test
	void defaultModelIsOnePatch() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(mixin("x/M1"), mixin("y/M2")), List.of()), "hide-ads", "Hides ads");
		assertEquals(List.of(new PlannedPatch("hide-ads", "hide-ads", "Hides ads", List.of("x/M1", "y/M2"), List.of())),
				plan.patches());
	}

	@Test
	void packageOwnership() {
		PatchPlan plan = PatchPlanner.plan(model(List.of(mixin("a/x/M1")), List.of(patch("a/HideAds", "Hide ads", List.of(), List.of()))), "p", "");
		assertEquals(List.of(new PlannedPatch("a.HideAds", "Hide ads", "", List.of("a/x/M1"), List.of())), plan.patches());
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
				new PlannedPatch("a.P1", "One", "", List.of("a/A"), List.of("shared-0")),
				new PlannedPatch("b.P2", "Two", "", List.of(), List.of("shared-0")),
				new PlannedPatch("shared-0", null, "", List.of("common/M"), List.of())), plan.patches());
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
}
