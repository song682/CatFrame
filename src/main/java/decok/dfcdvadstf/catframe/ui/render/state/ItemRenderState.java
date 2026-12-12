package decok.dfcdvadstf.catframe.ui.render.state;

import decok.dfcdvadstf.catframe.ui.navigation.ScreenArea;
import decok.dfcdvadstf.catframe.ui.navigation.ScreenRectangle;
import net.minecraft.item.ItemStack;

import javax.annotation.Nullable;

/**
 * GUI item state — 1.7.10 counterpart of 26.1.2 {@code GuiItemRenderState}.
 * <p>
 * Items are not batched directly: the renderer first draws every distinct item into the GUI item
 * atlas and then appends one ordinary blit state per item to the node it belongs to, which is what
 * makes items participate in batching and sorting like any other quad.
 * <p>
 * {@code oversized_in_gui} items keep their own path: their geometry must overflow the 16x16 slot
 * above everything drawn later in the frame, so they are routed to the picture-in-picture channel
 * instead of the atlas.
 */
public final class ItemRenderState implements ScreenArea {

    /** Standard GUI item slot edge length in pixels. */
    public static final int SLOT_SIZE = 16;

    private final ItemStack stack;
    private final GuiPose pose;
    private final int x;
    private final int y;
    private final ScreenRectangle bounds;

    @Nullable
    private final ScreenRectangle scissorArea;

    private final boolean oversized;

    /**
     * @param stack       item stack to draw
     * @param x           slot origin X in local GUI space
     * @param y           slot origin Y in local GUI space
     * @param pose        detached pose snapshot at collection time
     * @param scissorArea scissor region captured at collection time, or {@code null}
     * @param oversized   whether the item is declared {@code oversized_in_gui}
     */
    public ItemRenderState(ItemStack stack, int x, int y, GuiPose pose,
                           @Nullable ScreenRectangle scissorArea, boolean oversized) {
        if (stack == null) {
            throw new IllegalArgumentException("Item stack must not be null");
        }
        if (pose == null) {
            throw new IllegalArgumentException("Item pose must not be null");
        }
        this.stack = stack;
        this.pose = pose;
        this.x = x;
        this.y = y;
        this.scissorArea = scissorArea;
        this.oversized = oversized;
        this.bounds = new ScreenRectangle(x, y, SLOT_SIZE, SLOT_SIZE).transformAxisAligned(pose);
    }

    public ItemStack stack() {
        return stack;
    }

    public GuiPose pose() {
        return pose;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public boolean oversized() {
        return oversized;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }

    /** Scissor region captured at collection time, or {@code null} when the item is not clipped. */
    @Nullable
    public ScreenRectangle scissorArea() {
        return scissorArea;
    }
}
