package decok.dfcdvadstf.catframe.world.level.block.state;

import decok.dfcdvadstf.catframe.core.Direction;
import decok.dfcdvadstf.catframe.core.StringRepresentable;

/**
 * Lower/upper half vocabulary for two-block-tall blocks such as doors and double plants.
 */
public enum DoubleBlockHalf implements StringRepresentable {
    UPPER(Direction.DOWN),
    LOWER(Direction.UP);

    private final Direction directionToOther;

    DoubleBlockHalf(Direction directionToOther) {
        this.directionToOther = directionToOther;
    }

    public Direction getDirectionToOther() {
        return directionToOther;
    }

    @Override
    public String toString() {
        return getSerializedName();
    }

    @Override
    public String getSerializedName() {
        return this == UPPER ? "upper" : "lower";
    }

    public DoubleBlockHalf getOtherHalf() {
        return this == UPPER ? LOWER : UPPER;
    }
}
