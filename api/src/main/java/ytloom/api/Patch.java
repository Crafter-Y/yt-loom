package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Declares a patch; it owns the mixins, transforms and options of its package, its subpackages and {@link #include()}. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface Patch {
	/** The name the patchers show. */
	String name();

	/** The description the patchers show. */
	String description() default "";

	/** Mixins and transforms outside the package this patch also owns; one owned by several patches is applied once. */
	Class<?>[] include() default {};

	/** Other {@code @Patch} classes that are applied before this one. */
	Class<?>[] dependsOn() default {};
}
