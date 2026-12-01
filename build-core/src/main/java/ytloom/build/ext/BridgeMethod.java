package ytloom.build.ext;

import ytloom.build.resolve.ResolvedInject;

public record BridgeMethod(String owner, String name, String namedDesc, ResolvedInject inject) {
}
