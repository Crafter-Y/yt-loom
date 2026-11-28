package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Replaces a call or field access: {@code R handler([receiver,] arguments…[, target parameters…])}. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Redirect {
	/** Named method name, or name plus named descriptor for overloads. */
	String method();

	At at();

	Slice slice() default @Slice;

	/** Narrows the mixin's versions; empty means all of them. */
	String[] versions() default {};
}
