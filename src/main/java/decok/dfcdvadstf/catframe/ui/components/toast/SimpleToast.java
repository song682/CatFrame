package decok.dfcdvadstf.catframe.ui.components.toast;

import decok.dfcdvadstf.catframe.ui.GuiGraphicsExtractor;
import decok.dfcdvadstf.catframe.ui.Text;
import net.minecraft.client.gui.FontRenderer;

/**
 * <p>
 * Simple Toast — for single or double line notifications.
 * </p>
 */
public class SimpleToast extends BaseToast {

    private final long displayTime;
    private Text textTitle;
    private String title;
    private String description;

    public SimpleToast(String title) {
        this(title, null, DEFAULT_DISPLAY_TIME);
    }

    public SimpleToast(String title, long displayTime) {
        this(title, null, displayTime);
    }

    public SimpleToast(String title, String description) {
        this(title, description, DEFAULT_DISPLAY_TIME);
    }

    /** Minimum width when content is short */
    private static final int MIN_WIDTH = 80;

    /** Vertical padding (top + bottom) */
    private static final int VERTICAL_PADDING = 10;

    /** Horizontal padding (left + right) */
    private static final int HORIZONTAL_PADDING = 24;

    public SimpleToast(String title, String description, long displayTime) {
        this.title = title;
        this.description = description;
        this.displayTime = displayTime;
        relayout();
    }

    @Override
    protected void onLayoutChanged() {
        relayout();
    }

    /**
     * Recompute the adaptive size from the text extent plus the current icon slot, so an icon set
     * after construction (via {@link #setIconTexture} / {@link #setItemIcon}) still gets its own
     * space.
     */
    private void relayout() {
        if (title == null) {
            return;
        }
        int titleWidth = mc.fontRenderer.getStringWidth(title);
        int descWidth = description != null ? mc.fontRenderer.getStringWidth(description) : 0;
        int textWidth = Math.max(titleWidth, descWidth);

        // Adaptive sizing: shrink when content is short; the icon slot adds to the plain padding
        this.width = Math.max(MIN_WIDTH, textWidth + HORIZONTAL_PADDING + (getContentLeft() - CONTENT_INSET));

        if (description != null && !description.isEmpty()) {
            this.height = 10 + mc.fontRenderer.FONT_HEIGHT * 2 + 6;
        } else {
            this.height = VERTICAL_PADDING + mc.fontRenderer.FONT_HEIGHT;
        }
        if (hasIcon()) {
            this.height = Math.max(this.height, iconSize + ICON_PADDING * 2);
        }
    }

    @Override
    public void update(ToastManager manager, long fullyVisibleForMs) {
        wantedVisibility = fullyVisibleForMs < displayTime ?
            Visibility.SHOW : Visibility.HIDE;
    }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, FontRenderer fontRenderer, long fullyVisibleForMs) {
        int x = getContentLeft();
        boolean hasDesc = description != null && !description.isEmpty();

        if (hasDesc) {
            int titleY = (height - fontRenderer.FONT_HEIGHT * 2 - 4) / 2;
            graphics.text(fontRenderer, title, x, titleY, 0xFFFFFF, false);
            graphics.text(fontRenderer, description, x, titleY + fontRenderer.FONT_HEIGHT + 4, 0xAAAAAA, false);
        } else {
            int titleY = (height - fontRenderer.FONT_HEIGHT) / 2;
            graphics.text(fontRenderer, title, x, titleY, 0xFFFFFF, false);
        }
    }

    public static SimpleToast success(String message) {
        return new SimpleToast("\u00a7a\u2713 " + message);
    }

    public static SimpleToast warning(String message) {
        return new SimpleToast("\u00a7e\u26A0 " + message);
    }

    public static SimpleToast error(String message) {
        return new SimpleToast("\u00a7c\u2717 " + message);
    }

    public static SimpleToast info(String message) {
        return new SimpleToast("\u00a7b\u2139 " + message);
    }
}
