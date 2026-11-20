package ytloom.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;
import ytloom.build.bundle.BackendSpec;
import ytloom.build.bundle.BundleInfo;
import ytloom.build.bundle.BundleWriter;
import ytloom.build.ext.ProjectPrefix;

import java.io.File;

/** Packs the data of {@code buildLoomData} with one patcher's runtime into a bundle ({@code .rvp} or {@code .mpp}). */
@DisableCachingByDefault(because = "The bundle manifest carries a build timestamp")
public abstract class GenerateBundleTask extends DefaultTask {
	@InputDirectory
	@PathSensitive(PathSensitivity.RELATIVE)
	public abstract DirectoryProperty getDataDir();

	/** patch-runtime and the patcher's backend runtime. */
	@Classpath
	public abstract ConfigurableFileCollection getRuntimeJars();

	/** yt-loom's api; its resource API ships as patch code for resource transforms. */
	@Classpath
	public abstract ConfigurableFileCollection getApiJar();

	/** {@link BackendSpec} name. */
	@Input
	public abstract Property<String> getBackend();

	@Input
	public abstract Property<String> getPrefixId();

	@Input
	public abstract Property<String> getBundleName();

	@Input
	@Optional
	public abstract Property<String> getBundleDescription();

	@Input
	public abstract Property<String> getBundleVersion();

	@Input
	public abstract Property<String> getPatcherVersion();

	@OutputFile
	public abstract RegularFileProperty getOutputFile();

	public GenerateBundleTask() {
		setGroup("yt-loom");
	}

	@TaskAction
	public void generate() {
		String prefixId = getPrefixId().get();
		BundleInfo info = new BundleInfo(getBundleName().get(), getBundleDescription().getOrElse(""), getBundleVersion().get(),
				"", "", "", "", "GPL-3.0-only", getPatcherVersion().get());
		BundleWriter.write(BackendSpec.valueOf(getBackend().get()), new ProjectPrefix(prefixId, "ytloom/p/" + prefixId),
				getDataDir().get().getAsFile().toPath(), getRuntimeJars().getFiles().stream().map(File::toPath).toList(),
				getApiJar().getSingleFile().toPath(), info,
				getOutputFile().get().getAsFile().toPath());
		getLogger().lifecycle("yt-loom: wrote " + getOutputFile().get().getAsFile());
	}
}
