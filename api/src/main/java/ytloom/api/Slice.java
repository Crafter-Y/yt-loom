package ytloom.api;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** The instructions after the first match of {@link #from()} and before the first match of {@link #to()}. */
@Retention(RetentionPolicy.CLASS)
@Target({})
public @interface Slice {
	/** Where the slice starts; the method start by default. */
	At from() default @At("HEAD");

	/** Where the slice ends; the last return by default. */
	At to() default @At("TAIL");
}
