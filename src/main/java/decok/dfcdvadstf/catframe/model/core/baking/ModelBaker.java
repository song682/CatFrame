package decok.dfcdvadstf.catframe.model.core.baking;

import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.model.BakedModelCache;
import decok.dfcdvadstf.catframe.model.VanillaTextureTracker;
import decok.dfcdvadstf.catframe.model.core.ModelJson;
import decok.dfcdvadstf.catframe.model.core.ModelResolver;
import decok.dfcdvadstf.catframe.model.core.TextureSlots;
import decok.dfcdvadstf.catframe.model.core.baking.JsonModelBake.BakedQuad;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;
import net.minecraft.util.IIcon;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Baking facade. Counterpart of {@code ModelBaker} in 26.1.2.
 * <p>
 * Encapsulates the full pipeline from model path to baked result:
 * {@code modelPath → ModelResolver.resolve() → UnbakedModel → UnbakedGeometry → BlockStateModelPart}.
 * <p>
 * <h3>Responsibilities</h3>
 * <ul>
 *   <li>Provides baking entry points for model paths, resolved JSON and arbitrary {@link UnbakedModel}s</li>
 *   <li>Delegates geometry construction to {@link UnbakedGeometry}</li>
 *   <li>Applies model-level lighting, display transforms and the particle slot</li>
 * </ul>
 * <p>
 * Caching responsibility is already handled by {@link BakedModelCache} (StampedLock + LRU lazy baking).
 * This class no longer maintains an internal cache; it serves purely as the baking pipeline facade.
 */
public class ModelBaker {

    /**
     * Default baking context (serve-from-bake-cache implementation): the environment handed to
     * every {@code BlockStateModel.UnbakedRoot#bake} call.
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
     * Full pipeline: {@code modelPath → ModelResolver.resolve() → ModelJsonUnbakedAdapter → TextureSlots → bake()}.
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

        ModelJson resolved = ModelResolver.resolve(modelPath);
        if (resolved == null) {
            CatFrame.logger.warn("[ModelBaker] ModelResolver.resolve('{}') returned null", modelPath);
            return null;
        }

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
     */
    @Nullable
    public static BlockStateModelPart bake(ModelJson resolved, float rotationX, float rotationY, float rotationZ, String modelPath) {
        return bake(resolved, rotationX, rotationY, rotationZ, modelPath, VanillaTextureTracker.textureIcons);
    }

    /**
     * Bakes from a resolved {@link ModelJson} with an explicitly specified iconMap.
     */
    @Nullable
    public static BlockStateModelPart bake(ModelJson resolved, float rotationX, float rotationY, float rotationZ,
                                            String modelPath, @Nullable Map<String, IIcon> iconMap) {
        return bake(resolved, rotationX, rotationY, rotationZ, modelPath, iconMap, false);
    }

    /**
     * Bakes from a resolved {@link ModelJson} with an explicitly specified iconMap and blockstate UV-lock.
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

        UnbakedModel unbaked = new ModelJsonUnbakedAdapter(resolved);
        TextureSlots textures = TextureSlots.fromData(unbaked.textureSlots(), iconMap, null);
        return bake(unbaked, textures, new ModelState(rotationX, rotationY, rotationZ, uvlock), modelPath);
    }

    /**
     * Bakes any {@link UnbakedModel} implementation. Geometry is delegated to its
     * {@link UnbakedModel#geometry() geometry}; model-level metadata is applied here so alternate
     * model implementations do not need to duplicate the assembly pipeline.
     *
     * @param unbaked  the unbaked model
     * @param textures resolved texture slots for this bake cycle
     * @param state    blockstate rotation and UV-lock state
     * @return the assembled render part, or null when the model is null
     */
    @Nullable
    public static BlockStateModelPart bake(UnbakedModel unbaked, TextureSlots textures, ModelState state) {
        return bake(unbaked, textures, state, "unbaked");
    }

    /**
     * Same as {@link #bake(UnbakedModel, TextureSlots, ModelState)}, with a diagnostic name passed
     * through to geometry implementations.
     */
    @Nullable
    public static BlockStateModelPart bake(UnbakedModel unbaked, TextureSlots textures, ModelState state,
                                           @Nullable String name) {
        if (unbaked == null) return null;

        UnbakedGeometry geometry = unbaked.geometry();
        List<BakedQuad> quads = geometry == null
                ? Collections.<BakedQuad>emptyList()
                : geometry.bake(textures, DEFAULT_CONTEXT, state, name == null ? "unbaked" : name);
        if (quads == null) {
            quads = Collections.emptyList();
        }

        UnbakedModel.GuiLight guiLight = unbaked.guiLight();
        if (guiLight != null) {
            for (BakedQuad quad : quads) {
                quad.guiLight = guiLight.getName();
            }
        }

        Boolean ambientOcclusion = unbaked.ambientOcclusion();
        if (ambientOcclusion != null) {
            for (BakedQuad quad : quads) {
                if (quad.ambientOcclusion == null) {
                    quad.ambientOcclusion = ambientOcclusion;
                }
            }
        }

        for (BakedQuad quad : quads) {
            quad.blockAtlas = TextureSlots.isBlockAtlas(quad.icon);
        }

        IIcon particleIcon = textures.getIcon(UnbakedModel.PARTICLE_TEXTURE_REFERENCE);
        return BlockStateModelPart.fromQuads(quads, unbaked.transforms(), particleIcon);
    }
}
