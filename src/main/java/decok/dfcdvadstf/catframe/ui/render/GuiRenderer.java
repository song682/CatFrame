package decok.dfcdvadstf.catframe.ui.render;

import decok.dfcdvadstf.catframe.ui.navigation.ScreenRectangle;
import decok.dfcdvadstf.catframe.ui.render.item.GuiItemAtlas;
import decok.dfcdvadstf.catframe.ui.render.item.GuiItemSlotRenderer;
import decok.dfcdvadstf.catframe.ui.render.pip.PictureInPictureRenderState;
import decok.dfcdvadstf.catframe.ui.render.pip.PictureInPictureRenderer;
import decok.dfcdvadstf.catframe.ui.render.state.BlitRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.GuiElementRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.GuiRenderPipeline;
import decok.dfcdvadstf.catframe.ui.render.state.GuiTextureRef;
import decok.dfcdvadstf.catframe.ui.render.state.ItemRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.PipRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GLContext;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * GUI renderer — the 1.7.10 counterpart of 26.1.2 {@code GuiRenderer}, and the only place where a
 * deferred GUI frame touches GL.
 *
 * <h3>Frame pipeline</h3>
 * <ol>
 *   <li>{@code prepare}: text and picture-in-picture states are appended to the element list of
 *       their own node, so they take part in the element sort exactly like 26.1.2's glyph states.</li>
 *   <li>{@code sort}: elements inside a node are ordered by scissor, then pipeline, then texture.
 *       Strata and nodes stay hard order barriers — sorting never crosses them.</li>
 *   <li>{@code collect}: consecutive batched elements sharing (pipeline, texture, scissor) form one
 *       segment; replayed states break the current segment.</li>
 *   <li>{@code draw}: one buffer upload per frame, then one draw call per segment.</li>
 * </ol>
 *
 * <h3>GL contract</h3>
 * <p>The whole frame runs inside a {@code glPushAttrib} scope with pushed projection and modelview
 * matrices, and installs the vanilla GUI camera
 * ({@code glOrtho(0, w, h, 0, 1000, 3000)} + {@code translate(0, 0, -2000)}), so recorded
 * pixel-space states do not depend on whatever matrix the caller left behind.</p>
 */
public class GuiRenderer implements AutoCloseable {

    /** GL state saved around the whole frame render. */
    private static final int GL_STATE_MASK = GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT
            | GL11.GL_SCISSOR_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT;

    /** Scissor ordering: nulls first, then top / bottom / left / right. */
    private static final Comparator<ScreenRectangle> SCISSOR_COMPARATOR = new Comparator<ScreenRectangle>() {
        @Override
        public int compare(@Nullable ScreenRectangle a, @Nullable ScreenRectangle b) {
            if (a == null) {
                return b == null ? 0 : -1;
            }
            if (b == null) {
                return 1;
            }
            int result = Integer.compare(a.top(), b.top());
            if (result != 0) return result;
            result = Integer.compare(a.bottom(), b.bottom());
            if (result != 0) return result;
            result = Integer.compare(a.left(), b.left());
            if (result != 0) return result;
            return Integer.compare(a.right(), b.right());
        }
    };

    /** Element ordering inside a node — mirrors 26.1.2 {@code ELEMENT_SORT_COMPARATOR}. */
    private static final Comparator<GuiElementRenderState> ELEMENT_SORT_COMPARATOR =
            new Comparator<GuiElementRenderState>() {
                @Override
                public int compare(GuiElementRenderState a, GuiElementRenderState b) {
                    int result = SCISSOR_COMPARATOR.compare(a.scissorArea(), b.scissorArea());
                    if (result != 0) return result;
                    result = Integer.compare(a.pipeline().sortKey(), b.pipeline().sortKey());
                    if (result != 0) return result;
                    String keyA = a.texture() == null ? null : a.texture().sortKey();
                    String keyB = b.texture() == null ? null : b.texture().sortKey();
                    if (keyA == null) {
                        return keyB == null ? 0 : -1;
                    }
                    if (keyB == null) {
                        return 1;
                    }
                    return keyA.compareTo(keyB);
                }
            };

    private final Map<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> pipRenderers;

    private final GuiItemSlotRenderer itemSlotRenderer;

    private final GuiItemAtlas itemAtlas = new GuiItemAtlas();

    private final GuiVertexBuffer vertexBuffer = new GuiVertexBuffer();

    private final List<Segment> segments = new ArrayList<>();

    private final boolean vboSupported;

    @Nullable
    private Segment openSegment;

    /**
     * @param pipRenderers     dispatch table of picture-in-picture renderers, keyed by state class
     * @param itemSlotRenderer draws one item into a GUI item atlas slot
     */
    public GuiRenderer(Map<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> pipRenderers,
                       GuiItemSlotRenderer itemSlotRenderer) {
        this.pipRenderers = pipRenderers;
        this.itemSlotRenderer = itemSlotRenderer;
        this.vboSupported = isVboSupported();
    }

    /** True when the current context exposes {@code OpenGL15} vertex buffer objects. */
    private static boolean isVboSupported() {
        try {
            return GLContext.getCapabilities().OpenGL15;
        } catch (Throwable ignored) {
            // No GL context yet (or a broken one) — stay on the Tessellator path.
            return false;
        }
    }

    /**
     * Renders every state collected in {@code renderState} and leaves the frame's GL state as it
     * found it. Does nothing for an empty frame.
     */
    public void render(GuiRenderState renderState) {
        if (renderState == null || renderState.isEmpty()) {
            return;
        }
        GL11.glPushAttrib(GL_STATE_MASK);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            applyGuiCamera();
            prepare(renderState);
            renderState.sortElements(ELEMENT_SORT_COMPARATOR);
            collect(renderState);
            draw();
        } finally {
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopAttrib();
        }
    }

    /** Installs the vanilla GUI camera — mirrors {@code EntityRenderer.setupOverlayRendering()}. */
    private void applyGuiCamera() {
        Minecraft mc = Minecraft.getMinecraft();
        ScaledResolution resolution = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0D, resolution.getScaledWidth_double(), resolution.getScaledHeight_double(),
                0.0D, 1000.0D, 3000.0D);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glTranslatef(0.0F, 0.0F, -2000.0F);
    }

    /**
     * Turns text, picture-in-picture and item states into element states of their own node,
     * mirroring 26.1.2 {@code prepareText()} / {@code preparePictureInPicture()} / item atlas blits
     * appending to the current layer.
     */
    private void prepare(GuiRenderState renderState) {
        prepareItems(renderState);
        renderState.forEachText(renderState::addElementToCurrentLayer);
        renderState.forEachPictureInPicture(pipState -> renderState.addElementToCurrentLayer(
                new PipRenderState(pipState, pipRenderers.get(pipState.getClass()))));
    }

    /**
     * Renders every distinct GUI item into the item atlas and replaces each item state with an
     * ordinary premultiplied blit, so items join the normal 2D batching and sorting.
     */
    private void prepareItems(GuiRenderState renderState) {
        if (!GuiItemAtlas.isSupported()) {
            return;
        }
        List<ItemRenderState> items = new ArrayList<>();
        renderState.forEachItem(items::add);
        if (items.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        int guiScale = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor();
        Map<ItemRenderState, float[]> uvByState = itemAtlas.render(items, itemSlotRenderer, guiScale);
        if (uvByState.isEmpty()) {
            return;
        }
        GuiTextureRef texture = GuiTextureRef.ofGlTexture(itemAtlas.textureId());
        renderState.forEachItem(item -> {
            float[] uv = uvByState.get(item);
            if (uv == null) {
                return;
            }
            renderState.addElementToCurrentLayer(new BlitRenderState(texture,
                    item.x(), item.y(),
                    item.x() + ItemRenderState.SLOT_SIZE, item.y() + ItemRenderState.SLOT_SIZE,
                    uv[0], uv[2], uv[1], uv[3], 0xFFFFFFFF,
                    item.pose(), item.scissorArea(), true));
        });
    }

    /** Walks the sorted element list and builds the segment list plus the vertex data. */
    private void collect(GuiRenderState renderState) {
        segments.clear();
        openSegment = null;
        vertexBuffer.begin();
        renderState.forEachElement(this::collectElement, GuiRenderState.TraverseRange.ALL);
        closeSegment();
    }

    private void collectElement(GuiElementRenderState state) {
        if (state.isReplayed()) {
            closeSegment();
            segments.add(Segment.replay(state));
            return;
        }
        if (openSegment == null || !openSegment.matches(state)) {
            closeSegment();
            openSegment = new Segment(state.pipeline(), state.texture(), state.scissorArea(),
                    vertexBuffer.vertexCount());
        }
        int before = vertexBuffer.vertexCount();
        state.buildVertices(vertexBuffer);
        openSegment.vertexCount += vertexBuffer.vertexCount() - before;
    }

    private void closeSegment() {
        if (openSegment != null && openSegment.vertexCount > 0) {
            segments.add(openSegment);
        }
        openSegment = null;
    }

    /** Uploads the frame once and issues one draw (or one replay) per segment. */
    private void draw() {
        if (segments.isEmpty()) {
            return;
        }
        if (vboSupported) {
            vertexBuffer.upload();
        }
        for (Segment segment : segments) {
            applyScissor(segment.scissorArea);
            if (segment.state != null) {
                segment.state.replay();
                continue;
            }
            segment.pipeline.apply();
            if (segment.texture != null) {
                segment.texture.bind();
            }
            if (vboSupported) {
                vertexBuffer.drawRange(segment.firstVertex, segment.vertexCount);
            } else {
                vertexBuffer.drawRangeWithTessellator(segment.firstVertex, segment.vertexCount);
            }
        }
        GuiRenderPipeline.TEXTURED.restore();
    }

    /**
     * Applies a GUI-space scissor rectangle by converting it to framebuffer pixels.
     *
     * @param rectangle scissor region in GUI space, or {@code null} to disable clipping
     */
    private void applyScissor(@Nullable ScreenRectangle rectangle) {
        if (rectangle == null) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        int scaleFactor = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(rectangle.left() * scaleFactor,
                mc.displayHeight - rectangle.bottom() * scaleFactor,
                Math.max(0, rectangle.width * scaleFactor),
                Math.max(0, rectangle.height * scaleFactor));
    }

    @Override
    public void close() {
        vertexBuffer.close();
        itemAtlas.close();
    }

    /** One draw unit: either a batched vertex range or a single replayed state. */
    private static final class Segment {

        @Nullable
        private final GuiElementRenderState state;
        private final GuiRenderPipeline pipeline;
        @Nullable
        private final GuiTextureRef texture;
        @Nullable
        private final ScreenRectangle scissorArea;
        private final int firstVertex;
        private int vertexCount;

        private Segment(@Nullable GuiElementRenderState state,
                        GuiRenderPipeline pipeline,
                        @Nullable GuiTextureRef texture,
                        @Nullable ScreenRectangle scissorArea,
                        int firstVertex) {
            this.state = state;
            this.pipeline = pipeline;
            this.texture = texture;
            this.scissorArea = scissorArea;
            this.firstVertex = firstVertex;
        }

        static Segment replay(GuiElementRenderState state) {
            return new Segment(state, state.pipeline(), state.texture(), state.scissorArea(), 0);
        }

        Segment(GuiRenderPipeline pipeline, @Nullable GuiTextureRef texture,
                @Nullable ScreenRectangle scissorArea, int firstVertex) {
            this(null, pipeline, texture, scissorArea, firstVertex);
        }

        boolean matches(GuiElementRenderState candidate) {
            return pipeline == candidate.pipeline()
                    && Objects.equals(texture, candidate.texture())
                    && Objects.equals(scissorArea, candidate.scissorArea());
        }
    }
}
