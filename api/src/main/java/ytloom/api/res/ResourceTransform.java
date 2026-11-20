package ytloom.api.res;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a {@link ResourceTransformer} that changes existing YouTube resources at patch time. Owned by patches like a
 * mixin. It runs inside the patcher, so it may only use the JDK, the XML APIs and {@code ytloom.api.res}.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface ResourceTransform {
}
