package ytloom.build;

import ytloom.build.model.InjectorKind;

import java.util.Map;

/** Names of yt-loom's api types as the build sees them in class files, before relocation. */
public final class ApiNames {
	public static final String PACKAGE = "ytloom/api/";
	/** The resource API; patch code, so it is not shipped in the extension. */
	public static final String RES_PACKAGE = "ytloom/api/res/";

	public static final String CALLBACK_INFO = "ytloom/api/CallbackInfo";
	public static final String CALLBACK_RETURNABLE = "ytloom/api/CallbackInfoReturnable";
	public static final String OPERATION = "ytloom/api/Operation";
	public static final String RESOURCE_TRANSFORMER = "ytloom/api/res/ResourceTransformer";

	public static final String MIXIN_DESC = "Lytloom/api/Mixin;";
	public static final String INJECT_DESC = "Lytloom/api/Inject;";
	public static final String PATCH_DESC = "Lytloom/api/Patch;";
	public static final String TRANSFORM_DESC = "Lytloom/api/res/ResourceTransform;";
	public static final String OPTION_DESC = "Lytloom/api/Option;";

	/** Injector annotation descriptors and their kinds. */
	public static final Map<String, InjectorKind> INJECTORS = Map.of(INJECT_DESC, InjectorKind.INJECT,
			"Lytloom/api/ModifyReturnValue;", InjectorKind.MODIFY_RETURN_VALUE,
			"Lytloom/api/ModifyExpressionValue;", InjectorKind.MODIFY_EXPRESSION_VALUE,
			"Lytloom/api/WrapOperation;", InjectorKind.WRAP_OPERATION,
			"Lytloom/api/Redirect;", InjectorKind.REDIRECT,
			"Lytloom/api/WrapWithCondition;", InjectorKind.WRAP_WITH_CONDITION);

	private ApiNames() {
	}

	/** The callback a handler of a target gets: {@code CallbackInfo} for void targets, else {@code CallbackInfoReturnable}. */
	public static String callback(boolean voidTarget) {
		return voidTarget ? CALLBACK_INFO : CALLBACK_RETURNABLE;
	}
}
