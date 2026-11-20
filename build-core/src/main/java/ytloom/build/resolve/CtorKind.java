package ytloom.build.resolve;

/** How a bridge creates the mixin instance: {@code new Mixin(target)}, {@code new Mixin((Object) target)} or {@code new Mixin()}. */
public enum CtorKind {
	TARGET, TARGET_OBJECT, NO_ARG
}
