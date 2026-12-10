package decok.dfcdvadstf.catframe.model.state;

import decok.dfcdvadstf.catframe.model.state.block.BlockState;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateDefinition;
import decok.dfcdvadstf.catframe.world.level.block.state.property.BooleanProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.property.MappedMetaProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.property.Property;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

/**
 * The not-encodable side of {@link BlockStateDefinition#getMetaFromState(BlockState)}: a state
 * without a metadata form must report -1 and leave the world/item writers untouched.
 * <p>
 * Three sources of unencodability, all physical 4-bit-nibble limits rather than implementation
 * choices:
 * <ol>
 *   <li>a dynamic property off its first value (dynamic properties never occupy meta bits);</li>
 *   <li>a state belonging to another definition;</li>
 *   <li>a cartesian combination outside the 0..15 reach of the default decode.</li>
 * </ol>
 * Pure state-layer classes: runs without booting the game.
 */
public class BlockStateMetaUnencodableTest {

    @Test
    public void dynamicPropertyOffItsFirstValueCannotBeEncoded() {
        Property<?> variant = MappedMetaProperty.of("variant", Arrays.asList("oak", "spruce"), 0x7, 0, false);
        Property<Boolean> powered = BooleanProperty.create("powered");
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<>("dynamic")
                .add(variant, powered)
                .dynamic(powered)
                .create();

        assertEquals(4, def.getStateCount());

        // true is the first value of a boolean property, i.e. the meta-decodable one
        BlockState decodable = def.findState("spruce", Boolean.TRUE);
        assertTrue(def.canEncode(decodable));
        assertEquals(1, def.getMetaFromState(decodable));

        BlockState dynamicOnly = def.findState("spruce", Boolean.FALSE);
        assertFalse(def.canEncode(dynamicOnly));
        assertEquals(-1, def.getMetaFromState(dynamicOnly));
    }

    @Test
    public void foreignAndNullStatesCannotBeEncoded() {
        BlockStateDefinition<String> left = new BlockStateDefinition.Builder<>("left")
                .add(MappedMetaProperty.of("variant", Arrays.asList("a", "b"), 0x7, 0, false))
                .create();
        BlockStateDefinition<String> right = new BlockStateDefinition.Builder<>("right")
                .add(MappedMetaProperty.of("variant", Arrays.asList("a", "b"), 0x7, 0, false))
                .create();

        assertEquals(-1, left.getMetaFromState(right.any()));
        assertEquals(-1, left.getMetaFromState(null));
        assertFalse(left.canEncode(right.any()));
        assertTrue(left.canEncode(left.any()));
    }

    @Test
    public void combinationsBeyondTheNibbleCannotBeEncoded() {
        Property<String> a = Property.create("a", String.class, Arrays.asList("0", "1", "2", "3"));
        Property<String> b = Property.create("b", String.class, Arrays.asList("0", "1", "2", "3"));
        Property<String> c = Property.create("c", String.class, Arrays.asList("0", "1", "2", "3"));
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<>("wide")
                .add(a, b, c)
                .create();

        assertEquals(64, def.getStateCount());

        int encodable = 0;
        for (BlockState state : def.getAllStates()) {
            int meta = def.getMetaFromState(state);
            if (meta >= 0) {
                encodable++;
                assertSame(state, def.getStateFromMeta(meta));
            }
        }
        // the default cartesian decode only reaches the first 16 combinations (property "a" fixed at 0)
        assertEquals(16, encodable);
        assertEquals(-1, def.getMetaFromState(def.findState("3", "3", "3")));
        assertEquals(0, def.getMetaFromState(def.findState("0", "0", "0")));
    }

    @Test
    public void metaCodecDefinitionStillEncodesThroughTheResidentTable() {
        // a positional codec has no per-property encoder, yet the reverse table covers it
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<>("codec")
                .add(Property.create("shape", String.class, Arrays.asList("straight", "left", "right")))
                .metaCodec(meta -> new Comparable<?>[]{meta % 2 == 0 ? "straight" : "left"})
                .create();

        assertTrue(def.canEncode(def.findState("straight")));
        assertTrue(def.canEncode(def.findState("left")));
        assertEquals(0, def.getMetaFromState(def.findState("straight")));
        assertEquals(1, def.getMetaFromState(def.findState("left")));
        // never produced by the codec, so no meta can express it
        assertEquals(-1, def.getMetaFromState(def.findState("right")));
    }
}
