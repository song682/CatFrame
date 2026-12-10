package decok.dfcdvadstf.catframe.model.state;

import decok.dfcdvadstf.catframe.model.state.block.BlockState;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateDefinition;
import decok.dfcdvadstf.catframe.world.level.block.state.property.IntegerRangeProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.property.MappedMetaProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.property.MetaBlockProperty;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

/**
 * The warn-only consistency check between the two encoding paths: the resident reverse table
 * (single source of truth for writes) and the per-property {@code MetaBlockProperty#getMeta}
 * accumulation.
 * <p>
 * A property whose encoder disagrees with its decoder must not corrupt writes and must not abort
 * definition construction: the table wins, a warning is logged.
 * <p>
 * Pure state-layer classes: runs without booting the game.
 */
public class BlockStateMetaConsistencyTest {

    /**
     * Decodes bit 0 but always writes 0 back, so its encoder disagrees with its own decoder and
     * would fold "one" onto meta 0.
     */
    private static final class BrokenProperty extends MetaBlockProperty<String> {
        private BrokenProperty() {
            super("broken", String.class, Arrays.asList("zero", "one"));
        }

        @Override
        public String decode(int meta) {
            return (meta & 1) == 1 ? "one" : "zero";
        }

        @Override
        public int getMeta(String value, int existing) {
            return existing & ~1;
        }

        @Override
        public boolean needsExisting() {
            return false;
        }
    }

    @Test
    public void residentTableWinsOverAnInconsistentPropertyEncoder() {
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<>("broken")
                .add(new BrokenProperty())
                .create();

        BlockState zero = def.findState("zero");
        BlockState one = def.findState("one");

        assertEquals(0, def.getMetaFromState(zero));
        // the property encoder folds "one" onto meta 0; the resident table keeps meta 1
        assertEquals(1, def.getMetaFromState(one));
        assertSame(one, def.getStateFromMeta(1));
    }

    @Test
    public void consistentDefinitionAgreesWithPerPropertyEncoding() {
        MetaBlockProperty<String> color =
                MappedMetaProperty.of("color", Arrays.asList("white", "orange", "black"), 0x7, 0, false);
        MetaBlockProperty<Integer> age = IntegerRangeProperty.meta("age", 0, 1, 0x8, 3);
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<>("consistent")
                .add(color, age)
                .create();

        for (BlockState state : def.getAllStates()) {
            int expected = color.getMeta(state.getValue(color), 0);
            expected = age.getMeta(state.getValue(age), expected);
            assertEquals("state " + state.toVariantKey(), expected, def.getMetaFromState(state));
        }
    }
}
