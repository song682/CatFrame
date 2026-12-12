package decok.dfcdvadstf.catframe.ui.navigation;

import decok.dfcdvadstf.catframe.ui.layouts.ILayout;
import decok.dfcdvadstf.catframe.ui.render.state.GuiPose;

import javax.annotation.Nullable;

/**
 * <p>
 * Screen rectangle — describes the position and size of a widget on screen.<br>
 * Counterpart of higher Minecraft versions' {@code ScreenRectangle}, used by screen layouts.
 * </p>
 */
public final class ScreenRectangle {

    private static final ScreenRectangle EMPTY = new ScreenRectangle(0, 0, 0, 0);

    public final int x;
    public final int y;
    public final int width;
    public final int height;

    public ScreenRectangle(final int x, final int y, final int width, final int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public static ScreenRectangle empty() {
        return EMPTY;
    }

    /**
     * Creates a ScreenRectangle from an ILayout's current bounds.\
     */
    public static ScreenRectangle of(final ILayout layout) {
        return new ScreenRectangle(layout.getX(), layout.getY(), layout.getWidth(), layout.getHeight());
    }

    public int left() {
        return this.x;
    }

    public int top() {
        return this.y;
    }

    public int right() {
        return this.x + this.width;
    }

    public int bottom() {
        return this.y + this.height;
    }

    /**
     * Determine whether two of rectangle has some overlapping regions.
     * <p>Align with modern {@code ScreenRectangle.intersects()}，
     * for {@code GuiRenderState.Node} 's Automatic Layering Judgment.</p>
     */
    public boolean intersects(final ScreenRectangle other) {
        return this.x < other.x + other.width
                && this.x + this.width > other.x
                && this.y < other.y + other.height
                && this.y + this.height > other.y;
    }

    /**
     * Check if this rectangle completely contains another rectangle.
     * <p>Align with modern {@code ScreenRectangle.encompasses()},
     *  used by {@code GuiRenderState} to check if a new element belongs to the current node's sub-hierarchy.</p>
     */
    public boolean encompasses(final ScreenRectangle other) {
        return other.x >= this.x
                && other.y >= this.y
                && other.x + other.width <= this.x + this.width
                && other.y + other.height <= this.y + this.height;
    }

    @Nullable
    public ScreenRectangle intersection(final ScreenRectangle other) {
        int left = Math.max(this.left(), other.left());
        int top = Math.max(this.top(), other.top());
        int right = Math.min(this.right(), other.right());
        int bottom = Math.min(this.bottom(), other.bottom());
        return left < right && top < bottom ? new ScreenRectangle(left, top, right - left, bottom - top) : null;
    }

    public boolean containsPoint(final int x, final int y) {
        return x >= this.left() && x < this.right() && y >= this.top() && y < this.bottom();
    }

    /**
     * Transforms this rectangle by a 2D pose and returns the axis-aligned bounds of the result.
     * <p>
     * Counterpart of 26.1.2 {@code ScreenRectangle.transformAxisAligned(Matrix3x2fc)}; deferred GUI
     * states use it so that auto-layering bounds and scissor regions follow the pose that was
     * active when the state was recorded.
     * </p>
     *
     * @param pose pose to apply; an identity pose returns this rectangle unchanged
     * @return the axis-aligned bounds of the transformed rectangle
     */
    public ScreenRectangle transformAxisAligned(final GuiPose pose) {
        if (pose == null || pose.isIdentity()) {
            return this;
        }
        final float right = this.x + this.width;
        final float bottom = this.y + this.height;

        final float x0 = pose.transformX(this.x, this.y);
        final float y0 = pose.transformY(this.x, this.y);
        final float x1 = pose.transformX(right, this.y);
        final float y1 = pose.transformY(right, this.y);
        final float x2 = pose.transformX(right, bottom);
        final float y2 = pose.transformY(right, bottom);
        final float x3 = pose.transformX(this.x, bottom);
        final float y3 = pose.transformY(this.x, bottom);

        final int left = Math.round(Math.min(Math.min(x0, x1), Math.min(x2, x3)));
        final int top = Math.round(Math.min(Math.min(y0, y1), Math.min(y2, y3)));
        final int maxX = Math.round(Math.max(Math.max(x0, x1), Math.max(x2, x3)));
        final int maxY = Math.round(Math.max(Math.max(y0, y1), Math.max(y2, y3)));
        return new ScreenRectangle(left, top, maxX - left, maxY - top);
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) return true;
        if (!(o instanceof ScreenRectangle)) return false;
        ScreenRectangle that = (ScreenRectangle) o;
        return this.x == that.x && this.y == that.y && this.width == that.width && this.height == that.height;
    }

    @Override
    public int hashCode() {
        int result = x;
        result = 31 * result + y;
        result = 31 * result + width;
        result = 31 * result + height;
        return result;
    }

    @Override
    public String toString() {
        return "ScreenRectangle{x=" + x + ", y=" + y + ", w=" + width + ", h=" + height + "}";
    }
}
