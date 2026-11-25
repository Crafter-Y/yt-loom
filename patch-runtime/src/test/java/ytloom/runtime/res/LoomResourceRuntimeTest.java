package ytloom.runtime.res;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;
import ytloom.api.res.ResourceContext;
import ytloom.api.res.ResourceTransformer;
import ytloom.runtime.LoomPatchException;
import ytloom.runtime.data.LoomDataCodec;
import ytloom.runtime.data.OptionEntry;
import ytloom.runtime.data.PatchEntry;
import ytloom.runtime.data.ResourceIndex;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.Writer;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoomResourceRuntimeTest {
	static final String ANDROID = "http://schemas.android.com/apk/res/android";

	/** Bundle data for prefix "p" adding the given {@code res/...} files; values files are those under values*. */
	static LoomResourceRuntime runtime(Path dir, Map<String, String> res) throws Exception {
		return runtime(dir, res, "sample");
	}

	static LoomResourceRuntime runtime(Path dir, Map<String, String> res, String bundleName) throws Exception {
		Path root = Files.createDirectories(dir.resolve(LoomDataCodec.resRoot("p")));
		List<String> files = new ArrayList<>();
		List<String> values = new ArrayList<>();
		for (Map.Entry<String, String> e : res.entrySet()) {
			Path file = root.resolve(e.getKey());
			Files.createDirectories(file.getParent());
			Files.writeString(file, e.getValue());
			(e.getKey().startsWith("res/values") ? values : files).add(e.getKey());
		}
		try (Writer w = Files.newBufferedWriter(dir.resolve(LoomDataCodec.resourceIndexPath("p")))) {
			LoomDataCodec.writeResourceIndex(new ResourceIndex(files, values), w);
		}
		ClassLoader loader = new URLClassLoader(new URL[]{dir.toUri().toURL()}, LoomResourceRuntimeTest.class.getClassLoader());
		return new LoomResourceRuntime(loader, "p", bundleName);
	}

	static LoomResourceRuntime transformsOnly(Path dir) throws Exception {
		return runtime(dir, Map.of());
	}

	static String internal(Class<?> cls) {
		return cls.getName().replace('.', '/');
	}

	@Test
	void addsFilesAndMergesValues(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));
		LoomResourceRuntime runtime = runtime(tmp.resolve("data"), Map.of(
				"res/drawable/loom_icon.xml", "<vector>loom</vector>",
				"res/values/strings.xml", "<resources><string name=\"loom_a\">A</string><string name=\"loom_b\">B</string></resources>"));

		runtime.addResources(app, "1.0.0");

		assertEquals("<vector>loom</vector>", app.read("res/drawable/loom_icon.xml"));
		String strings = app.read("res/values/strings.xml");
		assertTrue(strings.contains("<string name=\"greeting\">Hello</string>"), strings);
		assertTrue(strings.contains("<string name=\"loom_a\">A</string>"), strings);
		assertTrue(strings.contains("<string name=\"loom_b\">B</string>"), strings);
	}

	@Test
	void mergeKeepsNamespacePrefixes(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));
		LoomResourceRuntime runtime = runtime(tmp.resolve("data"), Map.of("res/values/strings.xml",
				"<resources xmlns:xliff=\"urn:oasis:names:tc:xliff:document:1.2\">"
						+ "<string name=\"loom_count\">Count <xliff:g id=\"n\">%d</xliff:g></string></resources>"));

		runtime.addResources(app, "1.0.0");

		Element root = parseNamespaceAware(app.read("res/values/strings.xml"));
		Element g = (Element) root.getElementsByTagNameNS("urn:oasis:names:tc:xliff:document:1.2", "g").item(0);
		assertEquals("n", g.getAttribute("id"));
	}

	@Test
	void mergeCreatesMissingValuesFile(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));
		LoomResourceRuntime runtime = runtime(tmp.resolve("data"), Map.of(
				"res/values-xx-rYY/strings.xml", "<resources><string name=\"loom_a\">X</string></resources>"));

		runtime.addResources(app, "1.0.0");

		assertTrue(app.read("res/values-xx-rYY/strings.xml").contains("<string name=\"loom_a\">X</string>"));
	}

	@Test
	void conflictFailsBeforeWritingAnything(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));
		app.write("res/values-de/other.xml", "<resources><string name=\"loom_x\">from another bundle</string></resources>");
		Map<String, String> before = app.snapshot();
		LoomResourceRuntime runtime = runtime(tmp.resolve("data"), Map.of(
				"res/drawable/loom_icon.xml", "<vector/>",
				"res/values/strings.xml", "<resources><string name=\"loom_a\">A</string><string name=\"loom_x\">X</string></resources>"));

		LoomPatchException e = assertThrows(LoomPatchException.class, () -> runtime.addResources(app, "1.0.0"));

		assertTrue(e.getMessage().contains("string/loom_x"), e.getMessage());
		assertTrue(e.getMessage().contains("sample"), e.getMessage());
		assertTrue(e.getMessage().contains("YouTube 1.0.0 does not have it"), e.getMessage());
		assertEquals(before, app.snapshot());
	}

	@Test
	void conflictNamesTheOtherYtLoomBundle(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));
		Map<String, String> res = Map.of("res/values/strings.xml", "<resources><string name=\"loom_x\">X</string></resources>");
		runtime(tmp.resolve("first"), res, "first-bundle").addResources(app, "1.0.0");

		LoomPatchException e = assertThrows(LoomPatchException.class,
				() -> runtime(tmp.resolve("second"), res, "second-bundle").addResources(app, "1.0.0"));

		assertTrue(e.getMessage().contains("Patch bundle second-bundle cannot add resource string/loom_x"), e.getMessage());
		assertTrue(e.getMessage().contains("patch bundle first-bundle already added it"), e.getMessage());
	}

	@Test
	void fileConflictsWithSameNameUnderOtherQualifier(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));
		app.write("res/drawable-hdpi/loom_icon.png", "png");
		LoomResourceRuntime runtime = runtime(tmp.resolve("data"), Map.of("res/drawable/loom_icon.xml", "<vector/>"));

		LoomPatchException e = assertThrows(LoomPatchException.class, () -> runtime.addResources(app, "1.0.0"));

		assertTrue(e.getMessage().contains("drawable/loom_icon"), e.getMessage());
	}

	public static class SetGreeting implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.strings("values").set("greeting", "It's \"new\"");
			if (!res.strings("values").get("greeting").equals("It's \"new\"")) throw new AssertionError("get after set");
		}
	}

	@Test
	void transformChangesString(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		transformsOnly(tmp.resolve("data")).runTransforms(app, "1.0.0", List.of(internal(SetGreeting.class)));

		String strings = app.read("res/values/strings.xml");
		assertTrue(strings.contains("<string name=\"greeting\">It\\'s \\\"new\\\"</string>"), strings);
		assertTrue(strings.contains("<string name=\"app_name\">YouTube</string>"), strings);
	}

	public static class FindMissing implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.xml("res/layout/main.xml").find("//ImageView");
		}
	}

	@Test
	void findWithoutMatchFails(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		LoomPatchException e = assertThrows(LoomPatchException.class, () ->
				transformsOnly(tmp.resolve("data")).runTransforms(app, "1.0.0", List.of(internal(FindMissing.class))));

		String message = e.getMessage() + " / " + e.getCause().getMessage();
		assertTrue(message.contains("res/layout/main.xml"), message);
		assertTrue(message.contains("//ImageView"), message);
		assertTrue(message.contains("1.0.0"), message);
		assertTrue(message.contains("FindMissing"), message);
	}

	public static class SetHeight implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.xml("res/layout/main.xml").find("//FrameLayout[@android:id='@+id/player']")
					.setAttribute("android:layout_height", "200dp");
			res.xml("res/layout/main.xml").find("//TextView").setAttribute("android:text", "Loom");
		}
	}

	@Test
	void setAttributeUsesAndroidNamespaceWithoutDuplicates(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		transformsOnly(tmp.resolve("data")).runTransforms(app, "1.0.0", List.of(internal(SetHeight.class)));

		Element frame = parseNamespaceAware(app.read("res/layout/main.xml"));
		assertEquals("200dp", frame.getAttributeNS(ANDROID, "layout_height"));
		assertEquals(3, frame.getAttributes().getLength(), "no duplicate attribute");
		Element text = (Element) frame.getElementsByTagName("TextView").item(0);
		assertEquals("Loom", text.getAttributeNS(ANDROID, "text"));
	}

	public static class MatchLiteral implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.xml("res/layout/main.xml").find("//TextView[@android:hint='@android:string/ok']").setAttribute("android:text", "single");
			res.xml("res/layout/main.xml").find("//TextView[@android:hint=\"@android:string/ok\"]").setAttribute("android:tag", "double");
		}
	}

	@Test
	void xpathLiteralWithPrefixStaysLiteral(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		transformsOnly(tmp.resolve("data")).runTransforms(app, "1.0.0", List.of(internal(MatchLiteral.class)));

		Element text = (Element) parseNamespaceAware(app.read("res/layout/main.xml")).getElementsByTagName("TextView").item(0);
		assertEquals("single", text.getAttributeNS(ANDROID, "text"));
		assertEquals("double", text.getAttributeNS(ANDROID, "tag"));
	}

	public static class AppendFragment implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.xml("res/layout/main.xml").find("//FrameLayout").append("<ImageView android:id=\"@+id/loom\"/><Space/>");
		}
	}

	@Test
	void appendAddsFragmentAsChildren(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		transformsOnly(tmp.resolve("data")).runTransforms(app, "1.0.0", List.of(internal(AppendFragment.class)));

		Element frame = parseNamespaceAware(app.read("res/layout/main.xml"));
		Element image = (Element) frame.getElementsByTagName("ImageView").item(0);
		assertEquals("@+id/loom", image.getAttributeNS(ANDROID, "id"));
		assertEquals(1, frame.getElementsByTagName("Space").getLength());
	}

	public static class Throws implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			throw new IllegalStateException("boom");
		}
	}

	@Test
	void transformExceptionNamesTransformAndVersion(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		LoomPatchException e = assertThrows(LoomPatchException.class, () ->
				transformsOnly(tmp.resolve("data")).runTransforms(app, "1.1.0", List.of(internal(Throws.class))));

		assertTrue(e.getMessage().contains(Throws.class.getName()) && e.getMessage().contains("1.1.0"), e.getMessage());
		assertEquals("boom", e.getCause().getMessage());
	}

	public static class EditThenFail implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.strings("values").set("greeting", "half done");
			res.xml("res/layout/main.xml").find("//ImageView");
		}
	}

	@Test
	void failedTransformLeavesNothingBehind(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));
		Map<String, String> before = app.snapshot();
		LoomResourceRuntime runtime = transformsOnly(tmp.resolve("data"));

		assertThrows(LoomPatchException.class, () -> runtime.runTransforms(app, "1.0.0", List.of(internal(EditThenFail.class))));

		assertEquals(before, app.snapshot(), "no partial edits");
		// A later patch editing the same file must not trip over a document left open.
		runtime.runTransforms(app, "1.0.0", List.of(internal(SetGreeting.class)));
		assertTrue(app.read("res/values/strings.xml").contains("It\\'s"));
	}

	public static class WriteOverOpened implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.strings("values").set("greeting", "stale");
			res.writeFile("res/values/strings.xml", "<resources><string name=\"greeting\">fresh</string></resources>"
					.getBytes(StandardCharsets.UTF_8));
		}
	}

	@Test
	void writeFileReplacesAnOpenedDocument(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		transformsOnly(tmp.resolve("data")).runTransforms(app, "1.0.0", List.of(internal(WriteOverOpened.class)));

		assertTrue(app.read("res/values/strings.xml").contains("fresh"));
	}

	public static class SetFrench implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.strings("values-fr").set("loom_hello", "Salut");
		}
	}

	@Test
	void setCreatesMissingStringsFile(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		transformsOnly(tmp.resolve("data")).runTransforms(app, "1.0.0", List.of(internal(SetFrench.class)));

		assertTrue(app.read("res/values-fr/strings.xml").contains("<string name=\"loom_hello\">Salut</string>"));
	}

	public static class MarkDrawable implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			String old = new String(res.readFile("res/drawable/existing.xml"), StandardCharsets.UTF_8);
			String changed = old.replace("<vector/>", "<vector loom=\"1\"/>");
			res.writeFile("res/drawable/existing.xml", changed.getBytes(StandardCharsets.UTF_8));
		}
	}

	@Test
	void transformReplacesRawFile(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		transformsOnly(tmp.resolve("data")).runTransforms(app, "1.0.0", List.of(internal(MarkDrawable.class)));

		assertEquals("<vector loom=\"1\"/>", app.read("res/drawable/existing.xml"));
	}

	public static class DeleteLayout implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.delete("res/layout/main.xml");
		}
	}

	@Test
	void transformDeletesFile(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		transformsOnly(tmp.resolve("data")).runTransforms(app, "1.0.0", List.of(internal(DeleteLayout.class)));

		assertFalse(Files.exists(app.root.resolve("res/layout/main.xml")));
	}

	public static class RemoveTitle implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.xml("res/layout/main.xml").find("//TextView").remove();
			res.strings("values-de").remove("greeting");
		}
	}

	@Test
	void removesElementAndString(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));

		transformsOnly(tmp.resolve("data")).runTransforms(app, "1.0.0", List.of(internal(RemoveTitle.class)));

		assertFalse(app.read("res/layout/main.xml").contains("TextView"));
		assertFalse(app.read("res/values-de/strings.xml").contains("greeting"));
	}

	static Element parseNamespaceAware(String xml) throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)))
				.getDocumentElement();
	}

	public static class Options {
		public static String greeting = "stale";
		public static boolean shout = true;
	}

	public static class GreetFromOptions implements ResourceTransformer {
		@Override
		public void apply(ResourceContext res) {
			res.strings("values").set("greeting", Options.shout ? Options.greeting.toUpperCase() : Options.greeting);
		}
	}

	@Test
	void transformsReadTheOptionValuesOrDefaults(@TempDir Path tmp) throws Exception {
		FakeResourceAdapter app = FakeResourceAdapter.youtube(tmp.resolve("app"));
		LoomResourceRuntime runtime = transformsOnly(tmp.resolve("data"));
		String owner = internal(Options.class);
		PatchEntry patch = new PatchEntry("x", "X", "", List.of(), List.of("1.0.0"), List.of(), List.of(
				new OptionEntry("greeting", OptionEntry.STRING, "o/Options", "greeting", "Hi", "", "", false, owner),
				new OptionEntry("shout", OptionEntry.BOOLEAN, "o/Options", "shout", false, "", "", false, owner)));

		runtime.setOptions(List.of(patch), Map.of("x", Map.of("greeting", "Hello")));
		runtime.runTransforms(app, "1.0.0", List.of(internal(GreetFromOptions.class)));

		String strings = app.read("res/values/strings.xml");
		assertTrue(strings.contains("<string name=\"greeting\">Hello</string>"), strings);
	}
}
