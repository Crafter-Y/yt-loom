/**
 * Resource transforms: code that changes YouTube's existing resources while patching.
 *
 * <pre>{@code
 * @ResourceTransform
 * public class RenameTransform implements ResourceTransformer {
 *     @Override
 *     public void apply(ResourceContext res) {
 *         res.strings("values").set("pref_general_category", ResourcesPatch.generalTitle);
 *     }
 * }
 * }</pre>
 *
 * New resources need no transform: files in {@code src/main/res} are added to the app, and code finds them with
 * {@link ytloom.api.LoomResources}.
 */
package ytloom.api.res;
