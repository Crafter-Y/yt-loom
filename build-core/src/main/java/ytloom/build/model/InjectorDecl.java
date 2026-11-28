package ytloom.build.model;

import java.util.List;

/** An injector handler; {@code at} is {@link AtDecl#HEAD} for injectors without a point. */
public record InjectorDecl(String handlerName, String handlerDesc, int handlerAccess, InjectorKind kind, String method, AtDecl at,
		AtDecl sliceFrom, AtDecl sliceTo, boolean cancellable, List<String> versions, String cancelCall, int argIndex,
		String ifOption, List<ShareDecl> shares) {
}
