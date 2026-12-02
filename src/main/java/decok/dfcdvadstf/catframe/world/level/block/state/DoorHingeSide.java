package decok.dfcdvadstf.catframe.world.level.block.state;

import decok.dfcdvadstf.catframe.core.StringRepresentable;

/**
 * Door hinge side vocabulary.
 */
public enum DoorHingeSide implements StringRepresentable {
    LEFT,
    RIGHT;

    @Override
    public String toString() {
        return getSerializedName();
    }

    @Override
    public String getSerializedName() {
        return this == LEFT ? "left" : "right";
    }
}
