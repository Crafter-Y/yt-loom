package ytloom.build.model;

import java.util.List;

/** A {@code @Patch} class; {@code include} and {@code dependsOn} are internal class names. */
public record PatchDecl(String className, String name, String description, List<String> include, List<String> dependsOn) {
}
