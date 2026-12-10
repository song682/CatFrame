package decok.dfcdvadstf.catframe.model.core.baking;

/**
 * Immutable blockstate transform passed to geometry baking.
 * <p>
 * CatFrame's 1.7.10 backend represents the high-version {@code ModelState} as three Euler angles
 * plus the blockstate UV-lock flag. The bake order is X, then Y, then Z.
 */
public final class ModelState {

    public static final ModelState IDENTITY = new ModelState(0.0F, 0.0F, 0.0F, false);

    private final float rotationX;
    private final float rotationY;
    private final float rotationZ;
    private final boolean uvlock;

    public ModelState(float rotationX, float rotationY, float rotationZ, boolean uvlock) {
        this.rotationX = rotationX;
        this.rotationY = rotationY;
        this.rotationZ = rotationZ;
        this.uvlock = uvlock;
    }

    public float rotationX() {
        return rotationX;
    }

    public float rotationY() {
        return rotationY;
    }

    public float rotationZ() {
        return rotationZ;
    }

    public boolean uvlock() {
        return uvlock;
    }

    public boolean hasRotation() {
        return rotationX != 0.0F || rotationY != 0.0F || rotationZ != 0.0F;
    }
}
