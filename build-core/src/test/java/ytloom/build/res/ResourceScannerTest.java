package ytloom.build.res;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ytloom.build.LoomBuildException;
import ytloom.build.res.ProjectResources.FileRes;
import ytloom.build.res.ProjectResources.ValueRes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourceScannerTest {
	static void write(Path res, String path, String text) throws IOException {
		Path file = res.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	@Test
	void scansFilesAndValues(@TempDir Path res) throws IOException {
		write(res, "drawable/loom_icon.xml", "<vector/>");
		write(res, "values/strings.xml", "<resources><string name=\"loom_a\">A</string><string name=\"loom_b\">B</string></resources>");
		write(res, "values-de/strings.xml", "<resources><string name=\"loom_a\">A</string></resources>");
		write(res, "interpolator/loom_ease.xml", "<linearInterpolator/>");

		ProjectResources scanned = ResourceScanner.scan(res);

		assertEquals(List.of(new FileRes("drawable", "loom_icon", "res/drawable/loom_icon.xml"),
				new FileRes("interpolator", "loom_ease", "res/interpolator/loom_ease.xml")), scanned.files());
		assertEquals(List.of(
				new ValueRes("string", "loom_a", "res/values/strings.xml"),
				new ValueRes("string", "loom_b", "res/values/strings.xml"),
				new ValueRes("string", "loom_a", "res/values-de/strings.xml")), scanned.values());
	}

	@Test
	void valueTypeComesFromTagOrItemType(@TempDir Path res) throws IOException {
		write(res, "values/ids.xml", "<resources><item type=\"id\" name=\"loom_id\"/><string-array name=\"loom_list\"/></resources>");

		ProjectResources scanned = ResourceScanner.scan(res);

		assertEquals(List.of(new ValueRes("id", "loom_id", "res/values/ids.xml"),
				new ValueRes("array", "loom_list", "res/values/ids.xml")), scanned.values());
	}

	@Test
	void ignoresSystemFiles(@TempDir Path res) throws IOException {
		write(res, ".DS_Store", "x");
		write(res, "drawable/.DS_Store", "x");
		write(res, "values/Thumbs.db", "x");
		write(res, "values/desktop.ini", "x");
		write(res, "drawable/loom_icon.xml", "<vector/>");

		ProjectResources scanned = ResourceScanner.scan(res);

		assertEquals(List.of(new FileRes("drawable", "loom_icon", "res/drawable/loom_icon.xml")), scanned.files());
	}

	@Test
	void valueNamesMayUseCapitalsAndDots(@TempDir Path res) throws IOException {
		write(res, "values/attrs.xml", "<resources><attr name=\"loomColor\" format=\"color\"/><style name=\"Theme.Loom\"/></resources>");

		ProjectResources scanned = ResourceScanner.scan(res);

		assertEquals(List.of(new ValueRes("attr", "loomColor", "res/values/attrs.xml"),
				new ValueRes("style", "Theme.Loom", "res/values/attrs.xml")), scanned.values());
	}

	@Test
	void declarationsThatAreNotResourcesAreSkipped(@TempDir Path res) throws IOException {
		write(res, "values/strings.xml", "<resources><eat-comment/><skip/><public type=\"string\" name=\"x\" id=\"0x7f010000\"/>"
				+ "<string name=\"loom_a\">A</string></resources>");

		ProjectResources scanned = ResourceScanner.scan(res);

		assertEquals(List.of(new ValueRes("string", "loom_a", "res/values/strings.xml")), scanned.values());
	}

	@Test
	void malformedValuesFileFails(@TempDir Path res) throws IOException {
		write(res, "values/strings.xml", "<resources><string name=\"loom_a\">A</resources>");
		write(res, "values/colors.xml", "<color name=\"loom_c\">#fff</color>");

		LoomBuildException e = assertThrows(LoomBuildException.class, () -> ResourceScanner.scan(res));

		assertTrue(e.getMessage().contains("res/values/strings.xml: not valid XML"), e.getMessage());
		assertTrue(e.getMessage().contains("res/values/colors.xml: the root element must be <resources>"), e.getMessage());
	}

	@Test
	void fileNamesMustBeLowercase(@TempDir Path res) throws IOException {
		write(res, "drawable/LoomIcon.xml", "<vector/>");

		LoomBuildException e = assertThrows(LoomBuildException.class, () -> ResourceScanner.scan(res));

		assertTrue(e.getMessage().contains("LoomIcon"), e.getMessage());
	}

	@Test
	void unknownDirFails(@TempDir Path res) throws IOException {
		write(res, "pictures/loom.png", "x");

		LoomBuildException e = assertThrows(LoomBuildException.class, () -> ResourceScanner.scan(res));

		assertTrue(e.getMessage().contains("pictures"), e.getMessage());
	}

	@Test
	void missingDirIsEmpty(@TempDir Path tmp) {
		ProjectResources scanned = ResourceScanner.scan(tmp.resolve("res"));

		assertTrue(scanned.files().isEmpty() && scanned.values().isEmpty());
	}
}
