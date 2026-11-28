package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Changes several arguments of a call: {@code void handler(Args args[, target parameters…])}. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface ModifyArgs {
	/** Named method name, or name plus named descriptor for overloads. */
	String method();

	At at();

	Slice slice() default @Slice;

	/** Narrows the mixin's versions: exact versions or ranges such as {@code 20.26.46..}; empty means all of them. */
	String[] versions() default {};
}
