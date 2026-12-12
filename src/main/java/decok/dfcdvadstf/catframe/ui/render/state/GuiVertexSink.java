package decok.dfcdvadstf.catframe.ui.render.state;

/**
 * Vertex sink for batched GUI geometry — the single write path shared by the GL15 vertex buffer
 * backend and the {@code Tessellator} fallback.
 * <p>
 * Callers emit quads as four {@link #vertex} calls in the order
 * bottom-left, bottom-right, top-right, top-left (GUI space, Y pointing down).
 */
public interface GuiVertexSink {

    /**
     * Appends one vertex.
     *
     * @param x GUI-space X (already transformed by the state's pose)
     * @param y GUI-space Y (already transformed by the state's pose)
     * @param u texture U
     * @param v texture V
     * @param r red channel, 0..1
     * @param g green channel, 0..1
     * @param b blue channel, 0..1
     * @param a alpha channel, 0..1
     */
    void vertex(float x, float y, float u, float v, float r, float g, float b, float a);
}
