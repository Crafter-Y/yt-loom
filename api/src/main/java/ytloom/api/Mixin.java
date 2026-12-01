package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a class whose injector methods change YouTube classes; its constructor may take the target object. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface Mixin {
	/** The target classes, from the named jar. */
	Class<?>[] value() default {};

	/** Target classes the named jar lacks: a named name (dots or slashes) or an intermediary ID such as {@code class_9}. */
	String[] targets() default {};

	/** The versions this mixin applies to: {@code 20.21.37}, {@code 20.26.46..}, {@code ..20.31.42} or {@code 20.26.46..20.37.48}; empty for all configured. */
	String[] versions() default {};

	/** Interfaces every target gets; implement their methods with {@link Add}. */
	Class<?>[] implement() default {};
}
