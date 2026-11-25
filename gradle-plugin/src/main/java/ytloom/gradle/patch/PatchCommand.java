package ytloom.gradle.patch;

import org.gradle.api.GradleException;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The arguments of a patcher CLI's {@code patch} command: the project's bundle, the output and temporary files, then
 * the developer's own arguments, and the APK last. An option the developer passes replaces yt-loom's.
 */
public final class PatchCommand {
	private PatchCommand() {
	}

	/** @param keystore null to let the patcher use its default keystore */
	public static List<String> arguments(PatcherCli cli, Path bundle, Path apk, Path output, Path tempDir, Path keystore,
			List<String> userArgs) {
		List<String> args = new ArrayList<>(List.of("patch", "-p", bundle.toString()));
		if (cli.bypassVerification()) args.add("-b");
		addUnlessGiven(args, userArgs, output, "-o", "--out");
		addUnlessGiven(args, userArgs, tempDir, "-t", "--temporary-files-path");
		if (keystore != null) addUnlessGiven(args, userArgs, keystore, "--keystore");
		args.addAll(userArgs);
		args.add(apk.toString());
		return args;
	}

	private static void addUnlessGiven(List<String> args, List<String> userArgs, Path value, String... names) {
		for (String arg : userArgs) {
			for (String name : names) {
				if (arg.equals(name) || arg.startsWith(name + "=")) return;
			}
		}
		args.add(names[0]);
		args.add(value.toString());
	}

	/** Splits a command line into arguments: whitespace separates, single or double quotes group. */
	public static List<String> split(String commandLine) {
		List<String> args = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		boolean inArg = false;
		char quote = 0;
		for (char c : commandLine.toCharArray()) {
			if (quote != 0) {
				if (c == quote) quote = 0;
				else current.append(c);
			} else if (c == '"' || c == '\'') {
				quote = c;
				inArg = true;
			} else if (Character.isWhitespace(c)) {
				if (inArg) args.add(current.toString());
				current.setLength(0);
				inArg = false;
			} else {
				current.append(c);
				inArg = true;
			}
		}
		if (quote != 0) throw new GradleException("Unclosed " + quote + " in --args: " + commandLine);
		if (inArg) args.add(current.toString());
		return args;
	}
}
