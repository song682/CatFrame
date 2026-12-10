package decok.dfcdvadstf.catframe.model.core.baking;

import decok.dfcdvadstf.catframe.model.BakedModelCache;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;

import javax.annotation.Nullable;

/**
 * Default {@link BakingContext}: leaf bakes are served by {@link BakedModelCache}, and the shared
 * {@code builtin/missing} part is scoped to the current bake-cache generation.
 *
 * <p>Thread-safe: the missing part is synchronised (it only changes at bake time), while
 * {@link #bakeModel} delegates to the already thread-safe {@link BakedModelCache}.
 */
public final class CachedBakingContext implements BakingContext {

    /** Process-wide instance used by {@link ModelBaker#DEFAULT_CONTEXT}. */
    public static final CachedBakingContext INSTANCE = new CachedBakingContext();

    /** Generation the cached missing part was resolved under; {@code -1} forces a reset on first use. */
    private long memoGeneration = -1;

    @Nullable
    private BlockStateModelPart missingPart;

    private CachedBakingContext() {
    }

    @Override
    @Nullable
    public BlockStateModelPart bakeModel(String modelPath, float rotationX, float rotationY, float rotationZ,
                                         boolean uvlock) {
        if (modelPath == null) return null;
        return BakedModelCache.INSTANCE.get(
                BakedModelCache.buildKey(modelPath, rotationX, rotationY, rotationZ, uvlock));
    }

    @Override
    @Nullable
    public synchronized BlockStateModelPart missingPart() {
        syncGeneration();
        if (missingPart == null) {
            missingPart = bakeModel("builtin/missing", 0, 0, 0, false);
        }
        return missingPart;
    }

    @Override
    public long generation() {
        return BakedModelCache.INSTANCE.getGeneration();
    }

    /** Drops the cached missing part when the bake cache moved to a new generation (reload / re-stitch). */
    private void syncGeneration() {
        long generation = BakedModelCache.INSTANCE.getGeneration();
        if (generation != memoGeneration) {
            missingPart = null;
            memoGeneration = generation;
        }
    }
}
