package ytloom.build;

import java.util.List;

public class LoomBuildException extends RuntimeException {
	private final List<String> problems;

	public LoomBuildException(List<String> problems) {
		super(String.join("\n", problems));
		this.problems = List.copyOf(problems);
	}

	public List<String> problems() {
		return problems;
	}
}
