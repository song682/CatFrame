package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.ParticleIconResolver;
import decok.dfcdvadstf.catframe.model.core.baking.BakingContext;
import decok.dfcdvadstf.catframe.model.state.BlockState;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockStateModelPart;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.BlockstateView;
import decok.dfcdvadstf.catframe.model.state.MultipartSelector;
import decok.dfcdvadstf.catframe.model.state.StateAddress;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * {@code multipart}-layout blockstate root, before baking.
 * <p>
 * Condition matching and merging stay with {@link MultipartSelector} (the single implementation of
 * both merge strategies), so this class only supplies the property table, the seed and the context.
 *
 * <p>Two merge strategies exist because the render lanes differ: flat merge for ordinary multipart
 * blocks, face-preserving merge (plus the atlas gate) for connection models such as panes, where
 * the per-direction buckets must survive so cullfaces still behave like the vanilla pane model.
 *
 * <h3>Memo ownership</h3>
 * Same contract as {@link VariantsRootUnbaked}: the root owns one baked model per interned
 * {@link BlockState}, drops everything when {@link BakingContext#generation()} moves, and never
 * memoises a lane whose result is not a function of the state alone (provider tables, weighted
 * arrays).
 */
public final class MultipartRootUnbaked implements BlockStateModel.UnbakedRoot {

    /** Seed multiplier for the coordinate-free lane (historical {@code metadata * 31} convention). */
    private static final int METADATA_SEED_MULTIPLIER = 31;

    private final BlockstateView view;
    @Nullable
    private final BlockStateDefinition<?> definition;
    /** true = face-map merge with the atlas gate (connection models), false = flat merge. */
    private final boolean facePreserving;
    /** True when a weighted array can pick a different entry per position. */
    private final boolean positionDependentSelection;

    /** Typed lane memo: interned resolved state → baked model. */
    private final Map<BlockState, BlockStateModel> byState = new IdentityHashMap<>();
    /** Coordinate-free lane memo: metadata → baked model. */
    private final BlockStateModel[] byMeta = new BlockStateModel[16];
    private long memoGeneration = -1;

    /**
     * @param view       the repaired view of the blockstate file (its {@code multipart} list is the
     *                   only content)
     * @param definition typed state definition used to derive the property table from metadata,
     *                   or null when the block has none
     */
    public MultipartRootUnbaked(BlockstateView view, @Nullable BlockStateDefinition<?> definition) {
        this(view, definition, false);
    }

    /**
     * @param facePreserving true for connection models (panes, fences/walls), whose merge must keep
     *                       the per-direction buckets and route leaves through the atlas gate
     */
    public MultipartRootUnbaked(BlockstateView view, @Nullable BlockStateDefinition<?> definition,
                                boolean facePreserving) {
        this.view = view;
        this.definition = definition;
        this.facePreserving = facePreserving;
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

    /** Matches the cases against the address's property table and merges the leaves. */
    private BlockStateModel compute(StateAddress address, BakingContext context) {
        List<BlockstateJson.MultipartCase> cases = view.multipart();
        Map<String, String> props = address.propsFor(definition);
        int seed = address.positionSeed();
        BlockStateModelPart part = facePreserving
                ? MultipartSelector.mergeByFace(cases, props, seed, context)
                : MultipartSelector.mergeFlat(cases, props, seed, context);
        return new MultipartModel(part, cases, context);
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

    /** Baked multipart: the merged geometry, plus the first-selector particle chain. */
    private static final class MultipartModel implements BlockStateModel {

        private final BlockStateModelPart part;
        private final List<BlockstateJson.MultipartCase> cases;
        private final BakingContext context;

        private MultipartModel(BlockStateModelPart part, List<BlockstateJson.MultipartCase> cases,
                               BakingContext context) {
            this.part = part;
            this.cases = cases;
            this.context = context;
        }

        @Override
        public BlockStateModelPart collectParts(IBlockAccess world, int x, int y, int z, int metadata) {
            return part;
        }

        @Override
        public boolean isFullModel() {
            return false;
        }

        /**
         * Particle icon: the first resolvable case, ignoring condition matching (26.1.2
         * first-selector semantics, shared by every particle resolution in this repository).
         */
        @Override
        @Nullable
        public IIcon particleIcon(int metadata) {
            int seed = metadata * METADATA_SEED_MULTIPLIER;
            for (BlockstateJson.MultipartCase mpc : cases) {
                if (mpc.apply == null) continue;
                BlockstateJson.Variant variant = mpc.apply.getVariant(seed);
                if (variant != null && variant.model != null) {
                    return ParticleIconResolver.fromPart(
                            context.bakeModel(variant.model, variant.x, variant.y, variant.z, variant.uvlock));
                }
            }
            return null;
        }
    }
}
