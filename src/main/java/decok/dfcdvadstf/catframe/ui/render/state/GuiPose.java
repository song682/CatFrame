package decok.dfcdvadstf.catframe.ui.render.state;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;

/**
 * 2D affine pose stack — 1.7.10 counterpart of 26.1.2 {@code Matrix3x2fStack}.
 * <p>
 * Deferred GUI states must capture their transform at collection time, because the GL modelview
 * matrix is no longer meaningful once the frame is flushed. Every state therefore stores a
 * detached {@link #copy()} of the pose that was active when it was recorded.
 * <p>
 * Only the operations the UI actually needs are provided: {@link #translate(float, float)} and
 * {@link #scale(float, float)} on top of a push/pop stack.
 */
public final class GuiPose {

    /** Maximum nesting depth of the pose stack. */
    private static final int MAX_DEPTH = 32;

    /** Column-major 4x4 scratch buffer for {@link #applyToModelView()} (LWJGL 2 requires 16 elements). */
    private static final FloatBuffer MATRIX_BUFFER = BufferUtils.createFloatBuffer(16);

    private float m00 = 1.0F;
    private float m01;
    private float m02;
    private float m10;
    private float m11 = 1.0F;
    private float m12;

    private final float[][] stack = new float[MAX_DEPTH][6];
    private int depth;

    public GuiPose() {
    }

    private GuiPose(float m00, float m01, float m02, float m10, float m11, float m12) {
        this.m00 = m00;
        this.m01 = m01;
        this.m02 = m02;
        this.m10 = m10;
        this.m11 = m11;
        this.m12 = m12;
    }

    /**
     * Returns a detached snapshot of the current transform, with an empty stack.
     * <p>States store this so that later pose changes cannot alter an already recorded element.
     */
    public GuiPose copy() {
        return new GuiPose(m00, m01, m02, m10, m11, m12);
    }

    /** Pushes the current transform onto the stack. */
    public void push() {
        if (depth >= MAX_DEPTH) {
            throw new IllegalStateException("GuiPose stack overflow (max depth " + MAX_DEPTH + ")");
        }
        float[] slot = stack[depth++];
        slot[0] = m00;
        slot[1] = m01;
        slot[2] = m02;
        slot[3] = m10;
        slot[4] = m11;
        slot[5] = m12;
    }

    /** Restores the transform pushed by the matching {@link #push()}. */
    public void pop() {
        if (depth <= 0) {
            throw new IllegalStateException("GuiPose stack underflow");
        }
        float[] slot = stack[--depth];
        m00 = slot[0];
        m01 = slot[1];
        m02 = slot[2];
        m10 = slot[3];
        m11 = slot[4];
        m12 = slot[5];
    }

    /** Post-multiplies a translation, i.e. the translation happens in the current local space. */
    public void translate(float x, float y) {
        m02 += m00 * x + m01 * y;
        m12 += m10 * x + m11 * y;
    }

    /** Post-multiplies a scale, i.e. the scaling happens in the current local space. */
    public void scale(float sx, float sy) {
        m00 *= sx;
        m01 *= sy;
        m10 *= sx;
        m11 *= sy;
    }

    /** Transformed X of a local point. */
    public float transformX(float x, float y) {
        return m00 * x + m01 * y + m02;
    }

    /** Transformed Y of a local point. */
    public float transformY(float x, float y) {
        return m10 * x + m11 * y + m12;
    }

    /** True when the transform is the identity (no translation, no scaling). */
    public boolean isIdentity() {
        return m00 == 1.0F && m01 == 0.0F && m02 == 0.0F
                && m10 == 0.0F && m11 == 1.0F && m12 == 0.0F;
    }

    /**
     * Multiplies the current GL modelview matrix by this pose.
     * <p>The caller owns the matrix stack ({@code glPushMatrix} / {@code glPopMatrix}); this only
     * switches to {@code GL_MODELVIEW} and issues the multiply.
     */
    public void applyToModelView() {
        MATRIX_BUFFER.clear();
        MATRIX_BUFFER.put(m00);
        MATRIX_BUFFER.put(m10);
        MATRIX_BUFFER.put(0.0F);
        MATRIX_BUFFER.put(0.0F);
        MATRIX_BUFFER.put(m01);
        MATRIX_BUFFER.put(m11);
        MATRIX_BUFFER.put(0.0F);
        MATRIX_BUFFER.put(0.0F);
        MATRIX_BUFFER.put(0.0F);
        MATRIX_BUFFER.put(0.0F);
        MATRIX_BUFFER.put(1.0F);
        MATRIX_BUFFER.put(0.0F);
        MATRIX_BUFFER.put(m02);
        MATRIX_BUFFER.put(m12);
        MATRIX_BUFFER.put(0.0F);
        MATRIX_BUFFER.put(1.0F);
        MATRIX_BUFFER.flip();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glMultMatrix(MATRIX_BUFFER);
    }
}
