package decok.dfcdvadstf.catframe.model.state.property;

import decok.dfcdvadstf.catframe.world.level.block.state.Half;
import decok.dfcdvadstf.catframe.world.level.block.state.TorchFacing;
import decok.dfcdvadstf.catframe.world.level.block.state.property.BooleanProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.property.EnumMetaProperty;
import decok.dfcdvadstf.catframe.world.level.block.state.property.Property;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Regression tests for {@link Property#getNames()} using the serialized codec domain.
 *
 * <p>The blockstate variant-key validator matches JSON keys (lowercase serialized names)
 * against {@code getNames()}. When getNames went through {@code toString()}, enum-valued
 * properties whose constants override {@code getName()} (StringRepresentable vocabulary such
 * as {@link TorchFacing}) reported uppercase enum names, every real variant key was judged
 * invalid and the whole blockstate fell back to builtin/missing — the torch / redstone_torch
 * rendering bug. getNames must stay the exact mirror of {@link Property#getValueByName}.
 */
public class PropertyNamesSerializedTest {

    @Test
    public void enumMetaPropertyNamesAreSerializedLowerCase() {
        EnumMetaProperty<TorchFacing> facing = EnumMetaProperty.withTable("facing", 7, 0,
                TorchFacing.STANDING,
                TorchFacing.STANDING, TorchFacing.EAST, TorchFacing.WEST, TorchFacing.SOUTH,
                TorchFacing.NORTH, TorchFacing.STANDING, TorchFacing.STANDING, TorchFacing.STANDING);

        assertTrue(facing.getNames().contains("east"));
        assertTrue(facing.getNames().contains("standing"));
        assertFalse(facing.getNames().contains("EAST"));
        // Every name round-trips back through the parser (domain symmetry with getValueByName)
        for (String name : facing.getNames()) {
            assertEquals(name, facing.getName(facing.getValueByName(name)));
        }
    }

    @Test
    public void halfMetaPropertyUsesSerializedNamesAndMetadataMapping() {
        EnumMetaProperty<Half> half = EnumMetaProperty.create("half", Half.class,
                java.util.Arrays.asList(Half.BOTTOM, Half.TOP), 8, 3, false);

        assertEquals("top", Half.TOP.toString());
        assertEquals(java.util.Arrays.asList("bottom", "top"), half.getNames());
        assertEquals(Half.BOTTOM, half.getValueByName("bottom"));
        assertEquals(Half.TOP, half.getValueByName("top"));
        assertEquals(Half.BOTTOM, half.decode(0));
        assertEquals(Half.TOP, half.decode(8));
        assertEquals(11, half.getMeta(Half.TOP, 3));
        assertEquals(3, half.getMeta(Half.BOTTOM, 11));

        EnumMetaProperty<Half> stairHalf = EnumMetaProperty.create("half", Half.class,
                java.util.Arrays.asList(Half.BOTTOM, Half.TOP), 4, 2, false);
        assertEquals(Half.BOTTOM, stairHalf.decode(3));
        assertEquals(Half.TOP, stairHalf.decode(7));
    }

    @Test
    public void stringPropertyNamesAreTheValuesThemselves() {
        Property<String> prop = Property.create("color", String.class,
                java.util.Arrays.asList("white", "light_gray"));
        assertEquals(java.util.Arrays.asList("white", "light_gray"), prop.getNames());
    }

    @Test
    public void booleanPropertyNamesAreLowerCase() {
        BooleanProperty powered = BooleanProperty.create("powered");
        assertTrue(powered.getNames().contains("false"));
        assertTrue(powered.getNames().contains("true"));
    }
}
