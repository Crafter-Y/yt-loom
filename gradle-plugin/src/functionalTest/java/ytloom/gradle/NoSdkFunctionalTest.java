package ytloom.gradle;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A project on a machine without an Android SDK: the Android classes and aapt2 come from Maven repositories. The
 * first run downloads android-all (about 185 MB) into the TestKit Gradle home.
 */
class NoSdkFunctionalTest {
	@Test
	void buildsWithoutSdk() throws Exception {
		FunctionalProject p = MixinFunctionalTest.project("nosdk", "");
		p.gradleProperties("");
		p.write("src/main/res/values/strings.xml", ResourceFunctionalTest.strings("consumer_hello"));
		p.write("src/main/java/com/example/test/Rename.java", ResourceFunctionalTest.TRANSFORM);
		p.write("src/main/java/com/example/test/UsesAndroid.java", "package com.example.test;\n"
				+ "import android.content.Context;\nimport ytloom.api.LoomResources;\n"
				+ "public class UsesAndroid {\n\tint id(Context c) { return LoomResources.id(c, \"string\", \"consumer_hello\"); }\n}\n");
		Map<String, String> environment = new HashMap<>(System.getenv());
		environment.remove("ANDROID_HOME");
		environment.remove("ANDROID_SDK_ROOT");

		BuildResult result = p.runner("generateRevancedPatch", "--info").withEnvironment(environment).build();

		assertEquals(TaskOutcome.SUCCESS, result.task(":generateRevancedPatch").getOutcome());
		assertTrue(result.getOutput().contains("no Android SDK found, using org.robolectric:android-all"), result.getOutput());
		List<String> entries = MixinFunctionalTest.entries(p.dir.resolve("build/libs/consumer-1.0.rvp"));
		assertTrue(entries.contains("loom/consumer/res/res/values/strings.xml"), entries.toString());
		assertTrue(entries.contains("loom/consumer/1.0.0/extension.dex"), entries.toString());
	}
}
