package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * Factory turning a parsed blockstate file into the unbaked root of the same layout.
 * <p>
 * This is the seam where "a blockstate resource" becomes "a block-state model definition":
 * {@code variants} files become {@link VariantsRootUnbaked}, {@code multipart} files become
 * {@link MultipartRootUnbaked}, and a file declaring neither has no unbaked form (null) — the
 * resident model renders such a block as empty, so there is nothing to bake.
 *
 * <p>Dependency collection goes through the same entry point, so the three call sites that need
 * "every model path this blockstate references" cannot enumerate a different set than the one a
 * bake would touch.
 */
public final class BlockstateUnbaked {

    private BlockstateUnbaked() {
    }

    /**
     * Builds the unbaked root without a typed state definition (the legacy metadata lane).
     *
     * @param blockstate the parsed blockstate file
     * @return the unbaked root, or null when the file declares neither {@code variants} nor
     *         {@code multipart}
     */
    @Nullable
    public static BlockStateModel.UnbakedRoot from(@Nullable BlockstateJson blockstate) {
        return from(blockstate, null);
    }

    /**
     * Builds the unbaked root.
     *
     * @param blockstate the parsed blockstate file
     * @param definition typed state definition used to derive properties from metadata, or null
     * @return the unbaked root, or null when the file declares neither {@code variants} nor
     *         {@code multipart}
     */
    @Nullable
    public static BlockStateModel.UnbakedRoot from(@Nullable BlockstateJson blockstate,
                                                   @Nullable BlockStateDefinition<?> definition) {
        if (blockstate == null) return null;
        if (blockstate.multipart != null) return new MultipartRootUnbaked(blockstate, definition);
        if (blockstate.variants != null) return new VariantsRootUnbaked(blockstate, definition);
        return null;
    }

    /**
     * Notifies the consumer of every model path this blockstate depends on.
     * <p>
     * Null-safe convenience over {@link #from(BlockstateJson)} for the loaders that only need the
     * dependency set (texture stitching, namespace loading, async pre-bake planning).
     *
     * @param blockstate          the parsed blockstate file (null is a no-op)
     * @param dependencyConsumer  receives each non-null model path in declaration order
     */
    public static void resolveDependencies(@Nullable BlockstateJson blockstate,
                                           Consumer<String> dependencyConsumer) {
        BlockStateModel.UnbakedRoot root = from(blockstate);
        if (root != null) {
            root.resolveDependencies(dependencyConsumer);
        }
    }
}
