package decok.dfcdvadstf.catframe.model.state.block;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.CatFrameConfig;
import decok.dfcdvadstf.catframe.adapter.vanilla.model.ChunkProbeCache;
import decok.dfcdvadstf.catframe.model.BakedModelCache;
import decok.dfcdvadstf.catframe.model.core.baking.ModelBaker;
import decok.dfcdvadstf.catframe.model.IBlockStateProvider;
import decok.dfcdvadstf.catframe.model.ModelRegistry;
import decok.dfcdvadstf.catframe.model.ParticleIconResolver;
import decok.dfcdvadstf.catframe.model.RenderDispatcher;
import decok.dfcdvadstf.catframe.model.state.*;
import decok.dfcdvadstf.catframe.model.state.unbaked.BlockstateUnbaked;
import net.minecraft.block.Block;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Resident state block model — single-implementation convergence.
 * <p>
 * This class unifies the four previously parallel data-driven world block models
 * via {@link Builder} configuration:
 * <ul>
 *   <li>{@code LazyBlockstateModel} — regular variants / multipart (typed
 *       {@link BlockStateDefinition} driven properties)</li>
 *   <li>{@code LazyRedirectModel} — per-meta redirect to another blockstate ({@link IMetadataBlockstateRedirect})</li>
 *   <li>{@code StairsBlockModel} — runtime corner shape (world-computed properties + typed updater)</li>
 *   <li>{@code PaneMultipartRedirectModel} — runtime connection state (world-computed properties + typed updater, face-map merge)</li>
 * </ul>
 *
 * <h3>Property sources (priority)</h3>
 * <ol>
 *   <li>typed {@link BlockStateDefinition}: {@code def.getStateFromMeta(meta)} resolves the resident state,
 *       then the {@link StateUpdater} overrides world-computed properties</li>
 *   <li>no typed definition but implements {@link IBlockStateProvider}: per-render fallback calls
 *       {@link IBlockStateProvider#getStateProperties}; a non-empty property table participates in variant matching</li>
 *   <li>neither: falls back to the blockstate's {@code meta=} / numeric key / {@code normal}</li>
 * </ol>
 *
 * <h3>One truth per state</h3>
 * Resolution itself is owned by the blockstate root built from the repaired
 * {@link BlockstateView} ({@code VariantsRootUnbaked} / {@code MultipartRootUnbaked} /
 * {@code RedirectRootUnbaked}). This class only turns a position into a {@link StateAddress},
 * applies the render predicate, and forwards to that root — so the resident, redirect, particle
 * and pre-bake lanes all resolve through the same code and the parsed blockstate file is never
 * mutated by a resident bake. The merge-level memo lives in the root as well.
 *
 * <h3>Variant key unification</h3>
 * Variant matching uniformly goes through {@link RenderDispatcher#buildVariantKey(Map)} (alphabetical order),
 * fully consistent with the data-driven path.
 */
@SideOnly(Side.CLIENT)
public final class ResidentStateModel implements BlockStateModel {

    private final Block block;
    @Nullable
    private final BlockstateJson bs;
    @Nullable
    private final BlockStateDefinition<?> def;
    @Nullable
    private final IMetadataBlockstateRedirect redirect;
    @Nullable
    private final String namespace;
    /** Explicit typed updater bound via {@link Builder#updater}; null falls back to the definition's own. */
    @Nullable
    private final StateUpdater updater;
    /** Explicit render predicate bound via {@link Builder#renderWhen}; null falls back to the definition's own. */
    @Nullable
    private final RenderPredicate predicate;
    /** Whether a null updater result has already been reported for this block (error once). */
    private boolean reportedUpdaterNull = false;
    private final boolean fullModel;
    /** pane mode: per-face merge + AtlasGuard baking (aligned with the original PaneMultipartRedirectModel). */
    private final boolean connectionMultipart;
    /**
     * The blockstate root this model resolves through — the only place geometry is chosen, and the
     * owner of the merge-level memo. Built in the constructor from the builder's declaration
     * (redirect, or the parsed file plus its typed definition); null when the block has nothing to
     * render.
     */
    @Nullable
    private final BlockStateModel.UnbakedRoot unbakedRoot;

    /**
     * Read-only property views per interned resolved state, for the tint pipeline's per-submission
     * payload. A state determines its own properties, so this cache is independent of the bake-cache
     * generation and never needs clearing; entries die with the model on reload.
     */
    private final Map<BlockState, Map<String, String>> propViews = new IdentityHashMap<>();

    private ResidentStateModel(Builder b) {
        this.block = b.block;
        this.bs = b.bs;
        this.def = b.def;
        this.redirect = b.redirect;
        this.namespace = b.namespace;
        this.updater = b.updater;
        this.predicate = b.predicate;
        this.fullModel = b.fullModel;
        this.connectionMultipart = b.connectionMultipart;
        this.unbakedRoot = b.unbakedRoot != null ? b.unbakedRoot : createRoot();
    }

    /**
     * Builds the root from the declaration this model was configured with.
     * <p>
     * Redirect wins over the parsed file: a redirecting block has no geometry of its own, its
     * metadata picks another blockstate. Both branches repair the target keys against this block's
     * typed definition, so no consumer ever sees an unvalidated mapping.
     */
    @Nullable
    private BlockStateModel.UnbakedRoot createRoot() {
        if (redirect != null) {
            return BlockstateUnbaked.redirect(redirect, namespace, def, connectionMultipart, describeOwner());
        }
        if (bs != null) {
            return BlockstateUnbaked.from(bs, def, describeOwner(), connectionMultipart);
        }
        return null;
    }

    /** Human-readable owner for validator logs. */
    private String describeOwner() {
        String id = Block.blockRegistry.getNameForObject(block);
        return "blockstate of " + (id != null ? id : String.valueOf(block));
    }

    /**
     * Effective typed updater: an explicitly bound one wins, otherwise the definition's own.
     * Null when this block needs no world-dependent update.
     */
    @Nullable
    private StateUpdater effectiveUpdater() {
        if (updater != null) return updater;
        return def != null ? def.getUpdater() : null;
    }

    /**
     * Effective render predicate: an explicitly bound one wins, otherwise the definition's own.
     * Null when the resolved state always renders.
     */
    @Nullable
    private RenderPredicate effectivePredicate() {
        if (predicate != null) return predicate;
        return def != null ? def.getRenderPredicate() : null;
    }

    /** One read-only context per resolution pass; the definition lookup feeds typed neighbour states. */
    private StateUpdateContext newContext(@Nullable IBlockAccess world, int x, int y, int z, int metadata) {
        return new StateUpdateContext(world, x, y, z, metadata, ModelRegistry::getStateDefinition);
    }

    /** Reports a null updater result once per block (error level), then the base state is used. */
    private void reportUpdaterNull() {
        if (!reportedUpdaterNull) {
            reportedUpdaterNull = true;
            CatFrame.logger.error("[ResidentStateModel] {}: state updater returned null; falling back to the base state",
                    describeOwner());
        }
    }

    // ==================== Render entry ====================

    @Override
    public BlockStateModelPart collectParts(IBlockAccess world, int x, int y, int z, int metadata) {
        return collectPartsWithProps(world, x, y, z, metadata).part;
    }

    @Override
    public CollectedPart collectPartsWithProps(IBlockAccess world, int x, int y, int z, int metadata) {
        if (unbakedRoot == null) return new CollectedPart(BlockStateModelPart.empty(), null);

        // Compile-window probe scratch: inside a chunk build (mixin-opened window) neighbor
        // reads of this resolution go through the per-thread (Block, meta) cache; outside a
        // window wrap returns the world untouched. Only world-reading updaters probe the world.
        StateUpdater upd = effectiveUpdater();
        RenderPredicate pred = effectivePredicate();
        if (upd != null && world != null) world = ChunkProbeCache.wrap(world);

        if (connectionMultipart && CatFrameConfig.shouldLogDebug()) {
            CatFrame.logger.info("[ResidentPane] block={} meta={}", Block.blockRegistry.getNameForObject(block),
                    metadata);
        }

        // Render veto, typed: an independent predicate may suppress rendering for the resolved
        // state (double plant upper half with a missing block below - renderBlockDoublePlant
        // parity; avoids the phantom upper half during the post-break sync window).
        if (pred != null) {
            BlockState base = def != null ? def.getStateFromMeta(metadata) : null;
            if (!pred.shouldRender(newContext(world, x, y, z, metadata), base)) {
                return new CollectedPart(BlockStateModelPart.empty(), null);
            }
        }

        int positionSeed = MultipartSelector.positionSeed(x, y, z);
        boolean worldSeeded = upd != null;

        // Typed lane: the updater resolves the world-dependent state, the root memoises per
        // interned state, and the tint payload is a per-state read-only view.
        if (def != null) {
            BlockState base = def.getStateFromMeta(metadata);
            BlockState resolved = base;
            if (upd != null) {
                resolved = upd.update(newContext(world, x, y, z, metadata), base);
                if (resolved == null) {
                    reportUpdaterNull();
                    resolved = base;
                }
            }
            StateAddress address = StateAddress.ofState(resolved, metadata, positionSeed, worldSeeded);
            BlockStateModel model = unbakedRoot.bake(address, ModelBaker.DEFAULT_CONTEXT);
            BlockStateModelPart part = model != null
                    ? model.collectParts(world, x, y, z, metadata)
                    : BlockStateModelPart.empty();
            return new CollectedPart(part, propsView(resolved));
        }

        // No typed definition: the provider's per-position table (when it supplies one) is the
        // only property source; otherwise the legacy metadata key chain applies.
        Map<String, String> props = resolveProps(world, x, y, z, metadata);
        StateAddress address = props != null
                ? StateAddress.ofProps(props, metadata, positionSeed, worldSeeded)
                : StateAddress.ofMeta(metadata, positionSeed, worldSeeded);
        BlockStateModel model = unbakedRoot.bake(address, ModelBaker.DEFAULT_CONTEXT);
        BlockStateModelPart part = model != null
                ? model.collectParts(world, x, y, z, metadata)
                : BlockStateModelPart.empty();
        Map<String, String> exposed = (props == null || props.isEmpty())
                ? null : Collections.unmodifiableMap(props);
        return new CollectedPart(part, exposed);
    }

    /**
     * Read-only property view of a resolved state, cached by state identity: the state determines
     * its own property table, so this never has to be invalidated with the bake cache.
     */
    @Nullable
    private Map<String, String> propsView(BlockState state) {
        // containsKey, not a null check: a state without properties has a null view, which is a
        // legitimate cached value and must not be recomputed on every submission.
        if (propViews.containsKey(state)) return propViews.get(state);
        Map<String, String> props = VariantSelector.propsFromState(state);
        Map<String, String> view = props.isEmpty() ? null : Collections.unmodifiableMap(props);
        propViews.put(state, view);
        return view;
    }

    @Override
    public boolean isFullModel() {
        return fullModel;
    }

    // ==================== Particle icon resolution (model-driven) ====================

    /**
     * Particle icon resolution (model-driven, aligned with 26.1.2 BlockStateModel#particleMaterial).
     * <p>
     * The bound root answers for the coordinate-free lane: variants use {@code metadata * 31} as the
     * selection seed with the meta-0 → {@code builtin/missing} fallback chain, multipart takes the
     * model of the <b>first resolvable case</b> (26.1.2 first-selector semantics, independent of the
     * property matching result). Both are the root's own rules, so a redirecting block resolves
     * through its target exactly as it renders.
     * <p>
     * {@link IBlockStateProvider} blocks keep the parsed-file chain below: their properties come
     * from the block instance, which a root built without a typed definition cannot query.
     */
    @Override
    public IIcon particleIcon(int metadata) {
        // A redirecting block has no geometry of its own: its root answers for the target, and must
        // do so even when the block also implements IBlockStateProvider (the provider's table
        // belongs to this block, not to the target file).
        if (unbakedRoot != null && (redirect != null || !(block instanceof IBlockStateProvider))) {
            BlockStateModel rooted = unbakedRoot.bake(StateAddress.ofMeta(metadata), ModelBaker.DEFAULT_CONTEXT);
            if (rooted != null) return rooted.particleIcon(metadata);
        }
        return particleFromParsedBlockstate(metadata);
    }

    /**
     * Legacy particle chain over the parsed file, used for {@link IBlockStateProvider} blocks (and
     * as the null-root fallback): property table from the provider (queried with a null world, the
     * block may already be gone), variants with the meta-0 / {@code builtin/missing} fallback,
     * multipart with the first resolvable case.
     */
    @Nullable
    private IIcon particleFromParsedBlockstate(int metadata) {
        if (bs == null) return null;
        BlockstateView view = BlockstateRepair.repair(bs, def, describeOwner());

        if (view.hasVariants()) {
            int seed = metadata * 31;
            BlockstateJson.Variant variant = VariantSelector.select(view,
                    resolveProps(null, 0, 0, 0, metadata), metadata, seed);
            if (variant == null || variant.model == null) {
                variant = VariantSelector.select(view, def != null
                        ? VariantSelector.propsFromState(def.getStateFromMeta(0)) : null, 0, seed);
            }
            BlockStateModelPart part = (variant != null && variant.model != null)
                    ? BakedModelCache.INSTANCE.get(
                    BakedModelCache.buildKey(variant.model, variant.x, variant.y, variant.z, variant.uvlock))
                    : BakedModelCache.INSTANCE.get(BakedModelCache.buildKey("builtin/missing", 0, 0, 0));
            return ParticleIconResolver.fromPart(part);
        }

        if (view.hasMultipart()) {
            for (BlockstateJson.MultipartCase mpc : view.multipart()) {
                if (mpc.apply == null) continue;
                BlockstateJson.Variant v = mpc.apply.getVariant(metadata * 31);
                if (v != null && v.model != null) {
                    BlockStateModelPart part = BakedModelCache.INSTANCE.get(
                            BakedModelCache.buildKey(v.model, v.x, v.y, v.z, v.uvlock));
                    return ParticleIconResolver.fromPart(part);
                }
            }
        }
        return null;
    }

    // ==================== Property sources ====================

    @Nullable
    private Map<String, String> resolveProps(IBlockAccess world, int x, int y, int z, int metadata) {
        if (def != null) {
            BlockState state = def.getStateFromMeta(metadata);
            return VariantSelector.propsFromState(state);
        }
        // Without a typed definition, fall back to the legacy provider: call
        // getStateProperties per render, restoring IBlockStateProvider's dynamic property
        // contract — otherwise the block would be shadowed by the resident model with no
        // property source and fall into the variants first-key fallback (every metadata
        // always rendering the first variant). When the provider returns null / an empty
        // table, the existing meta= / numeric key / normal fallback chain stays unchanged.
        if (block instanceof IBlockStateProvider) {
            Map<String, String> providerProps =
                    ((IBlockStateProvider) block).getStateProperties(world, x, y, z, metadata);
            if (providerProps != null && !providerProps.isEmpty()) return providerProps;
        }
        return null;
    }

    // ==================== Builder ====================

    public static Builder builder(Block block) {
        return new Builder(block);
    }

    public static final class Builder {
        private final Block block;
        private BlockstateJson bs;
        private BlockStateDefinition<?> def;
        private IMetadataBlockstateRedirect redirect;
        private String namespace;
        private StateUpdater updater;
        private RenderPredicate predicate;
        private boolean fullModel = true;
        private boolean connectionMultipart = false;
        private BlockStateModel.UnbakedRoot unbakedRoot;

        private Builder(Block block) {
            this.block = block;
        }

        public Builder blockstate(BlockstateJson bs) {
            this.bs = bs;
            return this;
        }

        /**
         * Overrides the root the constructor would build from {@link #blockstate} / {@link #redirect}.
         * <p>
         * Optional: {@code build()} builds the root itself, so a caller that only declares the
         * blockstate still gets the same resolution lane. Use this only to hand in a root that was
         * configured outside the builder.
         */
        public Builder unbaked(BlockStateModel.UnbakedRoot root) {
            this.unbakedRoot = root;
            return this;
        }

        public Builder stateDefinition(BlockStateDefinition<?> def) {
            this.def = def;
            return this;
        }

        public Builder redirect(IMetadataBlockstateRedirect redirect, String namespace) {
            this.redirect = redirect;
            this.namespace = namespace;
            return this;
        }

        /** Binds an explicit typed state updater (overrides the definition's own updater). */
        public Builder updater(StateUpdater updater) {
            this.updater = updater;
            return this;
        }

        /** Binds an explicit render predicate (overrides the definition's own predicate). */
        public Builder renderWhen(RenderPredicate predicate) {
            this.predicate = predicate;
            return this;
        }

        public Builder fullModel(boolean fullModel) {
            this.fullModel = fullModel;
            return this;
        }

        /** Enables pane connection multipart mode (face-map merge + AtlasGuard, isFullModel=false). */
        public Builder connectionMultipart() {
            this.connectionMultipart = true;
            this.fullModel = false;
            return this;
        }

        public ResidentStateModel build() {
            return new ResidentStateModel(this);
        }
    }
}
