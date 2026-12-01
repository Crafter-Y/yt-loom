package ytloom.build.apk;

import java.util.List;
import java.util.Map;

public record ClassInfo(String name, int access, String superName, List<String> interfaces,
		Map<String, MemberInfo> methods, Map<String, MemberInfo> fields) {
}
