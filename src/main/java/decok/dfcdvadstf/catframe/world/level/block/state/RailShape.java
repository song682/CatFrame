package decok.dfcdvadstf.catframe.world.level.block.state;

import decok.dfcdvadstf.catframe.core.StringRepresentable;

/**
 * Rail shape vocabulary shared by regular, powered, detector, and activator rails.
 */
public enum RailShape implements StringRepresentable {
    NORTH_SOUTH("north_south"),
    EAST_WEST("east_west"),
    ASCENDING_EAST("ascending_east"),
    ASCENDING_WEST("ascending_west"),
    ASCENDING_NORTH("ascending_north"),
    ASCENDING_SOUTH("ascending_south"),
    SOUTH_EAST("south_east"),
    SOUTH_WEST("south_west"),
    NORTH_WEST("north_west"),
    NORTH_EAST("north_east");

    private final String name;

    RailShape(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    @Override
    public String toString() {
        return name;
    }

    public boolean isSlope() {
        return this == ASCENDING_NORTH || this == ASCENDING_EAST
                || this == ASCENDING_SOUTH || this == ASCENDING_WEST;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
