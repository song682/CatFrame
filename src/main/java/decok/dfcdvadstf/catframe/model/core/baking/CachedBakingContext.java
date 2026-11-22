package decok.dfcdvadstf.catframe.model.core.baking;

import decok.dfcdvadstf.catframe.model.BakedModelCache;
import decok.dfcdvadstf.catframe.model.state.BlockStateModelPart;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Default {@link BakingContext}: leaf bakes are served by {@link BakedModelCache}, and the
 * shared-operation memo is scoped to the current bake-cache generation.
 *
 * <h3>Why the memo lives here instead of in the key</h3>
 * 26.1.2 composes the generation into the operation key. This implementation keeps the key as a
 * plain identity token and rebuilds the whole memo table whenever
 * {@link BakedModelCache#getGeneration()} moves. Both give the same guarantee (a reload never
 * returns a part baked against the previous atlas), but generation-scoped storage cannot be
 * bypassed by an implementor who forgets to put the generation into a key.
 *
 * <p>Thread-safe: memo mutation is synchronised (it only happens at bake time), while
 * {@link #bakeModel} delegates to the already thread-safe {@link BakedModelCache}.
 */
public final class CachedBakingContext implements BakingContext {

    /** Process-wide instance used by {@link ModelBaker#DEFAULT_CONTEXT}. */
    public static final CachedBakingContext INSTANCE = new CachedBakingContext();

    /** Shared-operation memo, keyed by identity (26.1.2 {@code SharedOperationKey}). */
    private final Map<SharedKey<?>, Object> memo = new IdentityHashMap<>();

    /** Generation the memo was filled under; {@code -1} forces a reset on first use. */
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
    @SuppressWarnings("unchecked")
    public synchronized <T> T compute(SharedKey<T> key) {
        syncGeneration();
        if (memo.containsKey(key)) {
            return (T) memo.get(key);
        }
        T value = key.compute(this);
        memo.put(key, value);
        return value;
    }

    @Override
    public long generation() {
        return BakedModelCache.INSTANCE.getGeneration();
    }

    /** Drops every memoised value when the bake cache moved to a new generation (reload / re-stitch). */
    private void syncGeneration() {
        long generation = BakedModelCache.INSTANCE.getGeneration();
        if (generation != memoGeneration) {
            memo.clear();
            missingPart = null;
            memoGeneration = generation;
        }
    }
}
