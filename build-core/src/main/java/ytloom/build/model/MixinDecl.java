package ytloom.build.model;

import java.util.List;
import java.util.Set;

/**
 * A {@code @Mixin} class. Names are internal ({@code com/example/Player}).
 *
 * @param targetClasses   from {@code value}
 * @param targetStrings   from {@code targets}, as written
 * @param publicCtorDescs descriptors of the mixin's public constructors
 * @param interfaces      from {@code implement}
 * @param ifOption        the {@code @IfOption} key on the class, or null
 */
public record MixinDecl(String className, List<String> targetClasses, List<String> targetStrings, List<String> versions,
		List<InjectorDecl> injects, Set<String> publicCtorDescs, List<String> interfaces, String ifOption) {
}
