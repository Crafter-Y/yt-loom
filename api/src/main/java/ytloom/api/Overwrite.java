package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Replaces a method's body: {@code R handler(target parameters…)}. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Overwrite {
	/** Named method name, or name plus named descriptor for overloads. */
	String method();

	/** Narrows the mixin's versions; empty means all of them. */
	String[] versions() default {};
}
