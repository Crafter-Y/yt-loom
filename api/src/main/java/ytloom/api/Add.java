package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Adds a method to each target, e.g. an override: {@code R handler(parameters…[, Operation<R> superCall])}; {@code superCall} runs the super implementation. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Add {
	/** The added method's name; its parameters and return type are the handler's. */
	String method();

	/** Narrows the mixin's versions: exact versions or ranges such as {@code 20.26.46..}; empty means all of them. */
	String[] versions() default {};
}
