package decok.dfcdvadstf.catframe.ui.components.toast;

import decok.dfcdvadstf.catframe.ui.GuiGraphicsExtractor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import javax.annotation.Nullable;

/**
 * <p>
 * Toast icon — the content of the icon slot that {@link BaseToast} reserves on the left of
 * every Toast.
 * </p>
 *
 * <p>
 * The slot (position, size, and the layout space it takes away from the text) is owned by
 * {@link BaseToast}; this interface only knows how to paint one icon into a square of the
 * requested pixel size. That keeps a Toast able to carry a texture sprite, an item stack, or
 * any custom icon without the base class caring which one it is.
 * </p>
 */
public interface ToastIcon {

    /** Default icon slot edge length (GUI pixels). */
    int DEFAULT_SIZE = 16;

    /**
     * Draw the icon into its slot.
     *
     * @param graphics graphics context of the current Toast frame
     * @param x        slot X (GUI pixels)
     * @param y        slot Y (GUI pixels)
     * @param size     slot edge length (GUI pixels)
     */
    void render(GuiGraphicsExtractor graphics, int x, int y, int size);

    /**
     * Icon backed by a texture / atlas sprite.
     *
     * @param texture icon texture, or null for no icon
     * @return the icon, or null when {@code texture} is null
     */
    @Nullable
    static ToastIcon of(@Nullable ResourceLocation texture) {
        return texture == null ? null : new TextureToastIcon(texture);
    }

    /**
     * Icon backed by an item stack.
     *
     * @param stack icon item, or null for no icon
     * @return the icon, or null when {@code stack} is null
     */
    @Nullable
    static ToastIcon of(@Nullable ItemStack stack) {
        return stack == null ? null : new ItemToastIcon(stack);
    }
}
