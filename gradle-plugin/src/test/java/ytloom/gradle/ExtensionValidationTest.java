package ytloom.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExtensionValidationTest {
	private YtLoomExtension extension() {
		Project project = ProjectBuilder.builder().build();
		project.getPluginManager().apply("yt-loom");
		return project.getExtensions().getByType(YtLoomExtension.class);
	}

	@Test
	void emptyVersionsFails() {
		YtLoomExtension ext = extension();
		GradleException e = assertThrows(GradleException.class, () -> YtLoomExtension.validate(ext));
		assertTrue(e.getMessage().contains("versions"), e.getMessage());
	}

	@Test
	void compileVersionOutsideVersionsFails() {
		YtLoomExtension ext = extension();
		ext.getVersions().set(List.of("20.21.37", "20.30.1"));
		ext.getCompileVersion().set("1.0.0");
		GradleException e = assertThrows(GradleException.class, () -> YtLoomExtension.validate(ext));
		assertTrue(e.getMessage().contains("1.0.0"), e.getMessage());
		assertTrue(e.getMessage().contains("20.21.37, 20.30.1"), e.getMessage());
	}

	@Test
	void compileVersionDefaultsToNewest() {
		YtLoomExtension ext = extension();
		ext.getVersions().set(List.of("20.21.37", "20.30.1"));
		YtLoomExtension.validate(ext);
		assertEquals("20.30.1", ext.getCompileVersion().get());
	}

	@Test
	void malformedMappingsFails() {
		YtLoomExtension ext = extension();
		ext.getVersions().set(List.of("20.21.37"));
		ext.getMappings().set("20.21.37");
		GradleException e = assertThrows(GradleException.class, () -> YtLoomExtension.validate(ext));
		assertTrue(e.getMessage().contains("<version>+build.<N>"), e.getMessage());
	}
}
