package decok.dfcdvadstf.catframe.adapter.vanilla.model;

import decok.dfcdvadstf.catframe.world.level.block.state.ComparatorMode;
import decok.dfcdvadstf.catframe.world.level.block.state.DoorHingeSide;
import decok.dfcdvadstf.catframe.world.level.block.state.DoubleBlockHalf;
import decok.dfcdvadstf.catframe.world.level.block.state.SlabType;
import decok.dfcdvadstf.catframe.world.level.block.state.StairsShape;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;

/**
 * Guards the vanilla state definitions that were migrated from string to enum value domains.
 */
public class VanillaStateEnumMigrationTest {

    @Test
    public void lowerUpperStatePropertyUsesDoubleBlockHalf() {
        assertEquals(Arrays.asList("lower", "upper"),
                VanillaStateDefinitions.HALF_LOWER_UPPER_B3.getNames());
        assertEquals(DoubleBlockHalf.LOWER, VanillaStateDefinitions.HALF_LOWER_UPPER_B3.decode(0));
        assertEquals(DoubleBlockHalf.UPPER, VanillaStateDefinitions.HALF_LOWER_UPPER_B3.decode(8));
    }

    @Test
    public void slabStatePropertyUsesSlabTypeWithoutChangingMetaLayout() {
        assertEquals(Arrays.asList("bottom", "top"), VanillaStateDefinitions.SLAB_HALF_B3.getNames());
        assertEquals(SlabType.BOTTOM, VanillaStateDefinitions.SLAB_HALF_B3.decode(0));
        assertEquals(SlabType.TOP, VanillaStateDefinitions.SLAB_HALF_B3.decode(8));
        assertEquals(11, VanillaStateDefinitions.SLAB_HALF_B3.getMeta(SlabType.TOP, 3));
        assertEquals(3, VanillaStateDefinitions.SLAB_HALF_B3.getMeta(SlabType.BOTTOM, 11));
    }

    @Test
    public void comparatorModeMetaUsesEnum() {
        assertEquals(ComparatorMode.COMPARE, VanillaStateDefinitions.COMPARATOR_MODE_META.decode(0));
        assertEquals(ComparatorMode.SUBTRACT, VanillaStateDefinitions.COMPARATOR_MODE_META.decode(4));
    }

    @Test
    public void stairShapeAndDoorHingeUseEnumProperties() {
        assertEquals(Arrays.asList("straight", "inner_left", "inner_right", "outer_left", "outer_right"),
                VanillaStateDefinitions.STAIR_SHAPE.getNames());
        assertEquals(StairsShape.OUTER_RIGHT,
                VanillaStateDefinitions.STAIR_SHAPE.getValueByName("outer_right"));
        assertEquals(Arrays.asList("left", "right"), VanillaStateDefinitions.DOOR_HINGE.getNames());
        assertEquals(DoorHingeSide.RIGHT, VanillaStateDefinitions.DOOR_HINGE.getValueByName("right"));
    }
}
