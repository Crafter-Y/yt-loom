package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Makes a non-final static {@code String}, {@code boolean}, {@code int} or {@code long} field a patch option; its constant initializer is the default. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.FIELD)
public @interface Option {
	/** The option's key; empty for the field name. */
	String key() default "";

	/** The name the patchers show; empty for the key. */
	String title() default "";

	/** The description the patchers show. */
	String description() default "";

	/** Whether patching fails when no value is given; for a {@code String} option without default. */
	boolean required() default false;
}
