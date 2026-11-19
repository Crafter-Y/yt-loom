package ytloom.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;
import ytloom.gradle.mappings.MappingsBuild;

import java.net.URI;

/** Resolves the latest mappings build of the compile version and rewrites {@code yt-loom.lock}. */
@DisableCachingByDefault(because = "Asks GitHub for the latest release every time")
public abstract class RefreshMappingsTask extends DefaultTask {
	@Input
	public abstract Property<String> getRepository();

	@Input
	public abstract Property<String> getCompileVersion();

	@Input
	@Optional
	public abstract Property<String> getPinnedMappings();

	@Input
	public abstract Property<Boolean> getLocalSource();

	@Input
	public abstract Property<String> getApi();

	@Internal
	public abstract Property<String> getToken();

	@Internal
	public abstract RegularFileProperty getLockFile();

	public RefreshMappingsTask() {
		setGroup("yt-loom");
		setDescription("Updates yt-loom.lock to the latest mappings build of the compile version.");
		getOutputs().upToDateWhen(task -> false);
	}

	@TaskAction
	public void refresh() {
		if (getPinnedMappings().isPresent()) {
			getLogger().lifecycle("ytLoom.mappings is pinned to " + getPinnedMappings().get() + "; yt-loom.lock is not used.");
			return;
		}
		if (getLocalSource().get()) {
			getLogger().lifecycle("ytLoom.mappingsSource is set; mappings come from that folder and yt-loom.lock is not used.");
			return;
		}
		MappingsBuild latest = new LatestBuildResolver(URI.create(getApi().get()), getToken().getOrNull())
				.latest(getRepository().get(), getCompileVersion().get());
		MappingsLock.write(getLockFile().get().getAsFile().toPath(), latest);
		getLogger().lifecycle("yt-loom.lock now pins mappings " + latest);
	}
}
