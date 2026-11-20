package sample;

import android.content.res.Configuration;
import com.google.android.apps.youtube.app.playlist.customthumbnail.generatedthumbnail.GeneratedThumbnailsSelectorFragmentPeer;

/** Compiles only against the publicized named jar: getConfiguration() is private in YouTube. */
public final class Probe {
	private Probe() {
	}

	public static Configuration configuration(GeneratedThumbnailsSelectorFragmentPeer peer) {
		return peer.getConfiguration();
	}
}
