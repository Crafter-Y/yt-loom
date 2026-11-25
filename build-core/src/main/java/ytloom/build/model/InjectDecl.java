package ytloom.build.model;

import java.util.List;

public record InjectDecl(String handlerName, String handlerDesc, int handlerAccess, String method, String at,
		boolean cancellable, List<String> versions, String cancelCall) {
}
