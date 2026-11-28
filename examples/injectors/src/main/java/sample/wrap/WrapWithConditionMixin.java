package sample.wrap;

import android.util.Log;
import youtube.InnerTubeRequest;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.WrapWithCondition;

import java.util.Map;

/** @WrapWithCondition lets a field write (or void call) through when the handler returns true; false would skip it. */
@Mixin(InnerTubeRequest.class)
public class WrapWithConditionMixin {
	@WrapWithCondition(method = "method_58045",
			at = @At(value = "FIELD", target = "Lyoutube/InnerTubeRequest;field_322907:Ljava/util/Map;", opcode = At.PUTFIELD))
	private boolean store(InnerTubeRequest request, Map<?, ?> map) {
		Log.i("yt-loom", "wrap with condition: storing the map");
		return true;
	}
}
