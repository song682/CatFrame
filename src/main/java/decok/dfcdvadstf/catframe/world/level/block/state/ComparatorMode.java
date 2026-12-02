package decok.dfcdvadstf.catframe.world.level.block.state;

import decok.dfcdvadstf.catframe.core.StringRepresentable;

/**
 * Comparator mode vocabulary.
 */
public enum ComparatorMode implements StringRepresentable {
    COMPARE("compare"),
    SUBTRACT("subtract");

    private final String name;

    ComparatorMode(String name) {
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
