package decok.dfcdvadstf.catframe.ui.render.item;

import net.minecraft.item.ItemStack;

/**
 * Draws a single GUI item into the current render target.
 * <p>
 * Implemented by the graphics context (the only place that knows how to drive the CatFrame item
 * model pipeline and the vanilla item renderer), and called by {@link GuiItemAtlas} once per
 * distinct item while the atlas render target is bound.
 * <p>
 * The caller has already set up the GUI item projection: drawing at the origin fills a 16x16 slot.
 */
public interface GuiItemSlotRenderer {

    /**
     * Draws {@code stack} at the origin of the current 16x16 slot.
     *
     * @param stack item to draw
     */
    void renderIntoSlot(ItemStack stack);
}
