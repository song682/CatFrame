package decok.dfcdvadstf.catframe.adapter.vanilla.model;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import decok.dfcdvadstf.catframe.model.ModelRegistry;
import decok.dfcdvadstf.catframe.model.RenderDispatcher;
import decok.dfcdvadstf.catframe.model.render.api.RenderPhase;
import decok.dfcdvadstf.catframe.model.render.pipeline.RenderCommandBuffers;
import decok.dfcdvadstf.catframe.model.state.item.ItemStateModel;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.RenderItemInFrameEvent;

import javax.vecmath.Matrix4d;
import javax.vecmath.Vector3d;

public class RenderItemInFrameHandler {

    /**
     * Item-frame render event — when an item is rendered inside an item frame,
     * if the item has a registered CatFrame model the vanilla render is canceled and
     * {@link renderItemInFrame} takes over the CatFrame pipeline,
     * so that the {@code display.fixed} transform takes effect.
     * <p>
     * Map items (filled_map) are special-cased by vanilla and do not go through CatFrame.
     */
    @SubscribeEvent
    public void onRenderItemInFrame(RenderItemInFrameEvent event) {
        if (event.entityItemFrame == null) return;
        ItemStack stack = event.entityItemFrame.getDisplayedItem();
        if (stack == null || stack.getItem() == null) return;

        // Maps are handled by the vanilla MapRenderer, not intercepted
        if (stack.getItem() == Items.filled_map) return;

        // Only intercept items with a registered CatFrame model
        if (!ModelRegistry.hasItemModel(stack.getItem())) return;

        event.setCanceled(true);
        renderItemInFrame(stack);
    }

    /**
     * Render item in Item Frame.
     * <p>
     * Called by {@code RenderItemInFrameEvent} handler,
     * uses {@link RenderPhase#ITEM_FIXED} phase,
     * corresponds to JSON model's {@code display.fixed} transform.
     * <p>
     * GL context already set up by {@code RenderItemFrame.func_82402_b}
     * with frame facing rotation and item rotation, this method only draws the model.
     * <p>
     * Aligned with modern {@code ItemFrameRenderer.submit()}:
     * renderer-side extra {@code scale(0.5)}, combined with display.fixed's scale(0.5)
     * gives net scale 0.25, close to vanilla 1.7.10 RenderItem.renderInFrame path's
     * scale(1.25)×scale(0.25)=0.3125.
     *
     * @param stack item stack in frame
     */
    static void renderItemInFrame(ItemStack stack) {
        if (stack == null) return;
        Item item = stack.getItem();
        if (item == null) return;

        // --- Renderer-side pre-transform, aligned with modern ItemFrameRenderer.submit() + 1.7.10 RenderItem.doRender renderInFrame offset ---
        // Vanilla RenderItem.doRender when renderInFrame=true:
        //   T(0, 0.05, 0) × RY(-90) × S(1.25) × S(0.25) × T(-0.5)
        // CatFrame display.fixed: S(0.5) × T(-0.5)
        // Delta: T(0, 0.05, 0) × S(0.5) [ignore RY(-90), func_82402_b handles facing]
        Matrix4d framePreTransform = new Matrix4d();
        framePreTransform.setIdentity();

        // (1) T(0, 0.05, 0) — vanilla renderInFrame Y-axis offset
        Matrix4d t = new Matrix4d();
        t.setIdentity();
        t.setTranslation(new Vector3d(0, 0.15, 0));
        framePreTransform.mul(t);

        // (2) S(0.5) — renderer-side scale
        Matrix4d s = new Matrix4d();
        s.setIdentity();
        s.m00 = 0.5; s.m11 = 0.5; s.m22 = 0.5;
        framePreTransform.mul(s);

        // --- Query registered item model (block items without items/{name}.json fall back to builtin/missing) ---
        ItemStateModel itemModel = ModelRegistry.getRegisteredItemModel(item);
        if (itemModel != null) {
            RenderCommandBuffers.beginScope();
            try {
                itemModel.render(stack, RenderPhase.ITEM_FIXED, framePreTransform);
            } finally {
                RenderCommandBuffers.endScope();
            }
        }
    }
}
