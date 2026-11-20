package ytloom.build.apk;

import java.util.List;
import java.util.Map;

/**
 * A class of an APK in internal names ({@code com/a}).
 *
 * @param methods by name plus descriptor ({@code a(Lb;)V})
 * @param fields  by name, colon, type ({@code a:Lb;})
 */
public record ClassInfo(String name, int access, String superName, List<String> interfaces,
		Map<String, MemberInfo> methods, Map<String, MemberInfo> fields) {
}
