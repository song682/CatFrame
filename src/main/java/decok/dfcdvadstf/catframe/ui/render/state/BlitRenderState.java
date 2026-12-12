package decok.dfcdvadstf.catframe.ui.render.state;

import decok.dfcdvadstf.catframe.ui.navigation.ScreenRectangle;

import javax.annotation.Nullable;

/**
 * Textured quad state — 1.7.10 counterpart of 26.1.2 {@code BlitRenderState}.
 * <p>
 * Covers every textured 2D draw of the UI: plain blits, nine-slice / three-patch pieces, tiled
 * sprites (expanded into several quads at collection time) and item atlas quads.
 */
public final class BlitRenderState extends GuiElementRenderState {

    private final GuiTextureRef texture;
    private final float x0;
    private final float y0;
    private final float x1;
    private final float y1;
    private final float u0;
    private final float u1;
    private final float v0;
    private final float v1;
    private final int color;
    private final boolean premultipliedAlpha;

    /**
     * @param texture      texture to bind for this quad
     * @param x0           left edge in local GUI space
     * @param y0           top edge in local GUI space
     * @param x1           right edge in local GUI space
     * @param y1           bottom edge in local GUI space
     * @param u0           U at the left edge
     * @param u1           U at the right edge
     * @param v0           V at the top edge
     * @param v1           V at the bottom edge
     * @param color        ARGB tint
     * @param pose         detached pose snapshot at collection time
     * @param scissorArea  scissor region, or {@code null}
     */
    public BlitRenderState(GuiTextureRef texture,
                           float x0, float y0, float x1, float y1,
                           float u0, float u1, float v0, float v1,
                           int color,
                           GuiPose pose,
                           @Nullable ScreenRectangle scissorArea) {
        this(texture, x0, y0, x1, y1, u0, u1, v0, v1, color, pose, scissorArea, false);
    }

    /**
     * @param premultipliedAlpha {@code true} when the texture already carries premultiplied colour
     *                           (render targets such as the GUI item atlas)
     */
    public BlitRenderState(GuiTextureRef texture,
                           float x0, float y0, float x1, float y1,
                           float u0, float u1, float v0, float v1,
                           int color,
                           GuiPose pose,
                           @Nullable ScreenRectangle scissorArea,
                           boolean premultipliedAlpha) {
        super(boundsOf(x0, y0, x1, y1, pose), scissorArea, pose);
        if (texture == null) {
            throw new IllegalArgumentException("Blit texture must not be null");
        }
        this.texture = texture;
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.u0 = u0;
        this.u1 = u1;
        this.v0 = v0;
        this.v1 = v1;
        this.color = color;
        this.premultipliedAlpha = premultipliedAlpha;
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
        return premultipliedAlpha ? GuiRenderPipeline.TEXTURED_PREMULT : GuiRenderPipeline.TEXTURED;
    }

    @Override
    public GuiTextureRef texture() {
        return texture;
    }

    @Override
    public void buildVertices(GuiVertexSink sink) {
        GuiPose pose = pose();
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        float a = ((color >>> 24) & 0xFF) / 255.0F;

        sink.vertex(pose.transformX(x0, y1), pose.transformY(x0, y1), u0, v1, r, g, b, a);
        sink.vertex(pose.transformX(x1, y1), pose.transformY(x1, y1), u1, v1, r, g, b, a);
        sink.vertex(pose.transformX(x1, y0), pose.transformY(x1, y0), u1, v0, r, g, b, a);
        sink.vertex(pose.transformX(x0, y0), pose.transformY(x0, y0), u0, v0, r, g, b, a);
    }
}
