package ytloom.build.model;

import java.util.List;
import java.util.Set;

public record MixinDecl(String className, List<String> targetClasses, List<String> targetStrings, List<String> versions,
		List<InjectorDecl> injects, Set<String> publicCtorDescs, List<String> interfaces) {
}
