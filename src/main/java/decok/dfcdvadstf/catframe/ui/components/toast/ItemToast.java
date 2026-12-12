package decok.dfcdvadstf.catframe.ui.components.toast;

import decok.dfcdvadstf.catframe.ui.GuiGraphicsExtractor;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.item.ItemStack;

/**
 * <p>
 * Item Toast — displays Toast notifications with item icons.
 * </p>
 * <p>
 * Item drawing itself lives in the {@link BaseToast} icon slot
 * ({@link BaseToast#setItemIcon(ItemStack)}), so this class only fixes the item-sized layout:
 * a 2× icon plus a single-line title and description beside it.
 * </p>
 */
public class ItemToast extends BaseToast {

    /** Icon slot edge length — the item is drawn at 2× the vanilla 16 px icon */
    private static final int ICON_SIZE = 32;

    /** Toast width */
    private static final int TOAST_WIDTH = 180;

    /** Toast height */
    private static final int TOAST_HEIGHT = 48;

    private final String title;
    private final String description;
    private final long displayTime;

    public ItemToast(ItemStack itemStack, String title, String description) {
        this(itemStack, title, description, DEFAULT_DISPLAY_TIME);
    }

    public ItemToast(ItemStack itemStack, String title, String description, long displayTime) {
        this.title = title;
        this.description = description;
        this.displayTime = displayTime;
        setIconSize(ICON_SIZE);
        setItemIcon(itemStack);
        relayout();
    }

    @Override
    protected void onLayoutChanged() {
        relayout();
    }

    /**
     * Fixed size, but never smaller than the icon slot plus its padding.
     */
    private void relayout() {
        this.width = TOAST_WIDTH;
        this.height = Math.max(TOAST_HEIGHT, iconSize + ICON_PADDING * 2);
    }

    @Override
    public void update(ToastManager manager, long fullyVisibleForMs) {
        wantedVisibility = fullyVisibleForMs < displayTime ?
            Visibility.SHOW : Visibility.HIDE;
    }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, FontRenderer fontRenderer, long fullyVisibleForMs) {
        int textX = getContentLeft();

        // Title
        graphics.text(fontRenderer, title, textX, 10, 0xFFFFFF, false);

        // Description
        if (description != null) {
            graphics.text(fontRenderer, description, textX, 24, 0xAAAAAA, false);
        }
    }
}
