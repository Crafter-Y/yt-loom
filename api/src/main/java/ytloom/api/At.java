package ytloom.api;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Injection point; only {@code "HEAD"} (method entry) for now. */
@Retention(RetentionPolicy.CLASS)
@Target({})
public @interface At {
	String value();
}
