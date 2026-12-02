package decok.dfcdvadstf.catframe.model.state.property;

import decok.dfcdvadstf.catframe.core.Direction;
import decok.dfcdvadstf.catframe.world.level.block.state.ComparatorMode;
import decok.dfcdvadstf.catframe.world.level.block.state.DoorHingeSide;
import decok.dfcdvadstf.catframe.world.level.block.state.DoubleBlockHalf;
import decok.dfcdvadstf.catframe.world.level.block.state.SlabType;
import decok.dfcdvadstf.catframe.world.level.block.state.StairsShape;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;

/**
 * Serialization and navigation contracts for high-version blockstate property enums.
 */
public class BlockStateEnumSerializationTest {

    @Test
    public void doubleBlockHalfSerializesAndLinksHalves() {
        assertEquals("upper", DoubleBlockHalf.UPPER.toString());
        assertEquals("lower", DoubleBlockHalf.LOWER.getSerializedName());
        assertEquals(Direction.DOWN, DoubleBlockHalf.UPPER.getDirectionToOther());
        assertEquals(Direction.UP, DoubleBlockHalf.LOWER.getDirectionToOther());
        assertEquals(DoubleBlockHalf.LOWER, DoubleBlockHalf.UPPER.getOtherHalf());
        assertEquals(DoubleBlockHalf.UPPER, DoubleBlockHalf.LOWER.getOtherHalf());
    }

    @Test
    public void doorHingeSideUsesJsonNames() {
        Property<DoorHingeSide> hinge = EnumProperty.create("hinge", DoorHingeSide.class,
                DoorHingeSide.LEFT, DoorHingeSide.RIGHT);
        assertEquals(Arrays.asList("left", "right"), hinge.getNames());
        assertEquals(DoorHingeSide.LEFT, hinge.getValueByName("left"));
        assertEquals(DoorHingeSide.RIGHT, hinge.getValueByName("right"));
    }

    @Test
    public void slabTypeUsesJsonNames() {
        Property<SlabType> type = EnumProperty.create("type", SlabType.class,
                SlabType.BOTTOM, SlabType.TOP, SlabType.DOUBLE);
        assertEquals(Arrays.asList("bottom", "top", "double"), type.getNames());
        assertEquals(SlabType.DOUBLE, type.getValueByName("double"));
    }

    @Test
    public void stairsShapeUsesJsonNames() {
        Property<StairsShape> shape = EnumProperty.create("shape", StairsShape.class,
                StairsShape.STRAIGHT, StairsShape.INNER_LEFT, StairsShape.INNER_RIGHT,
                StairsShape.OUTER_LEFT, StairsShape.OUTER_RIGHT);
        assertEquals(Arrays.asList("straight", "inner_left", "inner_right", "outer_left", "outer_right"),
                shape.getNames());
    }

    @Test
    public void comparatorModeUsesJsonNames() {
        Property<ComparatorMode> mode = EnumProperty.create("mode", ComparatorMode.class,
                ComparatorMode.COMPARE, ComparatorMode.SUBTRACT);
        assertEquals(Arrays.asList("compare", "subtract"), mode.getNames());
        assertEquals(ComparatorMode.SUBTRACT, mode.getValueByName("subtract"));
    }

    @Test
    public void lowerUpperMetadataMappingPreservesExistingBits() {
        EnumMetaProperty<DoubleBlockHalf> half = EnumMetaProperty.create("half", DoubleBlockHalf.class,
                Arrays.asList(DoubleBlockHalf.LOWER, DoubleBlockHalf.UPPER), 8, 3, false);
        assertEquals(DoubleBlockHalf.LOWER, half.decode(7));
        assertEquals(DoubleBlockHalf.UPPER, half.decode(15));
        assertEquals(15, half.getMeta(DoubleBlockHalf.UPPER, 7));
        assertEquals(7, half.getMeta(DoubleBlockHalf.LOWER, 15));
    }
}
