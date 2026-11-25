package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Makes a static field a patch option, set when patching ({@code -O key=value}). The field must not be {@code final}
 * (javac would copy a constant into the code that reads it), its type is {@code String}, {@code boolean}, {@code int}
 * or {@code long}, and its initializer, a constant, is the default. Mixins and resource transforms read the field.
 *
 * <p>The option belongs to the {@code @Patch} the field is declared on; otherwise to the patch that owns the class,
 * as for mixins (its package or {@code include}), or to the project's only patch.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.FIELD)
public @interface Option {
	/** The key used to set the option; default: the field name. */
	String key() default "";

	/** A short human name; default: the key. */
	String title() default "";

	String description() default "";

	/** Patching fails without a value; for a {@code String} option without default. */
	boolean required() default false;
}
