package ytloom.runtime.sites;

import java.util.Objects;

/** An injection point in official names; references in dex form ({@code La;->b(I)V}, {@code La;->c:I}, {@code La;}). */
public final class AtEntry {
	public enum Point { HEAD, RETURN, TAIL, INVOKE, FIELD, NEW, CONSTANT }

	public enum Shift { BEFORE, AFTER }

	public static final int GETSTATIC = 178;
	public static final int PUTSTATIC = 179;
	public static final int GETFIELD = 180;
	public static final int PUTFIELD = 181;

	private final Point point;
	private final String target;
	private final int opcode;
	private final String constant;
	private final int ordinal;
	private final Shift shift;
	private final AtEntry sliceFrom;
	private final AtEntry sliceTo;

	/** {@code opcode}: a JVM field opcode or 0; {@code ordinal}: -1 for every match. */
	public AtEntry(Point point, String target, int opcode, String constant, int ordinal, Shift shift, AtEntry sliceFrom,
			AtEntry sliceTo) {
		this.point = point;
		this.target = target;
		this.opcode = opcode;
		this.constant = constant;
		this.ordinal = ordinal;
		this.shift = shift;
		this.sliceFrom = sliceFrom;
		this.sliceTo = sliceTo;
	}

	public Point point() {
		return point;
	}

	public String target() {
		return target;
	}

	public int opcode() {
		return opcode;
	}

	public String constant() {
		return constant;
	}

	public int ordinal() {
		return ordinal;
	}

	public Shift shift() {
		return shift;
	}

	public AtEntry sliceFrom() {
		return sliceFrom;
	}

	public AtEntry sliceTo() {
		return sliceTo;
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof AtEntry)) return false;
		AtEntry a = (AtEntry) o;
		return point == a.point && Objects.equals(target, a.target) && opcode == a.opcode && Objects.equals(constant, a.constant)
				&& ordinal == a.ordinal && shift == a.shift && Objects.equals(sliceFrom, a.sliceFrom) && Objects.equals(sliceTo, a.sliceTo);
	}

	@Override
	public int hashCode() {
		return Objects.hash(point, target, opcode, constant, ordinal, shift, sliceFrom, sliceTo);
	}

	@Override
	public String toString() {
		return "@At(" + point + (target == null ? "" : " " + target) + (opcode == 0 ? "" : " opcode=" + opcode)
				+ (constant == null ? "" : " constant=" + constant) + (ordinal < 0 ? "" : " ordinal=" + ordinal) + ")";
	}
}
