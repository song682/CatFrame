package decok.dfcdvadstf.catframe.ui.components.toast;

import decok.dfcdvadstf.catframe.model.ModelRegistry;
import decok.dfcdvadstf.catframe.model.render.extension.special.SpecialRenderRegistry;
import decok.dfcdvadstf.catframe.ui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;

/**
 * <p>
 * Item-backed Toast icon — draws an {@link ItemStack} into the icon slot.
 * </p>
 */
public final class ItemToastIcon implements ToastIcon {

    /** Edge length the GUI item pipelines draw at; larger slots are integer scalings of it. */
    private static final int UNIT_SIZE = 16;

    private final ItemStack stack;

    public ItemToastIcon(ItemStack stack) {
        if (stack == null) {
            throw new NullPointerException("stack");
        }
        this.stack = stack;
    }

    /**
     * @return the item drawn by this icon
     */
    public ItemStack getStack() {
        return stack;
    }

    /**
     * Draws the item icon at the given slot origin.
     * <p>
     * Items handled by the CatFrame model pipeline go through
     * {@link GuiGraphicsExtractor#item(ItemStack, int, int)}, so an {@code oversized_in_gui} item
     * overflows the icon slot exactly like it does in a container slot. Everything else falls back
     * to the vanilla icon renderer — that pipeline is what draws non-CatFrame items everywhere else
     * in the GUI, and the toast must show them too.
     * </p>
     * <p>
     * Both pipelines draw at the fixed {@value #UNIT_SIZE}×{@value #UNIT_SIZE} GUI slot, so a
     * larger icon slot is realised with a modelview scale around the slot origin (the vanilla
     * renderer honours the caller's matrix, as the previous {@code glScalef}-based item toast did).
     * </p>
     */
    @Override
    public void render(GuiGraphicsExtractor graphics, int x, int y, int size) {
        if (size <= 0 || stack.getItem() == null) {
            return;
        }

        float scale = (float) size / UNIT_SIZE;
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, 0.0F);
            GL11.glScalef(scale, scale, 1.0F);

            if (ModelRegistry.hasItemModel(stack.getItem())
                    || SpecialRenderRegistry.getProvider(stack.getItem()) != null) {
                graphics.item(stack, 0, 0);
                return;
            }

            Minecraft mc = Minecraft.getMinecraft();
            RenderHelper.enableGUIStandardItemLighting();
            RenderItem.getInstance().renderItemAndEffectIntoGUI(
                    mc.fontRenderer, mc.getTextureManager(), stack, 0, 0);
            RenderHelper.disableStandardItemLighting();
        } finally {
            GL11.glPopMatrix();
        }
    }
}
