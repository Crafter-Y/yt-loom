package ytloom.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.options.Option;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.jvm.toolchain.JavaToolchainService;
import org.gradle.process.ExecOperations;
import ytloom.gradle.patch.PatchCommand;
import ytloom.gradle.patch.PatcherCli;

import javax.inject.Inject;
import java.io.File;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Patches one configured version's APK with the project's bundle, using the patcher's own CLI at the pinned version.
 * {@code --args} reaches the CLI's {@code patch} command, so other bundles, patch selection and options work as with
 * the CLI itself. Always runs: patching is an action, like {@code run}.
 */
public abstract class PatchApkTask extends DefaultTask {
	@Input
	public abstract Property<String> getPatcher();

	@Internal
	public abstract RegularFileProperty getBundle();

	/** Configured version → its verified APK. */
	@Internal
	public abstract MapProperty<String, File> getApks();

	@Internal
	public abstract Property<String> getYoutubeVersion();

	@Option(option = "youtube-version", description = "The configured YouTube version to patch; default the compile version.")
	public void setYoutubeVersionOption(String version) {
		getYoutubeVersion().set(version);
	}

	@Internal
	public abstract DirectoryProperty getOutputDir();

	@Internal
	public abstract Property<String> getProjectName();

	/** Null to let the patcher use its default keystore. */
	@Internal
	public abstract RegularFileProperty getKeystore();

	@Internal
	public abstract ListProperty<String> getPatcherArgs();

	@Option(option = "args", description = "Arguments for the patcher CLI's patch command, e.g. --args=\"-d 'Some patch'\".")
	public void setPatcherArgsOption(String commandLine) {
		getPatcherArgs().addAll(PatchCommand.split(commandLine));
	}

	@Internal
	public abstract DirectoryProperty getPatchersDir();

	@Internal
	public abstract DirectoryProperty getPatcherTempDir();

	@Internal
	public abstract Property<Boolean> getOffline();

	@Inject
	protected abstract ExecOperations getExecOperations();

	@Inject
	protected abstract JavaToolchainService getToolchains();

	public PatchApkTask() {
		getOutputs().upToDateWhen(task -> false);
	}

	private PatcherCli cli() {
		return getPatcher().get().equals(PatcherCli.MORPHE.id()) ? PatcherCli.MORPHE : PatcherCli.REVANCED;
	}

	@TaskAction
	public void patch() {
		PatcherCli cli = cli();
		String version = getYoutubeVersion().get();
		Map<String, File> apks = getApks().get();
		File apk = apks.get(version);
		if (apk == null) {
			throw new GradleException("YouTube " + version + " is not a configured version; configured: "
					+ String.join(", ", apks.keySet().stream().sorted(Comparator.comparing(YoutubeVersion::parse)).toList()));
		}
		Path jar = cli.ensureJar(getPatchersDir().get().getAsFile().toPath(), getOffline().get(), getLogger());
		Path output = getOutputDir().get().getAsFile().toPath()
				.resolve(getProjectName().get() + "-" + version + "-" + cli.id() + ".apk");
		Path keystore = getKeystore().isPresent() ? getKeystore().get().getAsFile().toPath() : null;
		List<String> args = PatchCommand.arguments(cli, getBundle().get().getAsFile().toPath(), apk.toPath(), output,
				getPatcherTempDir().get().getAsFile().toPath(), keystore, getPatcherArgs().get());

		// Morphe's CLI needs Java 21; the ReVanced one runs on it too.
		JavaLauncher java = getToolchains().launcherFor(spec -> spec.getLanguageVersion().set(JavaLanguageVersion.of(21))).get();
		File workingDir = getPatcherTempDir().get().getAsFile();
		workingDir.mkdirs();
		getLogger().lifecycle("Patching YouTube {} with the {} CLI {}", version, cli.displayName(), cli.version());
		getExecOperations().javaexec(spec -> {
			spec.setExecutable(java.getExecutablePath().getAsFile());
			spec.classpath(jar.toFile());
			spec.getMainClass().set(PatcherCli.mainClass(jar));
			spec.args(args);
			spec.setWorkingDir(workingDir);
		});
		if (args.contains(output.toString())) getLogger().lifecycle("Patched APK: {}", output);
	}
}
