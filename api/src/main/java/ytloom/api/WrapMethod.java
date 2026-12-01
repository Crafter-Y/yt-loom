package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Wraps the whole target method: {@code R handler(target parameters…, Operation<R> original)}. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface WrapMethod {
	/** The target method: its name, or name plus descriptor for overloads, e.g. {@code play(Lcom/example/Video;)V}. */
	String method();

	/** The versions this applies to, within the mixin's: {@code 20.21.37}, {@code 20.26.46..}, {@code ..20.31.42} or {@code 20.26.46..20.37.48}; empty for all. */
	String[] versions() default {};
}
