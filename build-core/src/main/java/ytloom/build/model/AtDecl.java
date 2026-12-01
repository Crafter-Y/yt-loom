package ytloom.build.model;

public record AtDecl(String point, String target, int opcode, String constant, int ordinal, String shift) {
	public static final AtDecl HEAD = new AtDecl("HEAD", null, 0, null, -1, "BEFORE");
	public static final AtDecl TAIL = new AtDecl("TAIL", null, 0, null, -1, "BEFORE");
}
