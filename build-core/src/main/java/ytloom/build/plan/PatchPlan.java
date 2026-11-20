package ytloom.build.plan;

import java.util.List;

/** The patches a project produces: named ones first (by id), then hidden shared ones. */
public record PatchPlan(List<PlannedPatch> patches) {
}
