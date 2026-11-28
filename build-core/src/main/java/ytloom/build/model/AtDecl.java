package ytloom.build.model;

/** An {@code @At} as written; {@code target} and {@code constant} are null when unset. */
public record AtDecl(String point, String target, int opcode, String constant, int ordinal, String shift) {
	public static final AtDecl HEAD = new AtDecl("HEAD", null, 0, null, -1, "BEFORE");
	public static final AtDecl TAIL = new AtDecl("TAIL", null, 0, null, -1, "BEFORE");
}
