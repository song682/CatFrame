package decok.dfcdvadstf.catframe.world.level.block.state;

import decok.dfcdvadstf.catframe.core.StringRepresentable;

/**
 * Stair corner shape vocabulary.
 */
public enum StairsShape implements StringRepresentable {
    STRAIGHT("straight"),
    INNER_LEFT("inner_left"),
    INNER_RIGHT("inner_right"),
    OUTER_LEFT("outer_left"),
    OUTER_RIGHT("outer_right");

    private final String name;

    StairsShape(String name) {
        this.name = name;
    }

    @Override
    public String toString() {
        return name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
