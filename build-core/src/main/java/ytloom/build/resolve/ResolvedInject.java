package ytloom.build.resolve;

import java.util.List;

import ytloom.build.model.InjectorKind;
import ytloom.runtime.sites.AtEntry;

/** An inject resolved for one version: named target (compile names) and V's official target. Internal names. */
public record ResolvedInject(String mixin, String handlerName, String handlerDesc, String namedOwner, String namedMethod,
		String namedDesc, String officialOwner, String officialName, String officialDesc, boolean isStatic,
		boolean cancellable, CtorKind ctor, InjectorKind kind, AtEntry at, boolean staticHandler, int expectedMatches, SiteCall site, int argIndex, List<String> shares) {
}
