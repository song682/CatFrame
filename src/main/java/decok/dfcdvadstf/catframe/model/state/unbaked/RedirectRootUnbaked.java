package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.ModelManagerDataLoader;
import decok.dfcdvadstf.catframe.model.core.baking.BakingContext;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockStateModelPart;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.BlockstateRepair;
import decok.dfcdvadstf.catframe.model.state.BlockstateView;
import decok.dfcdvadstf.catframe.model.state.IMetadataBlockstateRedirect;
import decok.dfcdvadstf.catframe.model.state.StateAddress;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Root for a per-metadata blockstate redirect ({@link IMetadataBlockstateRedirect}): the block's
 * own metadata chooses another blockstate file, which then supplies the geometry.
 *
 * <h3>Why the targets are bound up front</h3>
 * The redirect target used to be resolved lazily, on the render thread, inside the first
 * {@code collectParts} of each metadata — which could read a blockstate file from disk in the
 * middle of a frame. Binding now happens once, at registration time, mirroring the redirect preload
 * that already runs before the stitch ({@code ModelManagerDataLoader} caches every reachable target
 * under {@code cachedRedirectBlockstates}, so binding is a pure lookup there). Baking therefore
 * performs no I/O: it is a slot read.
 *
 * <p>Each distinct target name binds a single root, shared by every metadata that redirects to it,
 * so the target's own state memo is shared too instead of being split per metadata.
 *
 * <p>A metadata whose target cannot be resolved binds to an empty model. That is deliberate: the
 * legacy behaviour of rendering nothing must not turn into an exception or a texture read per
 * frame, and the model instance is stable so the empty result is not recomputed.
 */
public final class RedirectRootUnbaked implements BlockStateModel.UnbakedRoot {

    @Nullable
    private final String namespace;
    @Nullable
    private final BlockStateDefinition<?> definition;
    private final boolean facePreserving;
    private final String owner;

    /** Bind table: metadata → target root ({@link #EMPTY_ROOT} when the target does not resolve). */
    private final BlockStateModel.UnbakedRoot[] byMeta = new BlockStateModel.UnbakedRoot[16];

    /** The model a metadata without a resolvable target renders (nothing). */
    private static final BlockStateModel EMPTY_MODEL = new BakedStateModel(BlockStateModelPart.empty(), true);

    /** Root bound for metadata without a resolvable target: always {@link #EMPTY_MODEL}. */
    private static final BlockStateModel.UnbakedRoot EMPTY_ROOT = new BlockStateModel.UnbakedRoot() {
        @Override
        public BlockStateModel bake(StateAddress address, BakingContext context) {
            return EMPTY_MODEL;
        }

        @Override
        public void resolveDependencies(Consumer<String> dependencyConsumer) {
        }
    };

    /**
     * @param redirect       the per-metadata redirect
     * @param namespace      namespace the target blockstate names are resolved in, or null when
     *                       unknown (every metadata then binds to {@link #EMPTY})
     * @param definition     the redirecting block's typed definition, used to repair the target's
     *                       variant keys against this block's property domain, or null
     * @param facePreserving true when the redirecting block is a connection model (panes, walls),
     *                       so a multipart target keeps its per-direction buckets
     * @param owner          human-readable owner for log context
     */
    public RedirectRootUnbaked(IMetadataBlockstateRedirect redirect, @Nullable String namespace,
                               @Nullable BlockStateDefinition<?> definition, boolean facePreserving,
                               String owner) {
        this.namespace = namespace;
        this.definition = definition;
        this.facePreserving = facePreserving;
        this.owner = owner;

        // One root per distinct target, shared by every metadata that redirects to it.
        Map<String, BlockStateModel.UnbakedRoot> bound = new HashMap<>();
        for (int meta = 0; meta < byMeta.length; meta++) {
            String targetName = redirect.redirect(meta);
            if (targetName == null || namespace == null) {
                byMeta[meta] = EMPTY_ROOT;
                continue;
            }
            BlockStateModel.UnbakedRoot root = bound.get(targetName);
            if (root == null) {
                root = bind(targetName);
                bound.put(targetName, root);
            }
            byMeta[meta] = root;
        }
    }

    @Override
    public BlockStateModel bake(StateAddress address, BakingContext context) {
        BlockStateModel.UnbakedRoot root = byMeta[address.metadata() & 15];
        return root.bake(address, context);
    }

    @Override
    public void resolveDependencies(Consumer<String> dependencyConsumer) {
        for (BlockStateModel.UnbakedRoot root : byMeta) {
            if (root != EMPTY_ROOT) {
                root.resolveDependencies(dependencyConsumer);
            }
        }
    }

    /**
     * Resolves one target name into a root. Never null: an unresolvable target binds to
     * {@link #EMPTY_ROOT}.
     */
    private BlockStateModel.UnbakedRoot bind(String targetName) {
        BlockstateJson target = lookup(targetName);
        if (target == null) return EMPTY_ROOT;
        BlockstateView view = BlockstateRepair.repair(target, definition, owner + " -> " + namespace + ":" + targetName);
        if (view.hasMultipart()) return new MultipartRootUnbaked(view, definition, facePreserving);
        if (view.hasVariants()) return new VariantsRootUnbaked(view, definition);
        return EMPTY_ROOT;
    }

    /**
     * Find (or load) the target blockstate: already loaded in this namespace first, then the
     * preloaded redirect cache, then a single read which is published back into
     * {@code loadedBlockstates} so the same file is not parsed twice.
     */
    @Nullable
    private BlockstateJson lookup(String targetName) {
        Map<String, BlockstateJson> namespaceStates = ModelManagerDataLoader.loadedBlockstates.get(namespace);
        BlockstateJson target = namespaceStates != null ? namespaceStates.get(targetName) : null;
        if (target == null) {
            target = ModelManagerDataLoader.cachedRedirectBlockstates.get(namespace + ":" + targetName);
        }
        if (target == null) {
            target = ModelManagerDataLoader.loadSingleBlockstate(namespace, targetName);
            if (target != null) {
                if (namespaceStates == null) {
                    namespaceStates = new HashMap<>();
                    ModelManagerDataLoader.loadedBlockstates.put(namespace, namespaceStates);
                }
                namespaceStates.put(targetName, target);
            }
        }
        return target;
    }
}
