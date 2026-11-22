package decok.dfcdvadstf.catframe.model.state.block;

import decok.dfcdvadstf.catframe.model.BakedModelCache;
import decok.dfcdvadstf.catframe.model.ParticleIconResolver;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockStateModelPart;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

/**
 * Lazy-baked single model. Holds a single modelPath, lazily retrieves from {@link BakedModelCache} at render time.
 * <p>
 * Used for model_mappings blocks (no blockstate, single model path).
 * Holds modelPath and lazily parses + bakes during collectParts.
 */
public class LazySingleBlockModel implements BlockStateModel {
    private final String modelPath;
    private final float rotationX;
    private final float rotationY;
    private final float rotationZ;
    private final boolean uvlock;

    public LazySingleBlockModel(String modelPath) {
        this(modelPath, 0, 0, 0, false);
    }

    /**
     * Lazy single model carrying the blockstate variant rotation and UV-lock.
     * <p>
     * Added for the unbaked layer: a blockstate variant may declare {@code x}/{@code y}/{@code z}
     * rotation and {@code uvlock}, none of which the single-argument constructor could express —
     * it keyed the bake cache with {@code buildKey(path, 0, 0)}, so rotated variants were
     * unrepresentable through this model. The dedicated entry point now keys with the same
     * four-angle form the resident model and the async pre-bake pipeline use, so such models are
     * served from one cache entry instead of two.
     */
    public LazySingleBlockModel(String modelPath, float rotationX, float rotationY, float rotationZ,
                                boolean uvlock) {
        this.modelPath = modelPath;
        this.rotationX = rotationX;
        this.rotationY = rotationY;
        this.rotationZ = rotationZ;
        this.uvlock = uvlock;
    }

    @Override
    public BlockStateModelPart collectParts(IBlockAccess world, int x, int y, int z, int metadata) {
        if (modelPath == null) return BlockStateModelPart.empty();
        String cacheKey = BakedModelCache.buildKey(modelPath, rotationX, rotationY, rotationZ, uvlock);
        BlockStateModelPart part = BakedModelCache.INSTANCE.get(cacheKey);
        return part != null ? part : BlockStateModelPart.empty();
    }

    public String getModelPath() {
        return modelPath;
    }

/**
     * Particle icon resolution: fetch from single-model cache, return explicit particle slot
     * (missing is null, mapped to missingno by ParticleIconResolver).
     */
    @Override
    public IIcon particleIcon(int metadata) {
        if (modelPath == null) return null;
        String cacheKey = BakedModelCache.buildKey(modelPath, rotationX, rotationY, rotationZ, uvlock);
        return ParticleIconResolver.fromPart(BakedModelCache.INSTANCE.get(cacheKey));
    }
}
