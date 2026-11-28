package ytloom.build.model;

/** The injector annotations, in the order this part adds them. */
public enum InjectorKind {
	INJECT, MODIFY_RETURN_VALUE, MODIFY_EXPRESSION_VALUE, WRAP_OPERATION, REDIRECT, WRAP_WITH_CONDITION, MODIFY_ARG, MODIFY_ARGS,
	MODIFY_RECEIVER, WRAP_METHOD, OVERWRITE, ADD
}
