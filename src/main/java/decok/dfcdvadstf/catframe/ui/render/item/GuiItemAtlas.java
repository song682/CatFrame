package decok.dfcdvadstf.catframe.ui.render.item;

import decok.dfcdvadstf.catframe.ui.render.state.ItemRenderState;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GUI item atlas — 1.7.10 counterpart of 26.1.2 {@code GuiItemAtlas}.
 * <p>
 * Every distinct item of the frame is drawn <b>once</b> into a slot of an offscreen render target,
 * and each recorded item state is then replaced by an ordinary blit of that slot. Items therefore
 * stop being per-item 3D draws and join the normal 2D batching and sorting.
 * <p>
 * The target has a depth attachment because the enchantment glint pass relies on
 * {@code GL_EQUAL} depth testing against the model fragments written during the same slot render.
 * Slots are rendered with separate alpha blending into a transparent target, so the resulting
 * texture carries premultiplied colour and must be blitted with the premultiplied pipeline.
 * <p>
 * When the context cannot provide framebuffer objects, {@link #isSupported()} is {@code false} and
 * the graphics context keeps recording replayed item states instead.
 */
public final class GuiItemAtlas implements AutoCloseable {

    /** Slot edge length in GUI units — a standard inventory slot. */
    private static final int SLOT_UNITS = 16;

    @Nullable
    private Framebuffer framebuffer;

    private int slotSize;
    private int slotsPerRow;
    private int textureSize;

    /**
     * Item identity used for de-duplication.
     * <p>
     * Damage and the tag compound participate because the CatFrame item decision tree can resolve a
     * different model for the same item depending on them. The tag is compared by reference, which
     * can only split identical stacks into two slots — never merge two different models.
     */
    private static final class ItemKey {

        private final Item item;
        private final int damage;
        @Nullable
        private final Object tag;

        private ItemKey(Item item, int damage, @Nullable Object tag) {
            this.item = item;
            this.damage = damage;
            this.tag = tag;
        }

        static ItemKey of(ItemStack stack) {
            return new ItemKey(stack.getItem(), stack.getItemDamage(), stack.getTagCompound());
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ItemKey)) return false;
            ItemKey other = (ItemKey) o;
            return damage == other.damage && item == other.item && tag == other.tag;
        }

        @Override
        public int hashCode() {
            int result = System.identityHashCode(item);
            result = 31 * result + damage;
            return 31 * result + System.identityHashCode(tag);
        }
    }

    /** True when the current context can provide framebuffer objects for the atlas target. */
    public static boolean isSupported() {
        return net.minecraft.client.renderer.OpenGlHelper.isFramebufferEnabled();
    }

    /** GL texture of the atlas, or {@code 0} when no target has been allocated yet. */
    public int textureId() {
        return framebuffer != null ? framebuffer.framebufferTexture : 0;
    }

    /**
     * Renders every distinct item of {@code states} into the atlas.
     *
     * @param states   item states collected this frame
     * @param renderer draws one item into the current 16x16 slot
     * @param guiScale current GUI scale factor
     * @return UV rectangle per state, as {@code {u0, v0, u1, v1}}; states missing from the map must
     *         be skipped by the caller
     */
    public Map<ItemRenderState, float[]> render(List<ItemRenderState> states,
                                                GuiItemSlotRenderer renderer,
                                                int guiScale) {
        Map<ItemRenderState, float[]> result = new HashMap<>();
        if (states.isEmpty() || !isSupported()) {
            return result;
        }

        Map<ItemKey, ItemStack> distinct = new LinkedHashMap<>();
        for (ItemRenderState state : states) {
            ItemKey key = ItemKey.of(state.stack());
            if (!distinct.containsKey(key)) {
                distinct.put(key, state.stack());
            }
        }

        ensureTarget(guiScale, distinct.size());
        Framebuffer target = this.framebuffer;
        if (target == null) {
            return result;
        }

        target.bindFramebuffer(false);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_VIEWPORT_BIT | GL11.GL_SCISSOR_BIT | GL11.GL_CURRENT_BIT);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            target.setFramebufferColor(0.0F, 0.0F, 0.0F, 0.0F);
            target.framebufferClear();
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            // Separate alpha blending keeps the destination alpha correct while the colour stays
            // premultiplied — required for the premultiplied blit used when the atlas is sampled.
            GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);

            // Slot projection: the item projection (inventoryPreTransform) maps the model to a
            // 16x16 GUI slot, so an ortho box of 16 units fills exactly one viewport slot.
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glLoadIdentity();
            GL11.glOrtho(0.0D, SLOT_UNITS, SLOT_UNITS, 0.0D, 1000.0D, 3000.0D);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glLoadIdentity();
            GL11.glTranslatef(0.0F, 0.0F, -2000.0F);

            Map<ItemKey, float[]> uvByKey = new HashMap<>();
            int slot = 0;
            for (Map.Entry<ItemKey, ItemStack> entry : distinct.entrySet()) {
                int column = slot % slotsPerRow;
                int row = slot / slotsPerRow;
                GL11.glViewport(column * slotSize, row * slotSize, slotSize, slotSize);
                renderer.renderIntoSlot(entry.getValue());
                uvByKey.put(entry.getKey(), uvOf(column, row));
                slot++;
            }

            for (ItemRenderState state : states) {
                float[] uv = uvByKey.get(ItemKey.of(state.stack()));
                if (uv != null) {
                    result.put(state, uv);
                }
            }
        } finally {
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
            target.unbindFramebuffer();
        }
        return result;
    }

    private float[] uvOf(int column, int row) {
        float step = (float) slotSize / (float) textureSize;
        float u0 = column * step;
        float v1 = 1.0F - row * step;
        return new float[] { u0, v1 - step, u0 + step, v1 };
    }

    private void ensureTarget(int guiScale, int slots) {
        int requiredSlotSize = SLOT_UNITS * Math.max(1, guiScale);
        int requiredRows = Math.max(1, (int) Math.ceil(Math.sqrt(slots)));
        if (framebuffer != null && slotSize == requiredSlotSize && slotsPerRow >= requiredRows) {
            return;
        }
        close();
        this.slotSize = requiredSlotSize;
        this.slotsPerRow = nextPowerOfTwo(requiredRows);
        this.textureSize = slotsPerRow * slotSize;
        Framebuffer target = new Framebuffer(textureSize, textureSize, true);
        target.setFramebufferFilter(GL11.GL_NEAREST);
        this.framebuffer = target;
    }

    private static int nextPowerOfTwo(int value) {
        int result = 1;
        while (result < value) {
            result <<= 1;
        }
        return result;
    }

    @Override
    public void close() {
        if (framebuffer != null) {
            framebuffer.deleteFramebuffer();
            framebuffer = null;
        }
        slotSize = 0;
        slotsPerRow = 0;
        textureSize = 0;
    }
}
