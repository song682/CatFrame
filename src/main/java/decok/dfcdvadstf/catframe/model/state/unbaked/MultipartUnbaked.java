package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.ParticleIconResolver;
import decok.dfcdvadstf.catframe.model.core.baking.BakingContext;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockStateModelPart;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.MultipartSelector;
import decok.dfcdvadstf.catframe.model.state.VariantSelector;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A {@code multipart} blockstate, before baking. Counterpart of 26.1.2
 * {@code MultiPartModel.Unbaked}.
 * <p>
 * Condition matching and merging stay with {@link MultipartSelector} (the single implementation of
 * both merge strategies), so this class only supplies the property table, the seed and the context.
 *
 * <p>Two merge strategies exist because the render lanes differ: flat merge for ordinary multipart
 * blocks, face-preserving merge (plus the atlas gate) for connection models such as panes, where
 * the per-direction buckets must survive so cullfaces still behave like the vanilla pane model.
 */
public final class MultipartUnbaked implements BlockStateModel.Unbaked {

    /** Seed multiplier for the coordinate-free metadata lane (matches the resident model's convention). */
    private static final int METADATA_SEED_MULTIPLIER = 31;

    private final List<BlockstateJson.MultipartCase> cases;
    private final boolean facePreserving;
    @Nullable
    private final BlockStateDefinition<?> definition;

    /**
     * @param cases         the multipart case list (never null)
     * @param facePreserving true = face-map merge with the atlas gate (connection models),
     *                       false = flat merge (ordinary multipart)
     * @param definition    typed state definition used to derive the property table from metadata,
     *                      or null when the block has none (only unconditional cases then apply)
     */
    public MultipartUnbaked(List<BlockstateJson.MultipartCase> cases, boolean facePreserving,
                            @Nullable BlockStateDefinition<?> definition) {
        this.cases = cases != null ? cases : Collections.<BlockstateJson.MultipartCase>emptyList();
        this.facePreserving = facePreserving;
        this.definition = definition;
    }

    @Override
    public BlockStateModel bake(BakingContext context) {
        return new MultipartModel(cases, facePreserving, definition, context);
    }

    @Override
    public void resolveDependencies(Consumer<String> dependencyConsumer) {
        for (BlockstateJson.MultipartCase mpc : cases) {
            BlockstateJson.forEachEntryModelPath(mpc.apply, dependencyConsumer);
        }
    }

    /** Baked multipart: matches the cases against the state's property table and merges the leaves. */
    private static final class MultipartModel implements BlockStateModel {

        private final List<BlockstateJson.MultipartCase> cases;
        private final boolean facePreserving;
        @Nullable
        private final BlockStateDefinition<?> definition;
        private final BakingContext context;

        private MultipartModel(List<BlockstateJson.MultipartCase> cases, boolean facePreserving,
                               @Nullable BlockStateDefinition<?> definition, BakingContext context) {
            this.cases = cases;
            this.facePreserving = facePreserving;
            this.definition = definition;
            this.context = context;
        }

        @Override
        public BlockStateModelPart collectParts(IBlockAccess world, int x, int y, int z, int metadata) {
            Map<String, String> props = propsFor(metadata);
            int seed = MultipartSelector.positionSeed(x, y, z);
            return facePreserving
                    ? MultipartSelector.mergeByFace(cases, props, seed, context)
                    : MultipartSelector.mergeFlat(cases, props, seed, context);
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

        /**
         * Property table for condition matching. Null (not empty) when the block has no typed
         * definition — {@link MultipartSelector} treats both the same, but keeping the distinction
         * matches the resident model's fallback contract.
         */
        @Nullable
        private Map<String, String> propsFor(int metadata) {
            if (definition == null) return null;
            return VariantSelector.propsFromState(definition.getStateFromMeta(metadata));
        }
    }
}
