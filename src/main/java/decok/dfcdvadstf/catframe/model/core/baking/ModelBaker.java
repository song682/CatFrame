package decok.dfcdvadstf.catframe.model.core.baking;

import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.model.BakedModelCache;
import decok.dfcdvadstf.catframe.model.VanillaTextureTracker;
import decok.dfcdvadstf.catframe.model.core.ModelJson;
import decok.dfcdvadstf.catframe.model.core.ModelResolver;
import decok.dfcdvadstf.catframe.model.core.TextureSlots;
import decok.dfcdvadstf.catframe.model.state.BlockStateModelPart;
import net.minecraft.util.IIcon;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * Baking facade. Counterpart of {@code ModelBaker} in 26.1.2.
 * <p>
 * Encapsulates the full pipeline from model path to baked result:
 * {@code modelPath → ModelResolver.resolve() → UnbakedModel → TextureSlots → bake()}
 * <p>
 * <h3>Responsibilities</h3>
 * <ul>
 *   <li>Provides baking entry points at two granularities (path / resolved JSON)</li>
 *   <li>Coordinates between {@link TextureSlots#fromModel} and {@link ModelJsonUnbakedAdapter#bake}</li>
 * </ul>
 *
 * <p>Caching responsibility is already handled by {@link BakedModelCache} (StampedLock + LRU lazy baking).
 * This class no longer maintains an internal cache; it serves purely as the baking pipeline facade.
 */
public class ModelBaker {

    /**
     * Default baking context (serve-from-bake-cache implementation): the environment handed to
     * every {@link decok.dfcdvadstf.catframe.model.state.BlockStateModel.Unbaked#bake} call.
     * <p>
     * The static entry points below are kept for the call sites that predate the unbaked layer
     * ({@code AtlasGuard}, {@code BakingCore}); they run the same pipeline without the context
     * parameter, and additionally allow an explicit iconMap for the async pre-bake workers.
     */
    public static final BakingContext DEFAULT_CONTEXT = CachedBakingContext.INSTANCE;

    private ModelBaker() {}

    // ==================== Baking entry points (with convenience overloads) ====================

    /**
     * Convenience overload: bake from a model path with no rotation (uses the current stitch cycle's iconMap).
     */
    @Nullable
    public static BlockStateModelPart bake(String modelPath) {
        return bake(modelPath, 0, 0, 0, false, VanillaTextureTracker.textureIcons);
    }

    /**
     * Bakes a model path into a {@link BlockStateModelPart} (single path-level entry point).
     * <p>
     * Full pipeline: {@code modelPath → ModelResolver.resolve() → ModelJsonUnbakedAdapter → TextureSlots → bake()}
     * <p>
     * Follows the instantiation-closure pattern of the modern {@code MaterialBaker}: each bake uses
     * the caller-supplied iconMap (instead of a global static field), avoiding race-condition
     * overwrites between stitch cycles.
     * <p>
     * Note: this method does not maintain a cache. Caching is managed centrally by {@link BakedModelCache}.
     *
     * @param modelPath model path (e.g. {@code "block/stone"}, {@code "builtin/generated"})
     * @param rotationX X-axis rotation angle (any angle is supported)
     * @param rotationY Y-axis rotation angle (any angle is supported)
     * @param rotationZ Z-axis rotation angle (any angle is supported)
     * @param uvlock    whether to lock UVs to world axes under rotation
     * @param iconMap   IIcon map for the current stitch cycle
     * @return the baked render part, or null on failure
     */
    @Nullable
    public static BlockStateModelPart bake(String modelPath, float rotationX, float rotationY, float rotationZ,
                                            boolean uvlock, @Nullable Map<String, IIcon> iconMap) {
        if (modelPath == null) return null;

        // 1. Resolve the JSON
        ModelJson resolved = ModelResolver.resolve(modelPath);
        if (resolved == null) {
            CatFrame.logger.warn("[ModelBaker] ModelResolver.resolve('{}') returned null", modelPath);
            return null;
        }

        // 2. Delegate to the resolved overload
        return bake(resolved, rotationX, rotationY, rotationZ, modelPath, iconMap, uvlock);
    }

    /**
     * Convenience overload: bake from a resolved {@link ModelJson} with no Z-axis rotation.
     */
    @Nullable
    public static BlockStateModelPart bake(ModelJson resolved, float rotationX, float rotationY, String modelPath) {
        return bake(resolved, rotationX, rotationY, 0, modelPath);
    }

    /**
     * Bakes from a resolved {@link ModelJson}, tagged with the model path (uses the current stitch cycle's iconMap).
     *
     * @param resolved  the resolved model
     * @param rotationX X-axis rotation angle
     * @param rotationY Y-axis rotation angle
     * @param rotationZ Z-axis rotation angle
     * @param modelPath model path (used for logging and identification)
     * @return the baked render part
     */
    @Nullable
    public static BlockStateModelPart bake(ModelJson resolved, float rotationX, float rotationY, float rotationZ, String modelPath) {
        return bake(resolved, rotationX, rotationY, rotationZ, modelPath, VanillaTextureTracker.textureIcons);
    }

    /**
     * Bakes from a resolved {@link ModelJson} with an explicitly specified iconMap.
     * <p>
     * Follows the instantiation-closure pattern of the modern {@code MaterialBaker}.
     *
     * @param resolved  the resolved model
     * @param rotationX X-axis rotation angle
     * @param rotationY Y-axis rotation angle
     * @param rotationZ Z-axis rotation angle
     * @param modelPath model path (used for logging and identification)
     * @param iconMap   IIcon map for the current stitch cycle
     * @return the baked render part
     */
    @Nullable
    public static BlockStateModelPart bake(ModelJson resolved, float rotationX, float rotationY, float rotationZ,
                                            String modelPath, @Nullable Map<String, IIcon> iconMap) {
        return bake(resolved, rotationX, rotationY, rotationZ, modelPath, iconMap, false);
    }

    /**
     * Bakes from a resolved {@link ModelJson} with an explicitly specified iconMap and blockstate UV-lock.
     * <p>
     * When {@code uvlock} is true the geometry rotation keeps the texture locked to the world axes
     * (see {@link ModelJsonUnbakedAdapter#bake(TextureSlots, float, float, float, boolean)}).
     *
     * @param resolved  the resolved model
     * @param rotationX X-axis rotation angle
     * @param rotationY Y-axis rotation angle
     * @param rotationZ Z-axis rotation angle
     * @param modelPath model path (used for logging and identification)
     * @param iconMap   IIcon map for the current stitch cycle
     * @param uvlock    whether to lock UVs to world axes under rotation
     * @return the baked render part
     */
    @Nullable
    public static BlockStateModelPart bake(ModelJson resolved, float rotationX, float rotationY, float rotationZ,
                                            String modelPath, @Nullable Map<String, IIcon> iconMap, boolean uvlock) {
        if (resolved == null) return null;
        if (resolved.elements == null || resolved.elements.isEmpty()) {
            if (!resolved.builtinGenerated) {
                CatFrame.logger.warn("[ModelBaker] model '{}' has no elements and is not builtinGenerated", modelPath);
                return null;
            }
        }

        // 1. Build the UnbakedModel adapter
        UnbakedModel unbaked = new ModelJsonUnbakedAdapter(resolved, modelPath);

        // 2. Build TextureSlots (using the caller-supplied iconMap rather than the global static one)
        TextureSlots textures = TextureSlots.fromModel(resolved, iconMap, null);

        // 3. Bake
        return unbaked.bake(textures, rotationX, rotationY, rotationZ, uvlock);
    }

}
