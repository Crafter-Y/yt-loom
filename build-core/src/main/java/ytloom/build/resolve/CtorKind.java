package ytloom.build.resolve;

/** How a bridge creates the mixin instance: {@code new Mixin(target)} or {@code new Mixin()}. */
public enum CtorKind {
	TARGET, NO_ARG
}
