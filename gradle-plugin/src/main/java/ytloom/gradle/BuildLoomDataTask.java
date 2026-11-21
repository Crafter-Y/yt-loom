package ytloom.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import ytloom.build.LoomBuildException;
import ytloom.build.LoomBuildInput;
import ytloom.build.LoomDataBuilder;
import ytloom.build.ext.ProjectPrefix;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Build pipeline steps 1-6: per-version extension dex and patch data under {@code build/yt-loom/data}. */
@CacheableTask
public abstract class BuildLoomDataTask extends DefaultTask {
	@Classpath
	public abstract ConfigurableFileCollection getClassesDirs();

	/** Runtime dependencies (jars), shipped relocated in the extension. */
	@Classpath
	public abstract ConfigurableFileCollection getRuntimeJars();

	@Classpath
	public abstract ConfigurableFileCollection getApiJar();

	@Classpath
	public abstract ConfigurableFileCollection getNamedJar();

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getAndroidJar();

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getNamedMappings();

	/** Snapshots and APKs as tracked inputs; {@link #getSnapshots()}/{@link #getApks()} say which version each is. */
	@InputFiles
	@PathSensitive(PathSensitivity.NONE)
	public abstract ConfigurableFileCollection getVersionFiles();

	@Internal
	public abstract MapProperty<String, File> getSnapshots();

	@Internal
	public abstract MapProperty<String, File> getApks();

	/** The verified MD5 of each version's APK; keys the resource name cache. */
	@Input
	public abstract MapProperty<String, String> getApkMd5s();

	@Input
	public abstract ListProperty<String> getVersions();

	@Input
	public abstract Property<String> getCompileVersion();

	@Input
	public abstract Property<String> getPrefixId();

	@Input
	public abstract Property<String> getProjectName();

	@Input
	@Optional
	public abstract Property<String> getProjectDescription();

	/** The project's {@code src/main/res}; absent when the project adds no resources. */
	@InputDirectory
	@Optional
	@PathSensitive(PathSensitivity.RELATIVE)
	public abstract DirectoryProperty getResDir();

	@Input
	public abstract Property<String> getResourcePrefix();

	/** aapt2 (the SDK's or Google's); set only when {@link #getResDir()} is. */
	@InputFile
	@Optional
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getAapt2();

	/** Resource names per APK MD5, shared across projects. */
	@Internal
	public abstract DirectoryProperty getResourceCacheDir();

	/** The warnings found, one per line; {@code reportLoomWarnings} prints them on every build. */
	@OutputFile
	public abstract RegularFileProperty getWarningsFile();

	@OutputDirectory
	public abstract DirectoryProperty getOutputDir();

	public BuildLoomDataTask() {
		setGroup("yt-loom");
		setDescription("Builds the per-version extension dex and patch data of the mixins and resources.");
	}

	@TaskAction
	public void build() {
		Path out = getOutputDir().get().getAsFile().toPath();
		clear(out);
		LoomBuildInput input = new LoomBuildInput(ProjectPrefix.ofId(getPrefixId().get()),
				getProjectName().get(), getProjectDescription().getOrElse(""), getVersions().get(), getCompileVersion().get(),
				paths(getClassesDirs().getFiles().stream().filter(File::exists).toList()),
				paths(getRuntimeJars().getFiles().stream().filter(File::isFile).toList()),
				getApiJar().getSingleFile().toPath(), getNamedJar().getSingleFile().toPath(),
				getAndroidJar().get().getAsFile().toPath(), getNamedMappings().get().getAsFile().toPath(),
				pathMap(getSnapshots().get()), pathMap(getApks().get()), getApkMd5s().get(), path(getResDir()), getResourcePrefix().get(),
				getAapt2().isPresent() ? getAapt2().get().getAsFile().toPath() : null,
				getResourceCacheDir().get().getAsFile().toPath());
		Path warningsFile = getWarningsFile().get().getAsFile().toPath();
		try {
			// Cleared first, so a failing build leaves no warnings of an earlier run behind.
			Files.write(warningsFile, List.of());
			Files.write(warningsFile, LoomDataBuilder.build(input, out));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (LoomBuildException e) {
			throw new GradleException("yt-loom found problems in the project:\n" + e.getMessage(), e);
		}
	}

	private static Path path(DirectoryProperty dir) {
		return dir.isPresent() ? dir.get().getAsFile().toPath() : null;
	}

	private static List<Path> paths(List<File> files) {
		return files.stream().map(File::toPath).toList();
	}

	private static Map<String, Path> pathMap(Map<String, File> files) {
		Map<String, Path> map = new LinkedHashMap<>();
		files.forEach((k, v) -> map.put(k, v.toPath()));
		return map;
	}

	private static void clear(Path dir) {
		if (!Files.exists(dir)) return;
		try (Stream<Path> walk = Files.walk(dir)) {
			for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
				if (!p.equals(dir)) Files.delete(p);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
