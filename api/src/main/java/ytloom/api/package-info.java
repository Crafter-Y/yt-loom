/**
 * Mixins that change YouTube's code, compiled against the named jar and applied to every configured version.
 *
 * <p>A {@link ytloom.api.Mixin} names its target classes; each injector method in it changes one target method:
 *
 * <pre>{@code
 * @Mixin(WatchNextRequest.class)
 * public class WatchMixin {
 *     public WatchMixin(WatchNextRequest target) {
 *     }
 *
 *     @Inject(method = "setVideoId", at = @At("HEAD"))
 *     private void onSetVideoId(String videoId, CallbackInfo ci) {
 *         Log.i("yt-loom", "watch " + videoId);
 *     }
 * }
 * }</pre>
 *
 * <h2>Injectors</h2>
 * <ul>
 *   <li>At a point: {@link ytloom.api.Inject}, {@link ytloom.api.ModifyReturnValue}.</li>
 *   <li>At a call, field access, construction or constant: {@link ytloom.api.ModifyExpressionValue},
 *       {@link ytloom.api.ModifyArg}, {@link ytloom.api.ModifyArgs}, {@link ytloom.api.ModifyReceiver},
 *       {@link ytloom.api.Redirect}, {@link ytloom.api.WrapOperation}, {@link ytloom.api.WrapWithCondition}.</li>
 *   <li>The whole method: {@link ytloom.api.Overwrite}, {@link ytloom.api.WrapMethod}, {@link ytloom.api.Add}.</li>
 * </ul>
 * Points are chosen with {@link ytloom.api.At} and narrowed with {@link ytloom.api.Slice}; handlers of one call share
 * values through {@link ytloom.api.Share}.
 *
 * <h2>Handlers</h2>
 * A handler's signature follows its injector, shown on each annotation; the build checks it against every version.
 * Handlers may be static. An instance handler runs on one mixin object per target object, made with the mixin's
 * constructor taking the target, {@code Object} or nothing. The mixin can use the target's private members directly.
 *
 * <h2>Patches and options</h2>
 * Without {@link ytloom.api.Patch} the project is one patch. {@link ytloom.api.Option} fields become patch options,
 * and {@link ytloom.api.IfOption} applies injectors only when a boolean option is on.
 *
 * <h2>Versions</h2>
 * {@code versions} on a mixin or injector takes exact versions and ranges with both ends included: {@code 20.21.37},
 * {@code 20.26.46..}, {@code ..20.31.42}, {@code 20.26.46..20.37.48}.
 */
package ytloom.api;
