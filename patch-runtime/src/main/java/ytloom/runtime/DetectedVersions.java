package ytloom.runtime;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The YouTube version the core patch detected, per patching run, for the patches that run after it. A run is keyed by
 * the patcher's context object, held weakly and compared by identity.
 */
public final class DetectedVersions {
	private static final List<Map.Entry<WeakReference<Object>, String>> DETECTED = new ArrayList<>();
	private static volatile String lastDetected;

	private DetectedVersions() {
	}

	public static void remember(Object context, String version) {
		synchronized (DETECTED) {
			for (Iterator<Map.Entry<WeakReference<Object>, String>> it = DETECTED.iterator(); it.hasNext(); ) {
				Object key = it.next().getKey().get();
				if (key == null || key == context) it.remove();
			}
			DETECTED.add(Map.entry(new WeakReference<>(context), version));
			lastDetected = version;
		}
	}

	public static String detected(Object context) {
		synchronized (DETECTED) {
			for (Map.Entry<WeakReference<Object>, String> e : DETECTED) {
				if (e.getKey().get() == context) return e.getValue();
			}
		}
		throw new LoomPatchException("The yt-loom core patch has not run in this patching run; it detects the YouTube version");
	}

	/** The version the last core patch detected; for patcher hooks that get no context. */
	public static String lastDetected() {
		String version = lastDetected;
		if (version == null) throw new LoomPatchException("The yt-loom core patch has not detected a YouTube version yet");
		return version;
	}
}
