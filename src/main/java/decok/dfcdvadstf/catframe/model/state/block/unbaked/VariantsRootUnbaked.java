package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.core.baking.BakingContext;
import decok.dfcdvadstf.catframe.model.state.BlockState;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockStateModelPart;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.BlockstateView;
import decok.dfcdvadstf.catframe.model.state.StateAddress;
import decok.dfcdvadstf.catframe.model.state.VariantSelector;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * {@code variants}-layout blockstate root, before baking. Counterpart of 26.1.2's
 * {@code VariantSelector}-backed root.
 * <p>
 * The key chain (property table → {@code "meta=N"} → numeric key → {@code "normal"}, with a meta-0
 * retry and a {@code builtin/missing} terminal fallback) lives in {@link VariantSelector}, shared
 * with the resident model, so the resident lane and this root cannot resolve differently.
 *
 * <h3>Memo ownership</h3>
 * This root owns the merge-level memo for its own states — the same cache the resident model used
 * to hold, moved to the layer that actually knows what a state means. Keys are the interned
 * {@link BlockState} identity (no string re-parsing, no code encoding, no boxing) with a metadata
 * array as the coordinate-free lane. Entries are dropped when
 * {@link BakingContext#generation()} moves, which is the only event that changes what a bake
 * produces (resource reload / re-stitch).
 * <p>
 * Two lanes are never memoised because their result is not a function of the state alone:
 * the provider property table (computed per position by {@code IBlockStateProvider}) and any
 * file whose weighted arrays make selection position-seeded.
 */
public final class VariantsRootUnbaked implements BlockStateModel.UnbakedRoot {

    private final BlockstateView view;
    @Nullable
    private final BlockStateDefinition<?> definition;
    /** True when a weighted array can pick a different entry per position (state-keyed memo would be wrong). */
    private final boolean positionDependentSelection;

    /** Typed lane memo: interned resolved state → baked model. */
    private final Map<BlockState, BlockStateModel> byState = new IdentityHashMap<>();
    /** Coordinate-free lane memo: metadata → baked model. */
    private final BlockStateModel[] byMeta = new BlockStateModel[16];
    private long memoGeneration = -1;

    /**
     * @param view       the repaired view of the blockstate file (its {@code variants} table is the
     *                   only content)
     * @param definition typed state definition used to derive the property table from metadata,
     *                   or null when the block has none (legacy meta key chain then applies)
     */
    public VariantsRootUnbaked(BlockstateView view, @Nullable BlockStateDefinition<?> definition) {
        this.view = view;
        this.definition = definition;
        this.positionDependentSelection = view.hasPositionDependentSelection();
    }

    @Override
    public BlockStateModel bake(StateAddress address, BakingContext context) {
        BlockState canonical = address.canonical();
        if (canonical != null) {
            if (positionDependentSelection) return compute(address, context);
            syncGeneration(context);
            BlockStateModel hit = byState.get(canonical);
            if (hit != null) return hit;
            BlockStateModel model = compute(address, context);
            byState.put(canonical, model);
            return model;
        }

        // Provider tables come from the world and the world-seeded legacy lane re-rolls per
        // position: neither is a function of the metadata alone.
        if (address.props() != null || address.worldSeeded() || positionDependentSelection) {
            return compute(address, context);
        }

        syncGeneration(context);
        int slot = address.metadata() & 15;
        BlockStateModel hit = byMeta[slot];
        if (hit != null) return hit;
        BlockStateModel model = compute(address, context);
        byMeta[slot] = model;
        return model;
    }

    @Override
    public void resolveDependencies(Consumer<String> dependencyConsumer) {
        view.forEachModelPath(dependencyConsumer);
    }

    /**
     * Resolves the variant for one address and bakes it, following the historical fallback chain:
     * selected variant → meta-0 variant → {@code builtin/missing}.
     */
    private BlockStateModel compute(StateAddress address, BakingContext context) {
        int metadata = address.metadata();
        int seed = address.variantsSeed();
        Map<String, String> props = address.propsFor(definition);

        BlockstateJson.Variant variant = VariantSelector.select(view, props, metadata, seed);
        if (variant == null || variant.model == null) {
            variant = VariantSelector.select(view, propsForMetaZero(), 0, seed);
        }

        BlockStateModelPart part;
        if (variant != null && variant.model != null) {
            part = context.bakeModel(variant.model, variant.x, variant.y, variant.z, variant.uvlock);
        } else {
            part = context.missingPart();
        }
        return new BakedStateModel(part != null ? part : BlockStateModelPart.empty(), true);
    }

    /**
     * Property table of the meta-0 state, for the retry leg of the fallback chain. Null (not empty)
     * without a definition, so the retry stays on the legacy metadata key chain.
     */
    @Nullable
    private Map<String, String> propsForMetaZero() {
        if (definition == null) return null;
        return VariantSelector.propsFromState(definition.getStateFromMeta(0));
    }

    /** Drops both memo tables when the bake cache moved to a new generation. */
    private void syncGeneration(BakingContext context) {
        long generation = context.generation();
        if (generation == memoGeneration) return;
        byState.clear();
        for (int i = 0; i < byMeta.length; i++) {
            byMeta[i] = null;
        }
        memoGeneration = generation;
    }
}
