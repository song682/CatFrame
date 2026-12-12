package decok.dfcdvadstf.catframe.ui.render.state;

import decok.dfcdvadstf.catframe.ui.navigation.ScreenRectangle;

import javax.annotation.Nullable;

/**
 * Coloured rectangle state — 1.7.10 counterpart of 26.1.2 {@code ColoredRectangleRenderState}.
 * <p>
 * Covers both the solid fill and the vertical gradient ({@code color1} at the top edge,
 * {@code color2} at the bottom edge); a solid fill simply passes the same colour twice.
 */
public final class ColoredRectangleRenderState extends GuiElementRenderState {

    private final float x0;
    private final float y0;
    private final float x1;
    private final float y1;
    private final int color1;
    private final int color2;

    /**
     * @param x0         left edge in local GUI space
     * @param y0         top edge in local GUI space
     * @param x1         right edge in local GUI space
     * @param y1         bottom edge in local GUI space
     * @param color1     ARGB colour of the top edge
     * @param color2     ARGB colour of the bottom edge
     * @param pose       detached pose snapshot at collection time
     * @param scissorArea scissor region, or {@code null}
     */
    public ColoredRectangleRenderState(float x0, float y0, float x1, float y1,
                                       int color1, int color2,
                                       GuiPose pose,
                                       @Nullable ScreenRectangle scissorArea) {
        super(boundsOf(x0, y0, x1, y1, pose), scissorArea, pose);
        this.x0 = Math.min(x0, x1);
        this.y0 = Math.min(y0, y1);
        this.x1 = Math.max(x0, x1);
        this.y1 = Math.max(y0, y1);
        this.color1 = color1;
        this.color2 = color2;
    }

    private static ScreenRectangle boundsOf(float x0, float y0, float x1, float y1, GuiPose pose) {
        float left = Math.min(x0, x1);
        float top = Math.min(y0, y1);
        float right = Math.max(x0, x1);
        float bottom = Math.max(y0, y1);
        return new ScreenRectangle(Math.round(left), Math.round(top),
                Math.round(right - left), Math.round(bottom - top)).transformAxisAligned(pose);
    }

    @Override
    public GuiRenderPipeline pipeline() {
        return GuiRenderPipeline.SOLID;
    }

    @Nullable
    @Override
    public GuiTextureRef texture() {
        return null;
    }

    @Override
    public void buildVertices(GuiVertexSink sink) {
        GuiPose pose = pose();
        float r1 = ((color1 >> 16) & 0xFF) / 255.0F;
        float g1 = ((color1 >> 8) & 0xFF) / 255.0F;
        float b1 = (color1 & 0xFF) / 255.0F;
        float a1 = ((color1 >>> 24) & 0xFF) / 255.0F;
        float r2 = ((color2 >> 16) & 0xFF) / 255.0F;
        float g2 = ((color2 >> 8) & 0xFF) / 255.0F;
        float b2 = (color2 & 0xFF) / 255.0F;
        float a2 = ((color2 >>> 24) & 0xFF) / 255.0F;

        sink.vertex(pose.transformX(x0, y1), pose.transformY(x0, y1), 0.0F, 0.0F, r2, g2, b2, a2);
        sink.vertex(pose.transformX(x1, y1), pose.transformY(x1, y1), 0.0F, 0.0F, r2, g2, b2, a2);
        sink.vertex(pose.transformX(x1, y0), pose.transformY(x1, y0), 0.0F, 0.0F, r1, g1, b1, a1);
        sink.vertex(pose.transformX(x0, y0), pose.transformY(x0, y0), 0.0F, 0.0F, r1, g1, b1, a1);
    }
}
