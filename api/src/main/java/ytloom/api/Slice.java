package ytloom.api;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Limits matching to the instructions after {@link #from()}'s first match and before {@link #to()}'s first match. */
@Retention(RetentionPolicy.CLASS)
@Target({})
public @interface Slice {
	At from() default @At("HEAD");

	At to() default @At("TAIL");
}
