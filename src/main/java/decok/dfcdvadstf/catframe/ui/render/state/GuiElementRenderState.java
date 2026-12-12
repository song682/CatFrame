package decok.dfcdvadstf.catframe.ui.render.state;

import decok.dfcdvadstf.catframe.ui.navigation.ScreenArea;
import decok.dfcdvadstf.catframe.ui.navigation.ScreenRectangle;

import javax.annotation.Nullable;

/**
 * Base class of every batched / replayed GUI element state — 1.7.10 counterpart of 26.1.2
 * {@code GuiElementRenderState}.
 * <p>
 * An element state carries everything needed to draw it later: the transform captured at
 * collection time ({@link #pose()}), the pipeline (GL state set + sort key), the texture, the
 * scissor region and the screen bounds used for automatic layering.
 * <p>
 * Batched states implement {@link #buildVertices(GuiVertexSink)}; replayed states
 * ({@link #isReplayed()}) draw themselves with immediate GL inside {@link #replay()} and act as a
 * batch break for the surrounding geometry.
 */
public abstract class GuiElementRenderState implements ScreenArea {

    private final ScreenRectangle bounds;

    @Nullable
    private final ScreenRectangle scissorArea;

    private final GuiPose pose;

    /**
     * @param bounds      screen bounds, already transformed by {@code pose}
     * @param scissorArea scissor region in GUI space, or {@code null} for no clipping
     * @param pose        detached snapshot of the transform active at collection time
     */
    protected GuiElementRenderState(ScreenRectangle bounds,
                                    @Nullable ScreenRectangle scissorArea,
                                    GuiPose pose) {
        if (bounds == null) {
            throw new IllegalArgumentException("Element bounds must not be null");
        }
        if (pose == null) {
            throw new IllegalArgumentException("Element pose must not be null");
        }
        this.bounds = bounds;
        this.scissorArea = scissorArea;
        this.pose = pose;
    }

    /** Pipeline of this element — determines the GL state and the sort key. */
    public abstract GuiRenderPipeline pipeline();

    /** Texture of this element, or {@code null} for untextured geometry. */
    @Nullable
    public abstract GuiTextureRef texture();

    /** Emits this element's geometry into the batch sink. Not called for replayed states. */
    public abstract void buildVertices(GuiVertexSink sink);

    /** True when this state is drawn with immediate GL at flush time instead of being batched. */
    public boolean isReplayed() {
        return false;
    }

    /**
     * Immediate draw for replayed states; a no-op for batched states.
     * <p>Implementations must leave the GL state they touched as they found it, and may assume the
     * GUI camera is already set up by the renderer.
     */
    public void replay() {
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }

    @Nullable
    public ScreenRectangle scissorArea() {
        return scissorArea;
    }

    /** Detached pose snapshot captured at collection time. */
    public GuiPose pose() {
        return pose;
    }
}
