package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Calls the annotated handler at a point in a target method. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Inject {
	/** Named method name, or name plus named descriptor ({@code play(Lcom/example/Video;)V}) for overloads. */
	String method();

	At at();

	/** Narrows where {@link #at()} looks for matches. */
	Slice slice() default @Slice;

	/** Whether the handler may call {@link CallbackInfo#cancel()}. */
	boolean cancellable() default false;

	/** Narrows the mixin's versions for this inject; empty means all of them. */
	String[] versions() default {};
}
