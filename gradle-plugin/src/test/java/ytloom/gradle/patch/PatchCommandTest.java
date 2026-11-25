package ytloom.gradle.patch;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PatchCommandTest {
	private static final Path BUNDLE = Path.of("b.rvp");
	private static final Path APK = Path.of("youtube-1.0.0.apk");
	private static final Path OUT = Path.of("out.apk");
	private static final Path TMP = Path.of("tmp");

	private static List<String> command(PatcherCli cli, Path keystore, List<String> user) {
		return PatchCommand.arguments(cli, BUNDLE, APK, OUT, TMP, keystore, user).stream().toList();
	}

	@Test
	void revancedBypassesVerificationOfOurBundleOnly() {
		assertEquals(List.of("patch", "-o", "out.apk", "-t", "tmp", "-p", "b.rvp", "-b", "-p", "x.rvp", "-b", "youtube-1.0.0.apk"),
				command(PatcherCli.REVANCED, null, List.of("-p", "x.rvp", "-b")));
	}

	@Test
	void morpheTakesTheBundleAsIs() {
		assertEquals(List.of("patch", "-o", "out.apk", "-t", "tmp", "-p", "b.rvp", "youtube-1.0.0.apk"),
				command(PatcherCli.MORPHE, null, List.of()));
	}

	@Test
	void selectionsBeforeTheFirstUserBundleFollowOurBundle() {
		// Morphe applies -e, -d and -O to the -p in front of them.
		assertEquals(List.of("patch", "-o", "out.apk", "-t", "tmp", "-p", "b.rvp", "-e", "Ours", "-p", "x.mpp", "-e", "Theirs",
						"youtube-1.0.0.apk"),
				command(PatcherCli.MORPHE, null, List.of("-e", "Ours", "-p", "x.mpp", "-e", "Theirs")));
	}

	@Test
	void configuredKeystoreIsPassed() {
		assertEquals(List.of("patch", "-o", "out.apk", "-t", "tmp", "--keystore", "k.keystore", "-p", "b.rvp", "youtube-1.0.0.apk"),
				command(PatcherCli.MORPHE, Path.of("k.keystore"), List.of()));
	}

	@Test
	void userOptionsReplaceOurs() {
		assertEquals(List.of("patch", "-p", "b.rvp", "--out=mine.apk", "--temporary-files-path", "t2", "--keystore", "u.ks",
						"youtube-1.0.0.apk"),
				command(PatcherCli.MORPHE, Path.of("k.keystore"), List.of("--out=mine.apk", "--temporary-files-path", "t2", "--keystore", "u.ks")));
	}

	@Test
	void splitsLikeAShell() {
		assertEquals(List.of("-d", "Hide ads", "-O", "packageName=a b", "--exclusive", "-e", "it's"),
				PatchCommand.split(" -d \"Hide ads\"  -O 'packageName=a b' --exclusive -e \"it's\""));
	}
}
