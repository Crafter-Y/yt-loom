package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a trailing {@code LocalRef<T>} handler parameter whose value all handlers of the target method with this name share during one call. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.PARAMETER)
public @interface Share {
	/** The name of the shared value. */
	String value();
}
