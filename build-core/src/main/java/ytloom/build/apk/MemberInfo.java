package ytloom.build.apk;

/** A method or field of an APK class; {@code desc} is a JVM descriptor in internal names. */
public record MemberInfo(String owner, String name, String desc, int access) {
}
