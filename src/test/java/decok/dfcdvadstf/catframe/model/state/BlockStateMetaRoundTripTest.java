package decok.dfcdvadstf.catframe.model.state;

import decok.dfcdvadstf.catframe.model.state.property.BooleanProperty;
import decok.dfcdvadstf.catframe.model.state.property.EnumMetaProperty;
import decok.dfcdvadstf.catframe.model.state.property.IntegerRangeProperty;
import decok.dfcdvadstf.catframe.model.state.property.MappedMetaProperty;
import decok.dfcdvadstf.catframe.model.state.property.Property;
import decok.dfcdvadstf.catframe.model.state.property.TableMetaProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.DoubleBlockHalf;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Encoding round trip for {@link BlockStateDefinition#getMetaFromState(BlockState)} against the
 * resident decode table {@link BlockStateDefinition#getStateFromMeta(int)}.
 * <p>
 * Guards the contract of the write-back layer's single source of truth: for every encodable state,
 * {@code getStateFromMeta(getMetaFromState(s))} must return the same singleton, and when several
 * metas decode to one state the smallest one wins. Covers all four {@code MetaBlockProperty}
 * families plus the cartesian-product default path.
 * <p>
 * Pure state-layer classes: runs without booting the game.
 */
public class BlockStateMetaRoundTripTest {

    /** Every encodable state must decode back to the same singleton through its encoded meta. */
    private static void assertRoundTripAll(BlockStateDefinition<?> def) {
        for (BlockState state : def.getAllStates()) {
            int meta = def.getMetaFromState(state);
            assertTrue("state " + state.toVariantKey() + " must be encodable", meta >= 0);
            assertTrue("meta must stay inside the nibble", meta < 16);
            assertSame("decode(encode(s)) must return the same singleton",
                    state, def.getStateFromMeta(meta));
        }
    }

    @Test
    public void clampedMappedPropertyEncodesToTheSmallestMeta() {
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<String>("sapling")
                .add(MappedMetaProperty.of("variant", Arrays.asList("oak", "spruce", "birch"), 0x7, 0, false))
                .create();

        assertEquals(3, def.getStateCount());
        assertRoundTripAll(def);
        // metas 3..7 clamp to "birch", so the reverse table keeps the smallest meta 2
        assertSame(def.getStateFromMeta(2), def.getStateFromMeta(7));
        assertEquals(2, def.getMetaFromState(def.getStateFromMeta(7)));
    }

    @Test
    public void wrappedMappedPropertyRoundTrips() {
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<String>("log")
                .add(MappedMetaProperty.of("axis", Arrays.asList("y", "x", "z"), 0xC, 2, true))
                .create();

        assertEquals(3, def.getStateCount());
        assertRoundTripAll(def);
        // (meta >> 2) % 3: raw 3 wraps back to "y"
        assertSame(def.getStateFromMeta(0), def.getStateFromMeta(12));
        assertEquals(0, def.getMetaFromState(def.getStateFromMeta(12)));
    }

    @Test
    public void tablePropertyRoundTripsThroughItsRawSlots() {
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<String>("dirt")
                .add(TableMetaProperty.of("variant", Arrays.asList("default", "coarse", "podzol"),
                        0xF, 0, "default", "default", "coarse", "podzol"))
                .create();

        assertEquals(3, def.getStateCount());
        assertRoundTripAll(def);
        // raw 9 is outside the table and resolves to the fallback, i.e. the same state as meta 0
        assertSame(def.getStateFromMeta(0), def.getStateFromMeta(9));
    }

    @Test
    public void enumFieldModeRoundTrips() {
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<String>("double_plant")
                .add(EnumMetaProperty.create("half", DoubleBlockHalf.class,
                        Arrays.asList(DoubleBlockHalf.LOWER, DoubleBlockHalf.UPPER), 8, 3, false))
                .create();

        assertEquals(2, def.getStateCount());
        assertRoundTripAll(def);
        assertEquals(0, def.getMetaFromState(def.findState(DoubleBlockHalf.LOWER)));
        assertEquals(8, def.getMetaFromState(def.findState(DoubleBlockHalf.UPPER)));
    }

    @Test
    public void enumTableModeRoundTrips() {
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<String>("torch")
                .add(EnumMetaProperty.withTable("half", 0x7, 0, DoubleBlockHalf.LOWER,
                        DoubleBlockHalf.UPPER, DoubleBlockHalf.LOWER,
                        DoubleBlockHalf.LOWER, DoubleBlockHalf.LOWER))
                .create();

        assertEquals(2, def.getStateCount());
        assertRoundTripAll(def);
        // UPPER lives at raw 0, LOWER at raw 1
        assertEquals(0, def.getMetaFromState(def.findState(DoubleBlockHalf.UPPER)));
        assertEquals(1, def.getMetaFromState(def.findState(DoubleBlockHalf.LOWER)));
    }

    @Test
    public void integerRangePropertyRoundTrips() {
        BlockStateDefinition<String> crop = new BlockStateDefinition.Builder<String>("crop")
                .add(IntegerRangeProperty.meta("age", 0, 7, 0xF, 0))
                .create();
        assertEquals(8, crop.getStateCount());
        assertRoundTripAll(crop);
        for (int age = 0; age <= 7; age++) {
            assertEquals(age, crop.getMetaFromState(crop.findState(Integer.valueOf(age))));
        }

        BlockStateDefinition<String> repeater = new BlockStateDefinition.Builder<String>("repeater")
                .add(IntegerRangeProperty.meta("delay", 1, 4, 0xC, 2))
                .create();
        assertEquals(4, repeater.getStateCount());
        assertRoundTripAll(repeater);
        assertEquals(12, repeater.getMetaFromState(repeater.findState(Integer.valueOf(4))));
    }

    @Test
    public void independentByteFieldsCombineWithoutClippingEachOther() {
        // disjoint bit fields: color owns bits 0-1 (mask 0x3), delay owns bits 2-3 (mask 0xC)
        Property<?> color = MappedMetaProperty.of("color", Arrays.asList("white", "orange"), 0x3, 0, false);
        Property<?> delay = IntegerRangeProperty.meta("delay", 1, 4, 0xC, 2);
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<String>("combined")
                .add(color, delay)
                .create();

        assertEquals(8, def.getStateCount());
        assertRoundTripAll(def);
        // color=orange occupies bits 0-1 (value 1), delay=3 occupies bits 2-3 (raw 2 -> 8)
        assertEquals(9, def.getMetaFromState(def.findState("orange", Integer.valueOf(3))));
        assertSame(def.findState("orange", Integer.valueOf(3)), def.getStateFromMeta(9));
    }

    @Test
    public void cartesianProductDefaultPathRoundTrips() {
        Property<String> a = Property.create("a", String.class, Arrays.asList("a0", "a1"));
        Property<String> b = Property.create("b", String.class, Arrays.asList("b0", "b1"));
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<String>("plain")
                .add(a, b)
                .create();

        assertEquals(4, def.getStateCount());
        assertRoundTripAll(def);
        assertEquals(3, def.getMetaFromState(def.findState("a1", "b1")));
    }

    @Test
    public void singletonDefinitionEncodesToZero() {
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<String>("stone").create();
        assertTrue(def.isSingletonState());
        assertEquals(0, def.getMetaFromState(def.any()));
        assertTrue(def.canEncode(def.any()));
    }

    @Test
    public void dynamicPropertyAtItsFirstValueStillEncodes() {
        Property<?> variant = MappedMetaProperty.of("variant", Arrays.asList("oak", "spruce"), 0x7, 0, false);
        Property<Boolean> powered = BooleanProperty.create("powered");
        BlockStateDefinition<String> def = new BlockStateDefinition.Builder<String>("dynamic")
                .add(variant, powered)
                .dynamic(powered)
                .create();

        // true is the first value of a boolean property, so it is the meta-decodable one
        assertEquals(1, def.getMetaFromState(def.findState("spruce", Boolean.TRUE)));
    }
}
