package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.core.baking.BakingContext;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.block.LazySingleBlockModel;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * One variant of a blockstate file, before baking. Counterpart of 26.1.2
 * {@code SingleVariant.Unbaked}.
 * <p>
 * Holds the model path plus the variant rotation / UV-lock; baking wraps them in a
 * {@link LazySingleBlockModel}, which resolves the part on the render thread through the bake
 * cache. That keeps the historical lazy semantics (nothing is baked at registration time) while
 * the rotation is now carried instead of being silently dropped.
 */
public final class SingleVariantUnbaked implements BlockStateModel.Unbaked {

    private final String modelPath;
    private final float rotationX;
    private final float rotationY;
    private final float rotationZ;
    private final boolean uvlock;

    public SingleVariantUnbaked(@Nullable String modelPath, float rotationX, float rotationY,
                                float rotationZ, boolean uvlock) {
        this.modelPath = modelPath;
        this.rotationX = rotationX;
        this.rotationY = rotationY;
        this.rotationZ = rotationZ;
        this.uvlock = uvlock;
    }

    /**
     * Wraps a parsed variant (its rotation and UV-lock are carried over).
     *
     * @param variant the parsed variant, may carry a null model path
     * @return the unbaked wrapper
     */
    public static SingleVariantUnbaked of(BlockstateJson.Variant variant) {
        return new SingleVariantUnbaked(variant.model, variant.x, variant.y, variant.z, variant.uvlock);
    }

    /**
     * The {@code builtin/missing} reference used when a blockstate resolves to no usable model.
     */
    public static SingleVariantUnbaked missing() {
        return new SingleVariantUnbaked("builtin/missing", 0, 0, 0, false);
    }

    /**
     * {@inheritDoc}
     * <p>
     * The context is not needed here: a single variant bakes no geometry of its own, it only
     * defers the leaf lookup to {@link LazySingleBlockModel}, which goes through the bake cache on
     * the render thread (that cache is already generation-scoped).
     */
    @Override
    public BlockStateModel bake(BakingContext context) {
        return new LazySingleBlockModel(modelPath, rotationX, rotationY, rotationZ, uvlock);
    }

    @Override
    public void resolveDependencies(Consumer<String> dependencyConsumer) {
        if (modelPath != null) dependencyConsumer.accept(modelPath);
    }
}
