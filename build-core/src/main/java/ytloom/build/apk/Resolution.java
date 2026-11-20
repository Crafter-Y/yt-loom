package ytloom.build.apk;

/** Where a member reference lands: in the APK, possibly in the Android platform, or nowhere. */
public record Resolution(Kind kind, MemberInfo member) {
	public enum Kind { FOUND, PLATFORM, MISSING }

	public static final Resolution PLATFORM = new Resolution(Kind.PLATFORM, null);
	public static final Resolution MISSING = new Resolution(Kind.MISSING, null);

	public static Resolution found(MemberInfo member) {
		return new Resolution(Kind.FOUND, member);
	}
}
