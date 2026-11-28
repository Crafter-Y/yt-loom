package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Wraps a whole method: {@code R handler(target parameters…, Operation<R> original)}; {@code original.call(arguments…)} runs the body. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface WrapMethod {
	/** Named method name, or name plus named descriptor for overloads. */
	String method();

	/** Narrows the mixin's versions; empty means all of them. */
	String[] versions() default {};
}
