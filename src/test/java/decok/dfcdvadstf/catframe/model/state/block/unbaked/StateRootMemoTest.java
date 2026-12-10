package decok.dfcdvadstf.catframe.model.state.unbaked;

import decok.dfcdvadstf.catframe.model.core.baking.BakingContext;
import decok.dfcdvadstf.catframe.model.state.block.BlockState;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;
import decok.dfcdvadstf.catframe.model.state.block.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.block.BlockstateRepair;
import decok.dfcdvadstf.catframe.model.state.block.StateAddress;
import decok.dfcdvadstf.catframe.model.state.block.unbaked.BlockstateUnbaked;
import decok.dfcdvadstf.catframe.model.state.block.unbaked.MultipartRootUnbaked;
import decok.dfcdvadstf.catframe.model.state.block.unbaked.VariantsRootUnbaked;
import decok.dfcdvadstf.catframe.world.level.block.state.property.BooleanProperty;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Verification for the merge-level memo owned by the blockstate roots
 * ({@link VariantsRootUnbaked} / {@link MultipartRootUnbaked}): one baked model per interned
 * {@link BlockState}, dropped when the bake-cache generation moves, and skipped whenever the
 * result is not a function of the state alone (position-seeded weighted arrays).
 * <p>
 * The memo used to live in {@code ResidentStateModel} keyed by a state-index code; it moved to
 * the roots, which address states by identity. These tests therefore exercise the roots directly:
 * they inject a fake {@link BakingContext}, so no bake cache, icon map or game bootstrap is
 * involved.
 */
public class StateRootMemoTest {

    /** Two static boolean properties; meta decodes them as a cartesian product (east fastest). */
    private static BlockStateDefinition<String> twoStaticBools() {
        return new BlockStateDefinition.Builder<>("memo-test")
                .add(BooleanProperty.create("north"), BooleanProperty.create("east"))
                .create();
    }

    /** A variants file whose {@code normal} entry is an array with the given weights. */
    private static BlockstateJson variants(String key, int... weights) {
        BlockstateJson bs = new BlockstateJson();
        bs.variants = new HashMap<>();
        bs.variants.put(key, entryOf(weights));
        return bs;
    }

    /** A multipart file with one unconditional case carrying the given weights. */
    private static BlockstateJson multipart(int... weights) {
        BlockstateJson bs = new BlockstateJson();
        bs.multipart = new ArrayList<>();
        BlockstateJson.MultipartCase caseEntry = new BlockstateJson.MultipartCase();
        caseEntry.apply = entryOf(weights);
        bs.multipart.add(caseEntry);
        return bs;
    }

    private static BlockstateJson.VariantEntry entryOf(int... weights) {
        BlockstateJson.VariantEntry entry = new BlockstateJson.VariantEntry();
        entry.list = weights(weights);
        return entry;
    }

    private static List<BlockstateJson.Variant> weights(int... ws) {
        List<BlockstateJson.Variant> list = new ArrayList<>();
        for (int w : ws) {
            BlockstateJson.Variant variant = new BlockstateJson.Variant();
            variant.model = "test/model";
            variant.weight = w;
            list.add(variant);
        }
        return list;
    }

    private static BlockStateModel.UnbakedRoot root(BlockstateJson bs, BlockStateDefinition<?> def) {
        BlockStateModel.UnbakedRoot root = BlockstateUnbaked.from(bs, def, "memo-test");
        assertNotNull("fixture blockstate must expose a root", root);
        return root;
    }

    @Test
    public void weightedArraysArePositionDependent() {
        assertFalse("a weight-1 array resolves deterministically and stays memo-eligible",
                BlockstateRepair.repair(variants("normal", 1), null, "memo-test")
                        .hasPositionDependentSelection());
        assertTrue("a weights-sum > 1 array re-rolls per position",
                BlockstateRepair.repair(variants("normal", 1, 1), null, "memo-test")
                        .hasPositionDependentSelection());
        assertTrue("a weighted multipart apply entry is position-dependent as well",
                BlockstateRepair.repair(multipart(2, 1), null, "memo-test")
                        .hasPositionDependentSelection());
    }

    @Test
    public void sameStateReusesOneBakedModel() {
        BlockStateDefinition<?> def = twoStaticBools();
        BlockStateModel.UnbakedRoot root = root(variants("normal", 1), def);
        FakeBakingContext context = new FakeBakingContext();
        BlockState state = def.getStateFromMeta(1);

        BlockStateModel first = root.bake(StateAddress.ofState(state, 1, 0, false), context);
        BlockStateModel second = root.bake(StateAddress.ofState(state, 1, 987654, false), context);

        assertSame("same interned state must reuse the memoized model", first, second);
        assertSame("the memoized model hands out one fixed part",
                first.collectParts(null, 0, 0, 0, 1), second.collectParts(null, 5, 6, 7, 1));
        assertEquals("the second bake must be a memo hit, not a re-bake", 1, context.bakeCalls);
    }

    @Test
    public void differentStatesGetSeparateEntries() {
        BlockStateDefinition<?> def = twoStaticBools();
        BlockStateModel.UnbakedRoot root = root(variants("normal", 1), def);
        FakeBakingContext context = new FakeBakingContext();
        BlockState firstState = def.getStateFromMeta(1);  // north=true,  east=false
        BlockState secondState = def.getStateFromMeta(2); // north=false, east=true
        assertNotSame("the fixture needs two distinct interned states", firstState, secondState);

        BlockStateModel first = root.bake(StateAddress.ofState(firstState, 1, 0, false), context);
        BlockStateModel second = root.bake(StateAddress.ofState(secondState, 2, 0, false), context);
        assertNotSame("different states must not share an entry", first, second);

        assertSame(first, root.bake(StateAddress.ofState(firstState, 1, 777777, false), context));
        assertSame(second, root.bake(StateAddress.ofState(secondState, 2, 777777, false), context));
        assertEquals("each state bakes exactly once", 2, context.bakeCalls);
    }

    @Test
    public void weightedArrayTargetsSkipTheMemo() {
        BlockStateDefinition<?> def = twoStaticBools();
        BlockStateModel.UnbakedRoot root = root(variants("normal", 1, 1), def);
        FakeBakingContext context = new FakeBakingContext();
        BlockState state = def.getStateFromMeta(1);

        BlockStateModel first = root.bake(StateAddress.ofState(state, 1, 0, false), context);
        BlockStateModel second = root.bake(StateAddress.ofState(state, 1, 987654, false), context);

        assertNotSame("position-seeded selection must re-run per bake", first, second);
        assertTrue("both bakes must reach the context", context.bakeCalls >= 2);
    }

    @Test
    public void generationBumpDropsTheMemo() {
        BlockStateDefinition<?> def = twoStaticBools();
        BlockStateModel.UnbakedRoot root = root(variants("normal", 1), def);
        FakeBakingContext context = new FakeBakingContext();
        BlockState state = def.getStateFromMeta(1);
        StateAddress address = StateAddress.ofState(state, 1, 0, false);

        BlockStateModel before = root.bake(address, context);
        assertSame(before, root.bake(address, context));

        context.generation++; // resource reload / re-stitch

        BlockStateModel after = root.bake(address, context);
        assertNotSame("generation change must drop stale memo entries", before, after);
        assertSame("the new generation memoizes again", after, root.bake(address, context));
    }

    @Test
    public void multipartRootSharesTheSameContract() {
        BlockStateDefinition<?> def = twoStaticBools();
        BlockStateModel.UnbakedRoot root = root(multipart(1), def);
        FakeBakingContext context = new FakeBakingContext();
        BlockState state = def.getStateFromMeta(1);

        BlockStateModel first = root.bake(StateAddress.ofState(state, 1, 0, false), context);
        BlockStateModel second = root.bake(StateAddress.ofState(state, 1, 42, false), context);
        assertSame("multipart roots memoize per state as well", first, second);

        context.generation++;
        assertNotSame("multipart roots also drop the memo on a generation change",
                first, root.bake(StateAddress.ofState(state, 1, 42, false), context));
    }

    @Test
    public void fileWithoutLayoutHasNoRoot() {
        assertNull("a file with neither variants nor multipart has no unbaked form",
                BlockstateUnbaked.from(new BlockstateJson(), twoStaticBools(), "memo-test"));
    }

    /** Hands out one fixed part and counts leaf bakes, so memo hits are observable. */
    private static final class FakeBakingContext implements BakingContext {

        private final BlockStateModelPart part = BlockStateModelPart.empty();
        private long generation;
        private int bakeCalls;

        @Override
        public BlockStateModelPart bakeModel(String modelPath, float rotationX, float rotationY,
                                             float rotationZ, boolean uvlock) {
            bakeCalls++;
            return part;
        }

        @Override
        public BlockStateModelPart missingPart() {
            bakeCalls++;
            return part;
        }

        @Override
        public long generation() {
            return generation;
        }
    }
}
