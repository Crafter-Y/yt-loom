package ytloom.api;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Selects instructions in the target method. */
@Retention(RetentionPolicy.CLASS)
@Target({})
public @interface At {
	/** {@link #opcode()} of a static field read. */
	int GETSTATIC = 178;
	/** {@link #opcode()} of a static field write. */
	int PUTSTATIC = 179;
	/** {@link #opcode()} of an instance field read. */
	int GETFIELD = 180;
	/** {@link #opcode()} of an instance field write. */
	int PUTFIELD = 181;

	/** Whether an {@link Inject} runs before or after the selected instruction. */
	enum Shift { BEFORE, AFTER }

	/** The point: {@code HEAD}, {@code RETURN}, {@code TAIL}, {@code INVOKE}, {@code FIELD}, {@code NEW} or {@code CONSTANT}. */
	String value();

	/** The called method {@code Lpkg/Owner;name(I)V} (descriptor optional), field {@code Lpkg/Owner;field:I} or constructed class {@code pkg/Owner}, in named names. */
	String target() default "";

	/** For {@code FIELD}: one of the field opcodes above; 0 matches reads and writes. */
	int opcode() default 0;

	/** A Java literal such as {@code "5"}, {@code "45368273L"} or {@code "\"text\""}: the constant for {@code CONSTANT}, an argument of the call for {@code INVOKE}. */
	String constant() default "";

	/** Which match to select, counted from 0; -1 selects every match. */
	int ordinal() default -1;

	/** Whether an {@link Inject} runs before or after the selected instruction. */
	Shift shift() default Shift.BEFORE;
}
