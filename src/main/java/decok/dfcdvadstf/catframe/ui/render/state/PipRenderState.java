package decok.dfcdvadstf.catframe.ui.render.state;

import decok.dfcdvadstf.catframe.ui.navigation.ScreenRectangle;
import decok.dfcdvadstf.catframe.ui.render.pip.PictureInPictureRenderState;
import decok.dfcdvadstf.catframe.ui.render.pip.PictureInPictureRenderer;

import javax.annotation.Nullable;

/**
 * Element wrapper around a picture-in-picture state — lets PiP content take part in the sorted
 * element list of its node, exactly like 26.1.2 appends the PiP result to the current layer.
 * <p>
 * The wrapper is a <b>replayed</b> state: it breaks the current batch and hands the PiP state to
 * its renderer, which draws inside its own isolated 3D viewport.
 */
public final class PipRenderState extends GuiElementRenderState {

    private final PictureInPictureRenderState pipState;

    @Nullable
    private final PictureInPictureRenderer<?> renderer;

    /**
     * @param pipState PiP state to draw
     * @param renderer renderer registered for the state's runtime type, or {@code null} when none
     */
    public PipRenderState(PictureInPictureRenderState pipState, @Nullable PictureInPictureRenderer<?> renderer) {
        super(boundsOf(pipState), pipState == null ? null : pipState.scissorArea(), new GuiPose());
        this.pipState = pipState;
        this.renderer = renderer;
    }

    private static ScreenRectangle boundsOf(PictureInPictureRenderState state) {
        if (state == null) {
            throw new IllegalArgumentException("PiP state must not be null");
        }
        return state.bounds();
    }

    @Override
    public GuiRenderPipeline pipeline() {
        return GuiRenderPipeline.PIP;
    }

    @Nullable
    @Override
    public GuiTextureRef texture() {
        return null;
    }

    @Override
    public void buildVertices(GuiVertexSink sink) {
        // Replayed state — geometry is produced by the PiP renderer inside replay().
    }

    @Override
    public boolean isReplayed() {
        return true;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void replay() {
        if (renderer == null) {
            return;
        }
        ((PictureInPictureRenderer<PictureInPictureRenderState>) renderer).prepare(pipState);
    }

    public PictureInPictureRenderState pipState() {
        return pipState;
    }

    @Nullable
    public ScreenRectangle scissor() {
        return pipState.scissorArea();
    }
}
