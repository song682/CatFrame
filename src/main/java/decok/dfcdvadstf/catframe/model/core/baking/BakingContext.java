package decok.dfcdvadstf.catframe.model.core.baking;

import decok.dfcdvadstf.catframe.model.state.BlockStateModelPart;

import javax.annotation.Nullable;

/**
 * Baking context. Counterpart of {@code ModelBaker} in 26.1.2.
 * <p>
 * 26.1.2 models the baker as an interface handed to every {@code Unbaked#bake} call, so a bake
 * sees the per-load state (resolved models, stitched materials, the shared-operation memo) as a
 * parameter instead of reaching for globals. This repository used to expose only the static
 * {@link ModelBaker} facade, which cannot be passed as an argument (private constructor) — so the
 * unbaked layer had no way to receive its environment. This interface restores that parameter.
 *
 * <h3>Responsibilities</h3>
 * <ul>
 *   <li>{@link #bakeModel} — the single leaf entry point (one model path + rotation + UV-lock
 *       resolves to one {@link BlockStateModelPart}), backed by {@code BakedModelCache}</li>
 *   <li>{@link #missingPart} — the shared {@code builtin/missing} replacement (26.1.2
 *       {@code ModelBaker#missingBlockModelPart})</li>
 *   <li>{@link #compute} — shared-operation memo (26.1.2 {@code ModelBaker#compute}); results are
 *       bound to the bake-cache generation, so a resource reload drops them automatically</li>
 * </ul>
 *
 * <p>Implementations must be safe to call from the render thread and from the async bake workers.
 * The default instance is {@link CachedBakingContext#INSTANCE}, exposed as
 * {@link ModelBaker#DEFAULT_CONTEXT}.
 */
public interface BakingContext {

    /**
     * Bakes (or fetches from the bake cache) a single model with a rotation and UV-lock applied.
     *
     * @param modelPath model path (e.g. {@code "block/stone"}, {@code "builtin/missing"})
     * @param rotationX X-axis rotation angle in degrees
     * @param rotationY Y-axis rotation angle in degrees
     * @param rotationZ Z-axis rotation angle in degrees
     * @param uvlock    whether to lock UVs to world axes under rotation
     * @return the baked part, or null on failure
     */
    @Nullable
    BlockStateModelPart bakeModel(String modelPath, float rotationX, float rotationY, float rotationZ,
                                  boolean uvlock);

    /**
     * The shared {@code builtin/missing} part (MissingNo), resolved lazily and scoped to the
     * current bake-cache generation.
     *
     * @return the missing part, or null when even {@code builtin/missing} cannot be baked
     */
    @Nullable
    BlockStateModelPart missingPart();

    /**
     * Shared-operation memo: {@code key#compute(this)} runs at most once per key per bake-cache
     * generation.
     * <p>
     * Keys are compared by identity (a key is normally a per-instance field), matching 26.1.2
     * {@code SharedOperationKey} semantics. The generation is enforced by the context itself
     * rather than by the caller, so an implementation cannot forget to invalidate: a reload
     * changes {@code BakedModelCache#getGeneration} and every memo entry is dropped.
     *
     * @param key the operation key (identity-compared)
     * @param <T> result type
     * @return the memoised (or freshly computed) result
     */
    <T> T compute(SharedKey<T> key);

    /**
     * The bake-cache generation this context currently serves. It changes on every resource
     * reload / re-stitch, so a memo held outside this interface (a blockstate root keeps one)
     * can drop its entries by comparing the value it was filled under with this one.
     *
     * @return the current bake-cache generation
     */
    long generation();

    /**
     * A deferred computation shared through {@link BakingContext#compute}. Counterpart of 26.1.2
     * {@code ModelBaker.SharedOperationKey}.
     */
    @FunctionalInterface
    interface SharedKey<T> {
        /**
         * @param context the context performing the bake
         * @return the computed value
         */
        T compute(BakingContext context);
    }
}
