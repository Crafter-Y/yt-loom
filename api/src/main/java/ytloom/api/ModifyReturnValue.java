package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Replaces the value the target returns: {@code R handler(R value[, target parameters…])}; at RETURN or TAIL. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface ModifyReturnValue {
	/** Named method name, or name plus named descriptor for overloads. */
	String method();

	At at();

	Slice slice() default @Slice;

	/** Narrows the mixin's versions: exact versions or ranges such as {@code 20.26.46..}; empty means all of them. */
	String[] versions() default {};
}
