package ytloom.build.model;

public record OptionDecl(String className, String field, String desc, int access, String key, String title,
		String description, boolean required, Object defaultValue, boolean constantInit) {
}
