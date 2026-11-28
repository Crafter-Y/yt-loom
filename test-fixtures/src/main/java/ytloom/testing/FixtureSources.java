package ytloom.testing;

import java.util.Map;

/**
 * Java sources of the fixture world: YouTube "1.0.0" and "1.1.0" in official (obfuscated) names, and the named jar
 * of 1.0.0 (already public, as part 1's publicizer leaves it). Names follow the table in {@link FixtureWorld}.
 */
public final class FixtureSources {
	private FixtureSources() {
	}

	private static final String KEPT_NAME = "package com.example;\npublic class KeptName {\n\tpublic void keep() {}\n}\n";

	public static final Map<String, String> NAMED = Map.of(
			"com.example.Player", "package com.example;\n"
					+ "public class Player {\n"
					+ "\tpublic static Video lastPlayed;\n"
					+ "\tpublic static boolean shown;\n"
					+ "\tpublic static int lastLoaded;\n"
					+ "\tpublic int level;\n"
					+ "\tpublic void play(Video video) { lastPlayed = video; }\n"
					+ "\tpublic int secret() { return 3; }\n"
					+ "\tpublic static Player create() { return new Player(); }\n"
					+ "\tpublic int volume() { return 7; }\n"
					+ "\tpublic void seek(long position, double speed) {}\n"
					+ "\tpublic void nop() {}\n"
					+ "\tpublic void legacy() {}\n"
					+ "\tpublic void load(int id) { lastLoaded = id; }\n"
					+ "\tpublic String toString() { return super.toString(); }\n"
					+ "\tpublic void load(String url) {}\n"
					+ "\tpublic Player() {}\n"
					+ "\tpublic Player(int mode) {}\n"
					+ "\tpublic Player(Video video) { this(video.isAd() ? 1 : 0); }\n"
					+ "\tpublic static boolean flag(long id, boolean def) { return def; }\n"
					+ "\tpublic void render(Video video) {\n"
					+ "\t\tVideo previous = lastPlayed;\n"
					+ "\t\tboolean ad = video.isAd(); boolean again = video.isAd();\n"
					+ "\t\tboolean on = flag(111L, false); boolean off = flag(222L, false);\n"
					+ "\t\tVideo made = new Video(); lastPlayed = made; load(5); load(secret());\n"
					+ "\t\tshown = off; seek(previous == null ? 1L : 2L, 1.5);\n"
					+ "\t}\n"
					+ "}\n",
			"com.example.Video", "package com.example;\npublic class Video {\n\tpublic boolean isAd() { return false; }\n\tpublic final String title() { return \"video\"; }\n}\n",
			"com.example.Clip", "package com.example;\npublic class Clip extends Video implements Listener {\n\tpublic void onEvent(Video video) {}\n}\n",
			"com.example.Gone", "package com.example;\npublic class Gone {\n\tpublic void run() {}\n}\n",
			"com.example.Listener", "package com.example;\npublic interface Listener {\n\tvoid onEvent(Video video);\n}\n",
			"com.example.KeptName", KEPT_NAME);

	public static final Map<String, String> OFFICIAL_1_0_0 = Map.of(
			"a", "public class a {\n"
					+ "\tpublic static b a;\n"
					+ "\tpublic static boolean b;\n"
					+ "\tpublic static int c;\n"
					+ "\tpublic final int d = Integer.parseInt(\"3\");\n"
					+ "\tpublic void a(b video) { a = video; }\n"
					+ "\tprivate int b() { return 3; }\n"
					+ "\tpublic static a c() { return new a(); }\n"
					+ "\tpublic int d() { return 7; }\n"
					+ "\tpublic void e(long position, double speed) {}\n"
					+ "\tpublic void f() {}\n"
					+ "\tpublic void g() {}\n"
					+ "\tpublic void h(int id) { c = id; }\n"
					+ "\tpublic void i(String url) {}\n"
					+ "\tpublic String toString() { return super.toString(); }\n"
					+ "\tpublic a() {}\n"
					+ "\tpublic a(int mode) {}\n"
					+ "\tpublic a(b video) { this(video.a() ? 1 : 0); }\n"
					+ "\tpublic static boolean j(long id, boolean def) { return def; }\n"
					+ "\tpublic void k(b video) {\n"
					+ "\t\tb previous = a;\n"
					+ "\t\tboolean ad = video.a(); boolean again = video.a();\n"
					+ "\t\tboolean on = j(111L, false); boolean off = j(222L, false);\n"
					+ "\t\tb made = new b(); a = made; h(5); h(b());\n"
					+ "\t\tb = off; e(previous == null ? 1L : 2L, 1.5);\n"
					+ "\t}\n"
					+ "}\n",
			"b", "public class b {\n\tpublic boolean a() { return false; }\n\tpublic final String b() { return \"video\"; }\n}\n",
			"i", "public class i extends b implements g {\n\tpublic void a(b video) {}\n}\n",
			"e", "public class e {\n\tpublic void a() {}\n}\n",
			"g", "public interface g {\n\tvoid a(b video);\n}\n",
			"com.example.KeptName", KEPT_NAME);

	public static final Map<String, String> OFFICIAL_1_1_0 = Map.of(
			"c", "public class c {\n"
					+ "\tpublic static d a;\n"
					+ "\tpublic static boolean b;\n"
					+ "\tpublic static int c;\n"
					+ "\tpublic final int d = Integer.parseInt(\"3\");\n"
					+ "\tpublic void b(d video) { a = video; }\n"
					+ "\tprivate int c() { return 3; }\n"
					+ "\tpublic static c d() { return new c(); }\n"
					+ "\tpublic int e() { return 7; }\n"
					+ "\tpublic void f(long position, double speed) {}\n"
					+ "\tpublic void g() {}\n"
					+ "\tpublic void h(int id) { c = id; }\n"
					+ "\tpublic void i(String url) {}\n"
					+ "\tpublic String toString() { return super.toString(); }\n"
					+ "\tpublic c() {}\n"
					+ "\tpublic c(int mode) {}\n"
					+ "\tpublic c(d video) { this(video.a() ? 1 : 0); }\n"
					+ "\tpublic static boolean j(long id, boolean def) { return def; }\n"
					+ "\tpublic void k(d video) {\n"
					+ "\t\td previous = a;\n"
					+ "\t\tboolean ad = video.a(); boolean again = video.a(); boolean third = video.a();\n"
					+ "\t\tboolean on = j(111L, false); boolean off = j(222L, false);\n"
					+ "\t\td made = new d(); a = made; h(5); h(c());\n"
					+ "\t\tb = off; f(previous == null ? 1L : 2L, 1.5);\n"
					+ "\t}\n"
					+ "}\n",
			"d", "public class d {\n\tpublic boolean a() { return false; }\n\tpublic final String b() { return \"video\"; }\n}\n",
			"i", "public class i extends d implements h {\n\tpublic void b(d video) {}\n}\n",
			"f", "public class f {\n\tpublic void a() {}\n}\n",
			"h", "public interface h {\n\tvoid b(d video);\n}\n",
			"com.example.KeptName", KEPT_NAME);
}
