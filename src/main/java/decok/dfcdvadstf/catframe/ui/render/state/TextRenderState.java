package decok.dfcdvadstf.catframe.ui.render.state;

import decok.dfcdvadstf.catframe.ui.navigation.ScreenRectangle;
import net.minecraft.client.gui.FontRenderer;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;

/**
 * Text state — the deferred counterpart of a vanilla {@code FontRenderer} call.
 * <p>
 * Text is <b>replayed</b> instead of batched: at flush time the captured pose is applied to the
 * modelview matrix and the string is handed to {@code FontRenderer}, which keeps formatting codes,
 * bold / italic / underline / strikethrough, the unicode font and bidi reordering exactly as they
 * behave today. A replayed state also acts as a batch break for the surrounding geometry.
 * <p>
 * This state is the seam for the high-version text system: replacing the replay with glyph states
 * only touches this class and the renderer, not the widget call sites.
 */
public final class TextRenderState extends GuiElementRenderState {

    private final FontRenderer font;
    private final String text;
    private final int x;
    private final int y;
    private final int color;
    private final boolean shadow;

    /**
     * @param font        font to draw with
     * @param text        string, formatting codes included
     * @param x           left position in local GUI space
     * @param y           top position in local GUI space
     * @param color       ARGB text colour
     * @param shadow      whether to draw the drop shadow pass
     * @param pose        detached pose snapshot at collection time
     * @param scissorArea scissor region, or {@code null}
     */
    public TextRenderState(FontRenderer font, String text, int x, int y, int color, boolean shadow,
                           GuiPose pose, @Nullable ScreenRectangle scissorArea) {
        super(boundsOf(font, text, x, y, pose), scissorArea, pose);
        if (font == null) {
            throw new IllegalArgumentException("Text font must not be null");
        }
        this.font = font;
        this.text = text == null ? "" : text;
        this.x = x;
        this.y = y;
        this.color = color;
        this.shadow = shadow;
    }

    private static ScreenRectangle boundsOf(FontRenderer font, String text, int x, int y, GuiPose pose) {
        int width = text == null ? 0 : font.getStringWidth(text);
        return new ScreenRectangle(x, y, width, font.FONT_HEIGHT).transformAxisAligned(pose);
    }

    @Override
    public GuiRenderPipeline pipeline() {
        return GuiRenderPipeline.TEXT;
    }

    @Nullable
    @Override
    public GuiTextureRef texture() {
        return null;
    }

    @Override
    public void buildVertices(GuiVertexSink sink) {
        // Replayed state — geometry is produced by FontRenderer inside replay().
    }

    @Override
    public boolean isReplayed() {
        return true;
    }

    @Override
    public void replay() {
        if (text.isEmpty()) {
            return;
        }
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            pose().applyToModelView();
            if (shadow) {
                font.drawStringWithShadow(text, x, y, color);
            } else {
                font.drawString(text, x, y, color);
            }
        } finally {
            GL11.glPopMatrix();
        }
    }

    public String text() {
        return text;
    }
}
