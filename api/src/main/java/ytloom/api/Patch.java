package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares a patch. It owns every mixin in its package and subpackages plus {@link #include()}; a mixin owned by
 * several patches becomes a hidden patch they all depend on.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface Patch {
	String name();

	String description() default "";

	/** Mixins this patch owns outside its package. */
	Class<?>[] include() default {};

	/** Other {@code @Patch} classes this patch depends on. */
	Class<?>[] dependsOn() default {};
}
