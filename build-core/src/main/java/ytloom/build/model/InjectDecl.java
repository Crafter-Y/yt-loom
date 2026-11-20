package ytloom.build.model;

import java.util.List;

/** An {@code @Inject} handler; {@code at} is the {@code @At} value. */
public record InjectDecl(String handlerName, String handlerDesc, int handlerAccess, String method, String at,
		boolean cancellable, List<String> versions) {
}
