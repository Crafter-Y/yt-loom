package ytloom.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/** Reports the newest mappings release, which setup looked up past Gradle's cache because this task was requested. */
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
		setDescription("Looks up the newest mappings release now instead of within Gradle's 24-hour cache.");
		getOutputs().upToDateWhen(task -> false);
	}

	@TaskAction
	public void refresh() {
		if (getPinnedMappings().isPresent()) {
			getLogger().lifecycle("ytLoom.mappings is pinned to " + getPinnedMappings().get() + "; nothing to refresh.");
		} else if (getLocalSource().get()) {
			getLogger().lifecycle("ytLoom.mappingsSource is set; mappings come from that folder.");
		} else {
			getLogger().lifecycle("Newest mappings release: " + getResolvedBuild().get());
		}
	}
}
