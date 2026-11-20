package ytloom.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;

/**
 * Prints the warnings {@code buildLoomData} found. It has no outputs, so it runs on every build and the warnings show
 * even when {@code buildLoomData} is up to date or comes from the build cache.
 */
@DisableCachingByDefault(because = "Only prints")
public abstract class ReportLoomWarningsTask extends DefaultTask {
	@InputFile
	@Optional
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getWarningsFile();

	public ReportLoomWarningsTask() {
		setGroup("yt-loom");
		setDescription("Prints the warnings of buildLoomData.");
	}

	@TaskAction
	public void report() {
		File file = getWarningsFile().get().getAsFile();
		if (!file.isFile()) return;
		try {
			for (String warning : Files.readAllLines(file.toPath())) {
				if (!warning.isBlank()) getLogger().warn("yt-loom: " + warning);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
