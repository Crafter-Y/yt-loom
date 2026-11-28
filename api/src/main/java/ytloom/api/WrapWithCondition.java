package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Runs a void call or field write only when the handler returns true: {@code boolean handler([receiver,] arguments…[, target parameters…])}. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface WrapWithCondition {
	/** Named method name, or name plus named descriptor for overloads. */
	String method();

	At at();

	Slice slice() default @Slice;

	/** Narrows the mixin's versions: exact versions or ranges such as {@code 20.26.46..}; empty means all of them. */
	String[] versions() default {};
}
