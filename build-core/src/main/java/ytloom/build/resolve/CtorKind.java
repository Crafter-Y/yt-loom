package ytloom.build.resolve;

/** How a bridge creates the mixin instance: {@code new Mixin(target)}, {@code new Mixin((Object) target)}, {@code new Mixin()}, or not at all (static handler). */
public enum CtorKind {
	TARGET, TARGET_OBJECT, NO_ARG, NONE
}
