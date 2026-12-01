package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Adds a method to every target, or overrides an inherited one: {@code R handler(parameters…[, Operation<R> superCall])}. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Add {
	/** The added method's name; its parameters and return type are the handler's. */
	String method();

	/** The versions this applies to, within the mixin's: {@code 20.21.37}, {@code 20.26.46..}, {@code ..20.31.42} or {@code 20.26.46..20.37.48}; empty for all. */
	String[] versions() default {};
}
