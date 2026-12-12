package decok.dfcdvadstf.catframe.ui.render.state;

import org.lwjgl.opengl.GL11;

/**
 * GUI render pipeline — 1.7.10 counterpart of 26.1.2 {@code RenderPipeline} for GUI draws.
 * <p>
 * A pipeline is the GL state set a batch of GUI elements needs (texture enable, blend function,
 * alpha/depth test) plus the sort key {@code GuiRenderer} uses to group elements into as few draw
 * calls as possible.
 * <p>
 * The whole frame render runs inside a {@code glPushAttrib} scope, so {@link #restore()} only has
 * to put GL back into the default GUI state; it does not need to undo the caller's state.
 */
public enum GuiRenderPipeline {

    /** Untextured geometry (solid / gradient rectangles). */
    SOLID(0),

    /** Textured geometry (blits, nine-slice / tiled sprites, item atlas quads). */
    TEXTURED(1),

    /** Replayed text — drawn through vanilla {@code FontRenderer}, never batched into the vertex buffer. */
    TEXT(2),

    /** Replayed picture-in-picture content — drawn by its own renderer inside an isolated 3D viewport. */
    PIP(3);

    private final int sortKey;

    GuiRenderPipeline(int sortKey) {
        this.sortKey = sortKey;
    }

    /** Stable ordering key used by the element sort comparator. */
    public int sortKey() {
        return sortKey;
    }

    /** True when states of this pipeline are replayed with immediate GL instead of being batched. */
    public boolean isReplayed() {
        return this == TEXT || this == PIP;
    }

    /**
     * Applies this pipeline's GL state. Only called for batched segments; replayed pipelines
     * ({@link #TEXT}, {@link #PIP}) manage their own state and must not be applied here.
     */
    public void apply() {
        if (this == SOLID) {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
        } else {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
        }
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDepthMask(true);
    }

    /** Puts GL back into the default GUI state after the last segment has been drawn. */
    public void restore() {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDepthMask(true);
    }
}
