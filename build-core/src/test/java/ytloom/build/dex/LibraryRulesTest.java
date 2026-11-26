package ytloom.build.dex;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LibraryRulesTest {
	static final String ROOT = "p/lib/";
	static final Map<String, String> RELOCATION = Map.of(
			"okhttp3/", ROOT + "okhttp3/",
			"okhttp3/internal/", ROOT + "okhttp3/internal/",
			"okio/", ROOT + "okio/",
			"com/squareup/moshi/", ROOT + "com/squareup/moshi/");

	static String relocate(String line) {
		return LibraryRules.relocate(line, RELOCATION, ROOT);
	}

	@Test
	void classAndPackageNamesMove() {
		assertEquals("-keep class p.lib.okhttp3.internal.Util { *; }", relocate("-keep class okhttp3.internal.Util { *; }"));
		assertEquals("-dontwarn p.lib.okio.**", relocate("-dontwarn okio.**"));
		assertEquals("-keepclassmembers class * { @p.lib.com.squareup.moshi.Json <fields>; }",
				relocate("-keepclassmembers class * { @com.squareup.moshi.Json <fields>; }"));
	}

	@Test
	void wildcardAboveTheLibraryPackagesMoves() {
		assertEquals("-keep class p.lib.com.squareup.** { *; }", relocate("-keep class com.squareup.** { *; }"));
	}

	@Test
	void otherNamesAndCommentsStay() {
		assertEquals("-keep class * extends java.lang.Exception", relocate("-keep class * extends java.lang.Exception"));
		assertEquals("-dontwarn org.conscrypt.**", relocate("-dontwarn org.conscrypt.**"));
		assertEquals("-keepattributes Signature,*Annotation* ", relocate("-keepattributes Signature,*Annotation* # okio.Buffer"));
	}
}
