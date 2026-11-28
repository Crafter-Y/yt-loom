package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a class whose {@link Inject} handlers are injected into YouTube classes. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface Mixin {
	/** Target classes, checked against the compile version's named jar. */
	Class<?>[] value() default {};

	/** Target classes by named name (dots or slashes) or raw intermediary ID, for classes the compile jar lacks. */
	String[] targets() default {};

	/** Versions this mixin applies to: exact versions or ranges such as {@code 20.26.46..}; empty means every configured version. */
	String[] versions() default {};

	/** Interfaces every target gets; add their methods with {@link Add}. */
	Class<?>[] implement() default {};
}
