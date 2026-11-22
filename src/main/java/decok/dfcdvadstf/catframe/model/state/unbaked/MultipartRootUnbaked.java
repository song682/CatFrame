package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.core.baking.BakingContext;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * {@code multipart}-layout blockstate root, before baking.
 * <p>
 * Thin state-keyed wrapper around {@link MultipartUnbaked}: the root role in 26.1.2
 * ({@code BlockStateModel.UnbakedRoot}) is exactly "answer a state with a model", and the merge
 * work itself belongs to the unbaked content.
 */
public final class MultipartRootUnbaked implements BlockStateModel.UnbakedRoot {

    private final MultipartUnbaked contents;

    /**
     * @param blockstate the parsed blockstate file (its {@code multipart} list is the only content)
     * @param definition typed state definition used to derive the property table from metadata,
     *                   or null when the block has none
     */
    public MultipartRootUnbaked(BlockstateJson blockstate, @Nullable BlockStateDefinition<?> definition) {
        this(blockstate, definition, false);
    }

    /**
     * @param facePreserving true for connection models (panes, fences/walls), whose merge must keep
     *                       the per-direction buckets and route leaves through the atlas gate
     */
    public MultipartRootUnbaked(BlockstateJson blockstate, @Nullable BlockStateDefinition<?> definition,
                                boolean facePreserving) {
        this.contents = new MultipartUnbaked(blockstate.multipart, facePreserving, definition);
    }

    @Override
    public BlockStateModel bake(int metadata, BakingContext context) {
        return contents.bake(context);
    }

    @Override
    public void resolveDependencies(Consumer<String> dependencyConsumer) {
        contents.resolveDependencies(dependencyConsumer);
    }
}
