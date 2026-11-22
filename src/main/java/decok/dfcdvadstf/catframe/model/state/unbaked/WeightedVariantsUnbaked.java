package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.ParticleIconResolver;
import decok.dfcdvadstf.catframe.model.core.baking.BakingContext;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockStateModelPart;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/**
 * A weighted variant array of a blockstate file, before baking. Counterpart of 26.1.2
 * {@code WeightedVariants.Unbaked}.
 * <p>
 * The weighted pick itself stays with {@link BlockstateJson.VariantEntry#getVariant(int)} — the one
 * place the cumulative-weight walk is implemented — so this class only chooses the seed.
 */
public final class WeightedVariantsUnbaked implements BlockStateModel.Unbaked {

    /**
     * Seed used when no random source is supplied: the historical {@code metadata * 31} convention,
     * which keeps positional selection identical to the resident model's static lane.
     */
    private static final int METADATA_SEED_MULTIPLIER = 31;

    private final BlockstateJson.VariantEntry entry;

    public WeightedVariantsUnbaked(@Nullable BlockstateJson.VariantEntry entry) {
        this.entry = entry;
    }

    @Override
    public BlockStateModel bake(BakingContext context) {
        return new WeightedVariantsModel(entry, context);
    }

    @Override
    public void resolveDependencies(Consumer<String> dependencyConsumer) {
        BlockstateJson.forEachEntryModelPath(entry, dependencyConsumer);
    }

    /**
     * Baked weighted variants: one part per selection, drawn by seed.
     * <p>
     * {@link #collectParts(Random, List)} is the 26.1.2-shaped entry (a random source drives the
     * roll); the metadata overload feeds {@code metadata * 31} instead so the legacy call sites keep
     * their deterministic per-metadata pick.
     */
    private static final class WeightedVariantsModel implements BlockStateModel {

        private final BlockstateJson.VariantEntry entry;
        private final BakingContext context;

        private WeightedVariantsModel(@Nullable BlockstateJson.VariantEntry entry, BakingContext context) {
            this.entry = entry;
            this.context = context;
        }

        @Override
        public BlockStateModelPart collectParts(IBlockAccess world, int x, int y, int z, int metadata) {
            return partFor(metadata * METADATA_SEED_MULTIPLIER);
        }

        @Override
        public void collectParts(Random random, List<BlockStateModelPart> output) {
            BlockStateModelPart part = partFor(random != null ? random.nextInt() : 0);
            if (part != null && !part.isEmpty()) {
                output.add(part);
            }
        }

        @Override
        @Nullable
        public IIcon particleIcon(int metadata) {
            return ParticleIconResolver.fromPart(partFor(metadata * METADATA_SEED_MULTIPLIER));
        }

        private BlockStateModelPart partFor(int seed) {
            if (entry == null) return BlockStateModelPart.empty();
            BlockstateJson.Variant variant = entry.getVariant(seed);
            if (variant == null || variant.model == null) return BlockStateModelPart.empty();
            BlockStateModelPart part = context.bakeModel(variant.model, variant.x, variant.y, variant.z,
                    variant.uvlock);
            return part != null ? part : BlockStateModelPart.empty();
        }
    }
}
