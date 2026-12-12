package decok.dfcdvadstf.catframe.ui.render;

import decok.dfcdvadstf.catframe.ui.render.state.GuiVertexSink;
import net.minecraft.client.renderer.Tessellator;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Vertex storage for one GUI frame — the GL15 vertex buffer backend of the deferred pipeline, with
 * a {@code Tessellator} replay path for contexts without {@code OpenGL15}.
 * <p>
 * All batched geometry of a frame is appended here in submission order; the renderer records which
 * vertex range belongs to which (pipeline, texture, scissor) segment and uploads the whole buffer
 * once per frame, so a frame costs one upload and one draw call per segment.
 * <p>
 * Vertex layout: {@code x, y, u, v, r, g, b, a} — 8 floats, 32 bytes per vertex.
 */
public final class GuiVertexBuffer implements GuiVertexSink, AutoCloseable {

    /** Floats per vertex ({@code x, y, u, v, r, g, b, a}). */
    public static final int FLOATS_PER_VERTEX = 8;

    /** Bytes per vertex. */
    public static final int BYTES_PER_VERTEX = FLOATS_PER_VERTEX * 4;

    private static final int INITIAL_VERTICES = 1024;

    private ByteBuffer bytes;
    private FloatBuffer floats;
    private int capacityVertices;
    private int vertexCount;

    private int glBufferId = -1;
    private int allocatedBytes;

    public GuiVertexBuffer() {
        allocate(INITIAL_VERTICES);
    }

    private void allocate(int vertices) {
        ByteBuffer newBytes = BufferUtils.createByteBuffer(vertices * BYTES_PER_VERTEX);
        newBytes.order(ByteOrder.nativeOrder());
        FloatBuffer newFloats = newBytes.asFloatBuffer();
        if (floats != null) {
            floats.flip();
            newFloats.put(floats);
        }
        this.bytes = newBytes;
        this.floats = newFloats;
        this.capacityVertices = vertices;
    }

    /** Drops every vertex collected so far and starts a new frame. */
    public void begin() {
        vertexCount = 0;
        floats.clear();
    }

    /** Number of vertices currently held. */
    public int vertexCount() {
        return vertexCount;
    }

    @Override
    public void vertex(float x, float y, float u, float v, float r, float g, float b, float a) {
        if (vertexCount == capacityVertices) {
            allocate(capacityVertices * 2);
        }
        floats.put(x).put(y).put(u).put(v).put(r).put(g).put(b).put(a);
        vertexCount++;
    }

    /**
     * Uploads the collected vertices into the GL buffer.
     * <p>Only called when the context supports {@code OpenGL15}; the buffer is (re)allocated with
     * {@code GL_DYNAMIC_DRAW} whenever the collected data outgrows the current allocation.
     */
    public void upload() {
        int usedBytes = vertexCount * BYTES_PER_VERTEX;
        if (usedBytes == 0) {
            return;
        }
        if (glBufferId == -1) {
            glBufferId = GL15.glGenBuffers();
        }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, glBufferId);
        if (allocatedBytes < usedBytes) {
            bytes.clear();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, bytes, GL15.GL_DYNAMIC_DRAW);
            allocatedBytes = bytes.capacity();
        } else {
            bytes.position(0);
            bytes.limit(usedBytes);
            GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, 0L, bytes);
            bytes.limit(bytes.capacity());
        }
    }

    /**
     * Draws a vertex range with client arrays pointing into the uploaded GL buffer.
     * <p>Requires a preceding {@link #upload()}.
     *
     * @param firstVertex first vertex of the range
     * @param count       number of vertices (multiple of 4 for quads)
     */
    public void drawRange(int firstVertex, int count) {
        long base = (long) firstVertex * BYTES_PER_VERTEX;
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, glBufferId);
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glVertexPointer(2, GL11.GL_FLOAT, BYTES_PER_VERTEX, base);
        GL11.glTexCoordPointer(2, GL11.GL_FLOAT, BYTES_PER_VERTEX, base + 8L);
        GL11.glColorPointer(4, GL11.GL_FLOAT, BYTES_PER_VERTEX, base + 16L);
        GL11.glDrawArrays(GL11.GL_QUADS, 0, count);
        GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    }

    /**
     * Draws a vertex range through the vanilla {@code Tessellator} — the fallback used when the
     * context has no {@code OpenGL15} support.
     *
     * @param firstVertex first vertex of the range
     * @param count       number of vertices (multiple of 4 for quads)
     */
    public void drawRangeWithTessellator(int firstVertex, int count) {
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        for (int i = firstVertex; i < firstVertex + count; i++) {
            int base = i * FLOATS_PER_VERTEX;
            tessellator.setColorRGBA_F(
                    floats.get(base + 4), floats.get(base + 5), floats.get(base + 6), floats.get(base + 7));
            tessellator.addVertexWithUV(
                    floats.get(base), floats.get(base + 1), 0.0D, floats.get(base + 2), floats.get(base + 3));
        }
        tessellator.draw();
    }

    @Override
    public void close() {
        if (glBufferId != -1) {
            GL15.glDeleteBuffers(glBufferId);
            glBufferId = -1;
            allocatedBytes = 0;
        }
    }
}
