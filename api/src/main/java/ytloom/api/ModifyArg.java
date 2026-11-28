package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Replaces one argument of a call: {@code A handler(A value[, target parameters…])}. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface ModifyArg {
	/** Named method name, or name plus named descriptor for overloads. */
	String method();

	At at();

	/** The argument to replace, counted from 0 without the receiver. */
	int index();

	Slice slice() default @Slice;

	/** Narrows the mixin's versions: exact versions or ranges such as {@code 20.26.46..}; empty means all of them. */
	String[] versions() default {};
}
