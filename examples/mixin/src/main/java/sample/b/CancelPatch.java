package sample.b;

import sample.common.SharedMixin;
import ytloom.api.Patch;

@Patch(name = "CancelPatch", description = "Stops reporting video ids to the ad signals", include = SharedMixin.class)
final class CancelPatch {
}
