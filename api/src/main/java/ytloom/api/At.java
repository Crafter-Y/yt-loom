package ytloom.api;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Injection point: {@code HEAD}, {@code RETURN}, {@code TAIL}, {@code INVOKE}, {@code FIELD}, {@code NEW} or {@code CONSTANT}. */
@Retention(RetentionPolicy.CLASS)
@Target({})
public @interface At {
	int GETSTATIC = 178;
	int PUTSTATIC = 179;
	int GETFIELD = 180;
	int PUTFIELD = 181;

	enum Shift { BEFORE, AFTER }

	String value();

	/** Named reference: {@code Lpkg/Owner;name(I)V} or {@code Lpkg/Owner;name} (INVOKE), {@code Lpkg/Owner;field:I} (FIELD), {@code pkg/Owner} (NEW). */
	String target() default "";

	/** FIELD only: {@link #GETFIELD}, {@link #PUTFIELD}, {@link #GETSTATIC} or {@link #PUTSTATIC}; 0 matches all. */
	int opcode() default 0;

	/** A Java literal such as {@code "5"}, {@code "45368273L"} or {@code "\"text\""}: the constant (CONSTANT) or a call argument (INVOKE). */
	String constant() default "";

	/** Which match, counted from 0; -1 selects every match. */
	int ordinal() default -1;

	/** Whether {@code @Inject} runs before or after the selected instruction. */
	Shift shift() default Shift.BEFORE;
}
