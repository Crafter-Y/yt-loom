package ytloom.build.resolve;

import ytloom.build.LoomBuildException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Collects build problems so a run reports all of them at once. */
public final class Problems {
	private final Set<String> problems = new LinkedHashSet<>();

	public void add(String problem) {
		problems.add(problem);
	}

	public void addAll(Iterable<String> more) {
		more.forEach(this::add);
	}

	public boolean isEmpty() {
		return problems.isEmpty();
	}

	public List<String> list() {
		return new ArrayList<>(problems);
	}

	public void throwIfAny() {
		if (!problems.isEmpty()) throw new LoomBuildException(list());
	}
}
