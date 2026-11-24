package decok.dfcdvadstf.catframe.ui.components.toast;

import decok.dfcdvadstf.catframe.ui.GuiGraphicsExtractor;
import decok.dfcdvadstf.catframe.ui.util.TextureStretching;
import net.minecraft.util.ResourceLocation;

/**
 * <p>
 * Texture-backed Toast icon — draws a whole texture (or a {@code catframe:gui} atlas sprite)
 * scaled into the icon slot.
 * </p>
 */
public final class TextureToastIcon implements ToastIcon {

    private final ResourceLocation texture;

    public TextureToastIcon(ResourceLocation texture) {
        if (texture == null) {
            throw new NullPointerException("texture");
        }
        this.texture = texture;
    }

    /**
     * @return the icon texture (a plain {@link ResourceLocation} or a {@code TextureLocation})
     */
    public ResourceLocation getTexture() {
        return texture;
    }

    /**
     * Draws the whole texture stretched over the slot. {@link TextureStretching} resolves the
     * atlas UVs itself, so an atlas re-stitch / resource-pack theme swap is picked up on the
     * next frame without touching the Toast.
     */
    @Override
    public void render(GuiGraphicsExtractor graphics, int x, int y, int size) {
        if (size <= 0) {
            return;
        }
        TextureStretching.drawStatic(texture, x, y, size, size, size, size);
    }
}
