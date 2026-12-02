package decok.dfcdvadstf.catframe.world.level.block.state;

import decok.dfcdvadstf.catframe.core.StringRepresentable;

/**
 * Half-block position vocabulary used by blockstate properties such as stairs and trapdoors.
 *
 * <p>Each constant's serialized name matches the blockstate variant-key value exactly.
 */
public enum Half implements StringRepresentable {
    TOP("top"),
    BOTTOM("bottom");

    private final String name;

    Half(String name) {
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
