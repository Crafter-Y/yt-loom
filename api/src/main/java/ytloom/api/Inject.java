package ytloom.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Calls the handler at a point in the target method: {@code void handler(target parameters…, CallbackInfo ci)}, {@code CallbackInfoReturnable<R>} if it returns. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Inject {
	/** The target method: its name, or name plus descriptor for overloads, e.g. {@code play(Lcom/example/Video;)V}. */
	String method();

	/** The instructions in the target method this applies to. */
	At at();

	/** Limits the part of the target method {@link #at()} searches. */
	Slice slice() default @Slice;

	/** Whether the handler may {@link CallbackInfo#cancel() cancel} the rest of the target method. */
	boolean cancellable() default false;

	/** The versions this applies to, within the mixin's: {@code 20.21.37}, {@code 20.26.46..}, {@code ..20.31.42} or {@code 20.26.46..20.37.48}; empty for all. */
	String[] versions() default {};
}
