package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.ParticleIconResolver;
import decok.dfcdvadstf.catframe.model.core.baking.BakingContext;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockStateModelPart;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.VariantSelector;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.function.Consumer;

/**
 * {@code variants}-layout blockstate root, before baking. Counterpart of 26.1.2's
 * {@code VariantSelector}-backed root.
 * <p>
 * The key chain (property table → {@code "meta=N"} → numeric key → {@code "normal"}, with a meta-0
 * retry and a {@code builtin/missing} terminal fallback) lives in {@link VariantSelector}, shared
 * with {@code ResidentStateModel}, so the resident lane and this root cannot resolve differently.
 */
public final class VariantsRootUnbaked implements BlockStateModel.UnbakedRoot {

    /** Seed used by the coordinate-free lane (historical {@code metadata * 31} convention). */
    private static final int METADATA_SEED_MULTIPLIER = 31;

    private final BlockstateJson blockstate;
    @Nullable
    private final BlockStateDefinition<?> definition;

    /**
     * @param blockstate the parsed blockstate file (its {@code variants} table is the only content)
     * @param definition typed state definition used to derive the property table from metadata,
     *                   or null when the block has none (legacy meta key chain then applies)
     */
    public VariantsRootUnbaked(BlockstateJson blockstate, @Nullable BlockStateDefinition<?> definition) {
        this.blockstate = blockstate;
        this.definition = definition;
    }

    /**
     * {@inheritDoc}
     * <p>
     * The baked model is metadata-generic: it derives the property table from the metadata it is
     * handed per {@code collectParts}, so one instance serves every state of the block. The
     * metadata argument therefore does not select the content — only {@link
     * #visualEqualityGroup(int)} reflects it.
     */
    @Override
    public BlockStateModel bake(int metadata, BakingContext context) {
        return new VariantsModel(blockstate, definition, context);
    }

    @Override
    public void resolveDependencies(Consumer<String> dependencyConsumer) {
        blockstate.forEachModelPath(dependencyConsumer);
    }

    /** Baked variants root: resolves one variant per state and defers the leaf bake to the context. */
    private static final class VariantsModel implements BlockStateModel {

        private final BlockstateJson blockstate;
        @Nullable
        private final BlockStateDefinition<?> definition;
        private final BakingContext context;

        private VariantsModel(BlockstateJson blockstate, @Nullable BlockStateDefinition<?> definition,
                              BakingContext context) {
            this.blockstate = blockstate;
            this.definition = definition;
            this.context = context;
        }

        @Override
        public BlockStateModelPart collectParts(IBlockAccess world, int x, int y, int z, int metadata) {
            return partFor(metadata);
        }

        @Override
        @Nullable
        public IIcon particleIcon(int metadata) {
            return ParticleIconResolver.fromPart(partFor(metadata));
        }

        /**
         * Resolves the variant for one metadata value and bakes it, following the resident model's
         * fallback chain: selected variant → meta-0 variant → {@code builtin/missing}.
         */
        private BlockStateModelPart partFor(int metadata) {
            int seed = metadata * METADATA_SEED_MULTIPLIER;
            BlockstateJson.Variant variant = VariantSelector.select(blockstate, propsFor(metadata), metadata, seed);
            if (variant == null || variant.model == null) {
                variant = VariantSelector.select(blockstate, propsFor(0), 0, seed);
            }

            String modelPath;
            float rotX, rotY, rotZ;
            boolean uvlock;
            if (variant != null && variant.model != null) {
                modelPath = variant.model;
                rotX = variant.x;
                rotY = variant.y;
                rotZ = variant.z;
                uvlock = variant.uvlock;
            } else {
                modelPath = "builtin/missing";
                rotX = 0;
                rotY = 0;
                rotZ = 0;
                uvlock = false;
            }

            BlockStateModelPart part = context.bakeModel(modelPath, rotX, rotY, rotZ, uvlock);
            return part != null ? part : BlockStateModelPart.empty();
        }

        /**
         * Property table for the typed lane; null (not empty) without a definition, so
         * {@link VariantSelector} falls back to the legacy metadata key chain.
         */
        @Nullable
        private Map<String, String> propsFor(int metadata) {
            if (definition == null) return null;
            return VariantSelector.propsFromState(definition.getStateFromMeta(metadata));
        }
    }
}
