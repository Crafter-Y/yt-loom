package ytloom.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/**
 * Reports the mappings build {@code yt-loom.lock} now pins. The work happens in the plugin's setup, which runs before
 * any task: when this task is requested, setup ignores the lock, resolves the latest build without Gradle's cache of
 * version listings and rewrites the lock.
 */
@DisableCachingByDefault(because = "Only reports what setup resolved")
public abstract class RefreshMappingsTask extends DefaultTask {
	@Input
	@Optional
	public abstract Property<String> getPinnedMappings();

	@Input
	public abstract Property<Boolean> getLocalSource();

	@Internal
	public abstract Property<String> getResolvedBuild();

	public RefreshMappingsTask() {
		setGroup("yt-loom");
		setDescription("Updates yt-loom.lock to the latest mappings build of the compile version.");
		getOutputs().upToDateWhen(task -> false);
	}

	@TaskAction
	public void refresh() {
		if (getPinnedMappings().isPresent()) {
			getLogger().lifecycle("ytLoom.mappings is pinned to " + getPinnedMappings().get() + "; yt-loom.lock is not used.");
		} else if (getLocalSource().get()) {
			getLogger().lifecycle("ytLoom.mappingsSource is set; mappings come from that folder and yt-loom.lock is not used.");
		} else {
			getLogger().lifecycle("yt-loom.lock now pins mappings " + getResolvedBuild().get());
		}
	}
}
