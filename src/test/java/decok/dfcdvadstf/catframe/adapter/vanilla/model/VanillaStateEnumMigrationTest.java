package decok.dfcdvadstf.catframe.adapter.vanilla.model;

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
    public void linearFacingMetaPropertiesUseDirection() {
        assertEquals(Direction.EAST, VanillaStateDefinitions.STAIR_FACING_META.decode(0));
        assertEquals(Direction.WEST, VanillaStateDefinitions.STAIR_FACING_META.decode(1));
        assertEquals(Direction.SOUTH, VanillaStateDefinitions.STAIR_FACING_META.decode(2));
        assertEquals(Direction.NORTH, VanillaStateDefinitions.STAIR_FACING_META.decode(3));

        assertEquals(Direction.NORTH, VanillaStateDefinitions.TRAPDOOR_FACING_META.decode(0));
        assertEquals(Direction.SOUTH, VanillaStateDefinitions.TRAPDOOR_FACING_META.decode(1));
        assertEquals(Direction.EAST, VanillaStateDefinitions.TRAPDOOR_FACING_META.decode(2));
        assertEquals(Direction.WEST, VanillaStateDefinitions.TRAPDOOR_FACING_META.decode(3));

        assertEquals(Direction.NORTH, VanillaStateDefinitions.ANVIL_FACING_META.decode(0));
        assertEquals(Direction.EAST, VanillaStateDefinitions.ANVIL_FACING_META.decode(1));
        assertEquals(Direction.SOUTH, VanillaStateDefinitions.ANVIL_FACING_META.decode(2));
        assertEquals(Direction.WEST, VanillaStateDefinitions.ANVIL_FACING_META.decode(3));

        assertEquals(Direction.NORTH, VanillaStateDefinitions.DIODE_FACING_META.decode(0));
        assertEquals(Direction.EAST, VanillaStateDefinitions.DIODE_FACING_META.decode(1));
        assertEquals(Direction.SOUTH, VanillaStateDefinitions.DIODE_FACING_META.decode(2));
        assertEquals(Direction.WEST, VanillaStateDefinitions.DIODE_FACING_META.decode(3));
    }

    @Test
    public void pistonFacingClampsInvalidRawValues() {
        assertEquals(Direction.DOWN, VanillaStateDefinitions.PISTON_FACING_META.decode(0));
        assertEquals(Direction.UP, VanillaStateDefinitions.PISTON_FACING_META.decode(1));
        assertEquals(Direction.NORTH, VanillaStateDefinitions.PISTON_FACING_META.decode(2));
        assertEquals(Direction.SOUTH, VanillaStateDefinitions.PISTON_FACING_META.decode(3));
        assertEquals(Direction.WEST, VanillaStateDefinitions.PISTON_FACING_META.decode(4));
        assertEquals(Direction.EAST, VanillaStateDefinitions.PISTON_FACING_META.decode(5));
        assertEquals(Direction.EAST, VanillaStateDefinitions.PISTON_FACING_META.decode(6));
        assertEquals(Direction.EAST, VanillaStateDefinitions.PISTON_FACING_META.decode(7));
    }

    @Test
    public void fenceGateAndPumpkinFacingUseDirection() {
        assertEquals(Direction.SOUTH, VanillaStateDefinitions.FENCE_GATE_FACING_META.decode(0));
        assertEquals(Direction.WEST, VanillaStateDefinitions.FENCE_GATE_FACING_META.decode(1));
        assertEquals(Direction.NORTH, VanillaStateDefinitions.FENCE_GATE_FACING_META.decode(2));
        assertEquals(Direction.EAST, VanillaStateDefinitions.FENCE_GATE_FACING_META.decode(3));

        assertEquals(Direction.SOUTH, VanillaStateDefinitions.PUMPKIN_FACING_META.decode(0));
        assertEquals(Direction.EAST, VanillaStateDefinitions.PUMPKIN_FACING_META.decode(1));
        assertEquals(Direction.NORTH, VanillaStateDefinitions.PUMPKIN_FACING_META.decode(2));
        assertEquals(Direction.WEST, VanillaStateDefinitions.PUMPKIN_FACING_META.decode(3));
    }

    @Test
    public void quartzAxisUsesDirectionAxis() {
        assertEquals(Direction.Axis.Y, VanillaStateDefinitions.QUARTZ_AXIS_META.decode(0));
        assertEquals(Direction.Axis.X, VanillaStateDefinitions.QUARTZ_AXIS_META.decode(3));
        assertEquals(Direction.Axis.Z, VanillaStateDefinitions.QUARTZ_AXIS_META.decode(4));
        assertEquals("x", VanillaStateDefinitions.QUARTZ_AXIS_META.getName(Direction.Axis.X));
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
