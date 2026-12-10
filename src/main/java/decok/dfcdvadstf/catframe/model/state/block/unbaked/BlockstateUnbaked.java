package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.BlockstateRepair;
import decok.dfcdvadstf.catframe.model.state.BlockstateView;
import decok.dfcdvadstf.catframe.model.state.IMetadataBlockstateRedirect;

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
 * <p>Every root is built on the repaired {@link BlockstateRepair} view, never on the parsed file,
 * so repair is always applied before a root exists and the parsed file is never mutated for a
 * resident bake. Two owners of one file (redirect targets, {@code state_mapping} references) get
 * independent views repaired against their own property domain.
 *
 * <p>Dependency collection goes through the same entry point, so the three call sites that need
 * "every model path this blockstate references" cannot enumerate a different set than the one a
 * bake would touch.
 */
public final class BlockstateUnbaked {

    private BlockstateUnbaked() {
    }

    /**
     * Builds the unbaked root for a resident block.
     *
     * @param blockstate the parsed blockstate file
     * @param definition typed state definition used to derive properties from metadata, or null
     * @param owner      human-readable owner for repair log context
     * @return the unbaked root, or null when the file declares neither {@code variants} nor
     *         {@code multipart}
     */
    @Nullable
    public static BlockStateModel.UnbakedRoot from(@Nullable BlockstateJson blockstate,
                                                   @Nullable BlockStateDefinition<?> definition,
                                                   String owner) {
        return from(blockstate, definition, owner, false);
    }

    /**
     * Builds the unbaked root for a resident block.
     *
     * @param facePreserving true for connection models (panes, fences/walls): their multipart must
     *                       keep the per-direction buckets and the atlas gate
     * @see #from(BlockstateJson, BlockStateDefinition, String)
     */
    @Nullable
    public static BlockStateModel.UnbakedRoot from(@Nullable BlockstateJson blockstate,
                                                   @Nullable BlockStateDefinition<?> definition,
                                                   String owner, boolean facePreserving) {
        if (blockstate == null) return null;
        BlockstateView view = BlockstateRepair.repair(blockstate, definition, owner);
        if (view.hasMultipart()) return new MultipartRootUnbaked(view, definition, facePreserving);
        if (view.hasVariants()) return new VariantsRootUnbaked(view, definition);
        return null;
    }

    /**
     * Builds the unbaked root for a block whose geometry comes from another blockstate file chosen
     * per metadata.
     * <p>
     * The targets are bound while the root is constructed, so this must be called at registration
     * time, not at bake time (see {@link RedirectRootUnbaked}).
     *
     * @param redirect       the per-metadata redirect
     * @param namespace      namespace the target names resolve in, or null when unknown
     * @param definition     the redirecting block's typed definition, or null
     * @param facePreserving true for connection models (see
     *                       {@link #from(BlockstateJson, BlockStateDefinition, String, boolean)})
     * @param owner          human-readable owner for repair log context
     * @return the unbaked root, never null
     */
    public static BlockStateModel.UnbakedRoot redirect(IMetadataBlockstateRedirect redirect,
                                                       @Nullable String namespace,
                                                       @Nullable BlockStateDefinition<?> definition,
                                                       boolean facePreserving,
                                                       String owner) {
        return new RedirectRootUnbaked(redirect, namespace, definition, facePreserving, owner);
    }

    /**
     * Notifies the consumer of every model path this blockstate depends on.
     * <p>
     * Reads the parsed file rather than a repaired view: the dependency set is used for texture
     * collection and pre-bake planning, where an extra path costs one idempotent texture lookup
     * while a repair pass would cost a copy per call site per stitch.
     *
     * @param blockstate          the parsed blockstate file (null is a no-op)
     * @param dependencyConsumer  receives each non-null model path in declaration order
     */
    public static void resolveDependencies(@Nullable BlockstateJson blockstate,
                                           Consumer<String> dependencyConsumer) {
        if (blockstate != null) {
            blockstate.forEachModelPath(dependencyConsumer);
        }
    }
}
