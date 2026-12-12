package decok.dfcdvadstf.catframe.ui.components;

import decok.dfcdvadstf.catframe.ui.GuiDrawing;
import decok.dfcdvadstf.catframe.ui.GuiGraphicsExtractor;
import decok.dfcdvadstf.catframe.ui.LoadingDotsText;
import decok.dfcdvadstf.catframe.ui.Text;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.opengl.GL11;

/**
 * <p>
 * Waiting panel component — displays a small panel in the screen centre with a loading
 * animation and text message. Blocks all mouse and keyboard input.
 * </p>
 *
 * <h3>Usage</h3>
 * <pre>{@code
 * WaitingPanel waiting = new WaitingPanel(Text.literal("Loading..."));
 * // In drawScreen:
 * waiting.extractRenderState(GuiGraphicsExtractor.getInstance(), mouseX, mouseY, partialTicks);
 * // In mouseClicked / keyTyped: do nothing (panel blocks input)
 * }</pre>
 */
public class WaitingPanel extends AbstractWidget {

    /** Panel dimensions */
    private static final int PANEL_WIDTH = 140;
    private static final int PANEL_HEIGHT = 50;

    /** Colours */
    private static final int OVERLAY_COLOR = 0x80000000;   // semi-transparent black overlay
    private static final int PANEL_BG_COLOR = 0xCC000000;   // panel background
    private static final int PANEL_BORDER_COLOR = 0xFF555555;
    private static final int TEXT_COLOR = 0xFF888888;       // gray text

    /** The message displayed */
    private Text message;

    /**
     * Create a waiting panel with the given message.
     *
     * @param message the message to display
     */
    public WaitingPanel(Text message) {
        this.message = message;
        this.width = PANEL_WIDTH;
        this.height = PANEL_HEIGHT;
    }

    public WaitingPanel(String message) {
        this(Text.literal(message));
    }

    // ──── Message ────

    public Text getMessage() {
        return message;
    }

    public void setMessage(Text message) {
        this.message = message;
    }

    // ──── Rendering ────

    /**
     * Draws the full-screen overlay and centred panel — the visibility check is
     * already handled by {@link #extractRenderState}.
     */
    @Override
    protected void renderWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        ScaledResolution sr = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int screenWidth = sr.getScaledWidth();
        int screenHeight = sr.getScaledHeight();

        // 1. Full-screen semi-transparent overlay
        graphics.fill(0, 0, screenWidth, screenHeight, OVERLAY_COLOR);

        // 2. Calculate panel position (centred)
        int panelX = (screenWidth - PANEL_WIDTH) / 2;
        int panelY = (screenHeight - PANEL_HEIGHT) / 2;

        // 3. Panel background and border
        graphics.fill(panelX, panelY, panelX + PANEL_WIDTH, panelY + PANEL_HEIGHT, PANEL_BG_COLOR);
        graphics.fill(panelX, panelY, panelX + PANEL_WIDTH, panelY + 1, PANEL_BORDER_COLOR);
        graphics.fill(panelX, panelY + PANEL_HEIGHT - 1, panelX + PANEL_WIDTH, panelY + PANEL_HEIGHT, PANEL_BORDER_COLOR);
        graphics.fill(panelX, panelY, panelX + 1, panelY + PANEL_HEIGHT, PANEL_BORDER_COLOR);
        graphics.fill(panelX + PANEL_WIDTH - 1, panelY, panelX + PANEL_WIDTH, panelY + PANEL_HEIGHT, PANEL_BORDER_COLOR);

        // 4. Text
        FontRenderer font = mc.fontRenderer;
        String msgStr = message != null ? message.getString() : "";
        String dotsText = LoadingDotsText.get(System.currentTimeMillis());
        String fullText = msgStr + " " + dotsText;

        int textWidth = font.getStringWidth(fullText);
        int textX = panelX + (PANEL_WIDTH - textWidth) / 2;
        int textY = panelY + (PANEL_HEIGHT - font.FONT_HEIGHT) / 2;

        graphics.text(font, fullText, textX, textY, TEXT_COLOR, true);
    }

    // ──── Input blocking ────

    /**
     * Always blocks mouse clicks.
     */
    @Override
    public void onMouseClicked(int mouseX, int mouseY, int mouseButton) {
        // Block all input
    }

    /**
     * Always blocks key input.
     */
    @Override
    public void onKeyTyped(char typedChar, int keyCode) {
        // Block all input
    }

    /**
     * Always blocks scroll.
     */
    @Override
    public void mouseScrolled(int delta) {
        // Block all input
    }

    /**
     * Always returns true — covers the full screen.
     */
    @Override
    public boolean isMouseOver(int mouseX, int mouseY) {
        return true;
    }
}
