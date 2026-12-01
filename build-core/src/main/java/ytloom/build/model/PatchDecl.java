package ytloom.build.model;

import java.util.List;

public record PatchDecl(String className, String name, String description, List<String> include, List<String> dependsOn) {
}
