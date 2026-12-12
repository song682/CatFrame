package decok.dfcdvadstf.catframe.ui;

import decok.dfcdvadstf.catframe.core.component.DataComponents;
import decok.dfcdvadstf.catframe.core.component.predicates.ItemStackComponents;
import decok.dfcdvadstf.catframe.model.ModelRegistry;
import decok.dfcdvadstf.catframe.model.render.RenderJsonItemModel;
import decok.dfcdvadstf.catframe.model.render.api.RenderPhase;
import decok.dfcdvadstf.catframe.model.render.extension.special.IItemRenderSpecialProvider;
import decok.dfcdvadstf.catframe.model.render.extension.special.SpecialRenderRegistry;
import decok.dfcdvadstf.catframe.model.render.pipeline.QuadWriter;
import decok.dfcdvadstf.catframe.model.render.pipeline.RenderSubmit;
import decok.dfcdvadstf.catframe.model.state.item.ItemStateModel;
import decok.dfcdvadstf.catframe.ui.navigation.ScreenRectangle;
import decok.dfcdvadstf.catframe.ui.render.GuiRenderState;
import decok.dfcdvadstf.catframe.ui.render.pip.*;
import decok.dfcdvadstf.catframe.ui.render.state.BlitRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.ColoredRectangleRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.GuiPose;
import decok.dfcdvadstf.catframe.ui.render.state.GuiTextureRef;
import decok.dfcdvadstf.catframe.ui.render.state.ItemRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.TextRenderState;
import decok.dfcdvadstf.catframe.ui.screens.Screen;
import decok.dfcdvadstf.catframe.ui.screens.inventory.tooltip.ClientTooltipComponent;
import decok.dfcdvadstf.catframe.ui.screens.inventory.tooltip.ClientTooltipPositioner;
import decok.dfcdvadstf.catframe.ui.screens.inventory.tooltip.DefaultTooltipPositioner;
import decok.dfcdvadstf.catframe.ui.screens.inventory.tooltip.TooltipRenderUtil;
import decok.dfcdvadstf.catframe.ui.util.TextureStretchingMetadata;
import decok.dfcdvadstf.catframe.utils.ObjectsUtil;
import decok.dfcdvadstf.catframe.world.tooltip.ItemTooltipImages;
import decok.dfcdvadstf.catframe.world.tooltip.TooltipComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import javax.vecmath.Matrix4d;
import java.nio.FloatBuffer;
import java.util.*;

/**
 * GUI Rendering Context Manager — Corresponding to 26.1.2 {@code GuiGraphics}.
 * <p>
 * Responsibilities: Manage the GL state needed for item rendering in GUI contexts (inventory, container screens, etc.),
 * encapsulate explicit settings and restorations of {@code depth / lighting / alpha test / blend},
 * keep {@code UniformRenderPipeline.renderItemQuads} focused purely on quad processing,
 * and avoid relying on any GL environment preset by the caller.
 *
 * <h3>Relationship with 26.1.2</h3>
 * <ul>
 * <li>26.1.2's {@code RenderPipelines.GUI_ITEM} implicitly manages all GL state →
 * This class explicitly manages GL in 1.7.10 immediate mode</li>
 * <li>26.1.2's {@code GuiGraphics.item()} extracts render state via {@code GuiItemRenderState} →
 * This class draws items <b>immediately</b> at the call site via {@link ItemStateModel#render},
 * since the GL modelview matrix is valid at the call point (no matrix snapshot needed)</li>
 * <li>26.1.2's enchantment glint handled by the render pipeline's glint shader →
 * Implemented by this class with {@link #renderEnchantmentGlint(RenderSubmit, Tessellator)},
 * with the pipeline's {@code FeatureRenderDispatcher} driving per submitted item, covering all item phases</li>
 * <li>26.1.2's {@code GuiRenderState} layered collector →
 * Fully implemented with a standalone {@link GuiRenderState}</li>
 * </ul>
 *
 * <h3>Usage</h3>
 * <pre>{@code
 * GuiGraphicsExtractor gui = GuiGraphicsExtractor.getInstance();
 * gui.resetForNewFrame(); // Start of frame (drawScreen HEAD)
 * gui.item(stack, x, y); // Immediate: draws the model right at the call site
 * gui.extractDeferredElements(); // End of frame (drawScreen RETURN) flush PiP entities and tooltips
 * }</pre>
 * <p>
 * Exception to the immediate path: {@code oversized_in_gui} items are queued with a modelview
 * snapshot and drawn at the PiP flush, so that their overflow can sit above the rest of the frame
 * (see {@link #deferOversizedGuiItem(ItemStack)}).
 */
public class GuiGraphicsExtractor {

    /**
     * GL state save mask: overwrites the enable bits, texture bindings, and current color.
     * Does not use GL_COLOR_BUFFER_BIT — avoids saving/restoring the framebuffer color contents.
     */
    private static final int GL_SAVE_MASK =
            GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT;

    /** Global singleton — 1.7.10 doesn't have a per-frame GuiGraphics creation mechanism, using a singleton instead */
    private static final GuiGraphicsExtractor INSTANCE = new GuiGraphicsExtractor();

    public GuiGraphicsExtractor.ScissorStack scissorStack = new GuiGraphicsExtractor.ScissorStack();

    /**
     * modelview matrix snapshot/restore buffer (reused by single-threaded client).
     * <p>During capture, {@code glGetFloat} writes are immediately copied into {@code float[16]}, and during flush, they are filled back for {@code glLoadMatrix}.</p>
     */
    private static final FloatBuffer MATRIX_BUFFER = BufferUtils.createFloatBuffer(16);

    private final Minecraft mc;

    /** Complete layered state collector (aligned with 26.1.2 GuiRenderState) */
    public final GuiRenderState renderState;

    /**
     * 2D pose stack applied to every recorded state — counterpart of 26.1.2
     * {@code GuiGraphicsExtractor.pose()}. States store a detached {@link GuiPose#copy()} snapshot,
     * so the transform that was active at collection time survives until the frame is flushed.
     */
    private final GuiPose pose = new GuiPose();

    /** Delayed tooltip — corresponds to 26.1.2 {@code GuiGraphics.deferredTooltip} */
    @Nullable
    private Runnable deferredTooltip;
    @Nullable
    private Style hoveredTextStyle;
    @Nullable
    private Style clickableTextStyle;

    /**
     * In-frame PiP (Picture-in-Picture) submission queue — corresponds to the PiP state collected by 26.1.2 {@code GuiRenderState}.
     * <p>3D block models / GUI entities / oversized items are queued during the collection phase and dispatched for rendering by type at the end of the frame flush.</p>
     */
    private final List<PictureInPictureRenderState> deferredPip = new ArrayList<>();

    /** PiP dispatch table: runtime type of state → corresponding renderer — corresponds to the 26.1.2 {@code PictureInPictureRenderer} registry. */
    private final Map<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> pipDispatchTable =
            new HashMap<>();

    /**
     * Whether the current screen frame's end-of-frame PiP flush will still run.
     * <p>
     * Set by {@link #resetForNewFrame()}, cleared once {@link #extractDeferredElements()} has flushed. Draws
     * happening outside that window (HUD overlays / toasts behind {@code RenderGameOverlayEvent}, and overlay
     * draws issued after the screen flush) have no end-of-frame flush, so deferred content must fall back to
     * immediate drawing instead of being queued and silently cleared by the next {@link #resetForNewFrame()}.
     */
    private boolean frameActive;

    /**
     * Depth offset for GUI items drawn through {@link #item(ItemStack, int, int)}: keeps the model's 3D span
     * (±8 px at the 16 px slot projection) in front of the 2D GUI content drawn at z=0.
     */
    private static final float GUI_ITEM_Z = 100.0F;

    /** GUI item drawing callback implementation — allows {@link OversizedItemPipRenderer} to reuse this class's item rendering logic. */
    private final ItemGuiDrawer itemDrawer = new ItemGuiDrawerImpl();

    public int getHeight() {
        return mc.currentScreen.height;
    }

    public int getWidth() {
        return mc.currentScreen.width;
    }

    public GuiGraphicsExtractor() {
        this.mc = Minecraft.getMinecraft();
        this.renderState = new GuiRenderState();

        // Register PiP renderer dispatch table (construction-time constants, not cleared between frames)
        registerPip(new OversizedItemPipRenderer(itemDrawer));
        registerPip(new EntityPipRenderer());
        UiTextureAtlasManager textureAtlasManager = new UiTextureAtlasManager();

    }

    /** Register a PiP renderer using its handled state class as the dispatch key. */
    private void registerPip(PictureInPictureRenderer<?> renderer) {
        pipDispatchTable.put(renderer.getStateClass(), renderer);
    }

    /**
     * Get the global singleton.
     */
    public static GuiGraphicsExtractor getInstance() {
        return INSTANCE;
    }

    // ==================== Item rendering ====================

    /**
     * Render items in the GUI (without seed offset).
     */
    public void item(ItemStack stack) {
        item(stack, 0, 0);
    }

    /**
     * Renders an item in the GUI at the given slot origin.
     * <p>
     * Corresponds to 26.1.2 {@code GuiGraphics.item()}. Unlike the high-version, which extracts a
     * {@code GuiItemRenderState} for the deferred pipeline to consume, this method draws the model
     * <b>immediately</b> using the current GL modelview matrix, translated to the slot origin — the
     * matrix is valid at the call point, so no snapshot is needed for this path.
     * <p>
     * The single exception is {@code oversized_in_gui=true} items: their geometry overflows the 16×16
     * slot, so they are queued into the PiP channel and drawn at the end-of-frame flush, above all
     * content drawn later in the same frame (see {@link #deferOversizedGuiItem(ItemStack)}).
     * <p>
     * Only items with registered CatFrame models (via {@link ModelRegistry#hasItemModel}), or items
     * owning a {@link IItemRenderSpecialProvider}, go through this path; other items are handled by
     * the vanilla rendering pipeline.
     *
     * @param stack The item stack to render
     * @param x GUI slot X coordinate (pixels)
     * @param y GUI slot Y coordinate (pixels)
     */
    public void item(ItemStack stack, int x, int y) {
        if (stack == null || stack.getItem() == null) return;
        if (!ModelRegistry.hasItemModel(stack.getItem())
                && SpecialRenderRegistry.getProvider(stack.getItem()) == null) return;

        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, GUI_ITEM_Z);
            // Oversized items leave through the PiP channel; everything else draws right here
            if (deferOversizedGuiItem(stack)) return;
            drawItemModel(stack, null);
        } finally {
            GL11.glPopMatrix();
        }
    }

    /**
     * Hands a GUI item over to the PiP oversized channel, so its natural-size geometry can overflow
     * the 16×16 slot above every element drawn later in the frame.
     * <p>
     * The item is positioned by the <b>current</b> GL modelview matrix (the slot transform of the
     * caller), which is snapshotted and restored at flush time. Two callers feed this method:
     * <ul>
     *   <li>{@link #item(ItemStack, int, int)} — the CatFrame UI path, after translating to the slot;
     *   <li>{@code RenderJsonItemModel} — the vanilla {@code IItemRenderer} INVENTORY path, where the
     *       slot transform has already been applied by Forge.</li>
     * </ul>
     *
     * @return {@code true} when the draw was queued; {@code false} when the item is not oversized,
     *         is self-drawn by a special provider, or no end-of-frame flush is pending (HUD / overlay
     *         draws) — in which case the caller keeps its own immediate drawing path.
     */
    public boolean deferOversizedGuiItem(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        if (!ModelRegistry.isOversizedInGui(stack.getItem())) return false;
        // A self-drawing provider owns its geometry — do not reroute it through the item model
        IItemRenderSpecialProvider special = SpecialRenderRegistry.getProvider(stack.getItem());
        if (special != null && special.handles(RenderPhase.ITEM_GUI)) return false;
        // Nothing would flush the queue outside a screen frame
        if (!this.frameActive) return false;

        float[] pose = captureModelViewMatrix();
        // Slot rectangle derived from the pose translation (GUI ortho: 1 unit == 1 pixel, no rotation)
        ScreenRectangle bounds = new ScreenRectangle(Math.round(pose[12]), Math.round(pose[13]), 16, 16);
        deferredPip.add(new OversizedItemRenderState(stack, pose, bounds));
        return true;
    }

    /**
     * GUI item model drawing core — used by the immediate {@link #item(ItemStack, int, int)} path
     * and the PiP oversized channel (via {@link ItemGuiDrawer}).
     * <ol>
     *   <li>{@code glPushAttrib} saves GL state + sets up item rendering environment</li>
     *   <li>If {@code pose} is non-null, restores the modelview matrix from the snapshot
     *       (needed for deferred PiP rendering where the GL context has changed since capture)</li>
     *   <li>Applies the GUI slot projection ({@link RenderJsonItemModel#inventoryPreTransform()},
     *       the same matrix the Forge INVENTORY path uses) and delegates to the special provider or
     *       to {@link ItemStateModel#render} for model rendering
     *       (enchantment glint is driven by the pipeline's {@code FeatureRenderDispatcher}
     *       calling {@link #renderEnchantmentGlint(RenderSubmit, Tessellator)})</li>
     * </ol>
     *
     * @param stack the item stack to render
     * @param pose  modelview matrix snapshot for deferred PiP rendering, or {@code null} for immediate rendering
     */
    private void drawItemModel(ItemStack stack, @Nullable float[] pose) {
        if (stack == null || stack.getItem() == null) return;

        // Save full GL state — no need to manually restore individual bits
        GL11.glPushAttrib(GL_SAVE_MASK);
        setupItemRenderState();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            // Restore modelview matrix from snapshot (deferred PiP path only;
            // immediate path passes null — the caller's matrix is already active)
            PipGl.restore(pose);

            // Slot projection (model space [0,1]³ → 16×16 GUI pixels), identical to the Forge INVENTORY
            // path; without it the model would render at 1-pixel scale
            Matrix4d preTransform = RenderJsonItemModel.inventoryPreTransform();
            IItemRenderSpecialProvider special = SpecialRenderRegistry.getProvider(stack.getItem());
            if (special != null && special.handles(RenderPhase.ITEM_GUI)) {
                special.renderItem(stack, RenderPhase.ITEM_GUI, preTransform);
            } else {
                // Enchantment glint is driven by FeatureRenderDispatcher → renderEnchantmentGlint
                ItemStateModel model = ModelRegistry.getRegisteredItemModel(stack.getItem());
                model.render(stack, RenderPhase.ITEM_GUI, preTransform);
            }
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    public static void drawPlain(int left, int top, int right, int bottom, int color) {
        GuiDrawing.drawRect(left, top, right, bottom, color);
    }

    /**
     * {@link ItemGuiDrawer} internal implementation — delegates to {@link #drawItemModel},
     * allowing the PiP package's {@link OversizedItemPipRenderer} to reuse item rendering logic
     * without leaking {@code draw()} into this class's public API.
     */
    private final class ItemGuiDrawerImpl implements ItemGuiDrawer {
        @Override
        public void draw(ItemStack stack, @Nullable float[] pose, boolean allowOversized) {
            drawItemModel(stack, pose);
        }
    }

    /**
     * Capture current modelview matrix — for end-of-frame deferred rendering to restore
     * the GL transform at the call site.
     */
    private static float[] captureModelViewMatrix() {
        MATRIX_BUFFER.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MATRIX_BUFFER);
        float[] m = new float[16];
        MATRIX_BUFFER.get(m);
        return m;
    }

    // ==================== PiP submission (GUI entities) ====================

    /**
     * Render an entity in GUI (<b>deferred to end of frame</b>, via dedicated PiP channel).
     *
     * @param entity entity to render
     * @param scale  scale factor
     * @param lookX  entity look horizontal offset (mirrors {@code GuiInventory.drawEntityOnScreen} mouseX)
     * @param lookY  entity look vertical offset
     * @param x      GUI slot X coordinate (pixels)
     * @param y      GUI slot Y coordinate (pixels)
     */
    public void entity(EntityLivingBase entity, int scale, float lookX, float lookY, int x, int y) {
        if (entity == null) return;
        float[] pose = captureModelViewMatrix();
        deferredPip.add(new GuiEntityRenderState(
                entity, scale, lookX, lookY, pose, new ScreenRectangle(x, y, 16, 16), null));
    }

    // ==================== GL state management ====================

    /**
     * Set up GL state required for item rendering.
     * <p>
     * Mirrors 26.1.2 {@code RenderPipelines.GUI_ITEM} implicit GL state management.
     * Depth test stays enabled so model writes to depth buffer for
     * {@link #renderEnchantmentGlint(RenderSubmit, Tessellator)}'s
     * {@code GL_EQUAL} depth test to precisely overlay glint.
     * Outer {@code glPushAttrib/glPopAttrib} means no need to manually save original state here.
     */
    private void setupItemRenderState() {
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    // ==================== Texture stretching ====================

    /** Batch-collected quads (screen coords + final UV + alpha), submitted together by endBatch. */
    private static final class BatchQuad {
        final float x, y, w, h;
        final float u1, v1, u2, v2;
        final float alpha;

        BatchQuad(float x, float y, float w, float h,
                  float u1, float v1, float u2, float v2, float alpha) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.u1 = u1;
            this.v1 = v1;
            this.u2 = u2;
            this.v2 = v2;
            this.alpha = alpha;
        }
    }

    /** Current batch collection queue (cleared at beginBatch). */
    private final List<BatchQuad> batch = new ArrayList<>();
    /** Batch in progress flag. */
    private boolean inBatch;

    /**
     * Draw binding resolution result: actual bound texture + atlas sprite (non-null means UV uses sprite).
     */
    private static final class DrawBinding {
        final ResourceLocation bind;
        @Nullable
        final TextureAtlasSprite sprite;

        DrawBinding(ResourceLocation bind, @Nullable TextureAtlasSprite sprite) {
            this.bind = bind;
            this.sprite = sprite;
        }
    }

    /**
     * Texture → draw binding: textures belonging to the {@code catframe:gui} atlas are resolved
     * to an atlas binding + sprite (UV from atlas lookup), others remain as original texture binding
     * (sprite is null).
     */
    private DrawBinding resolve(ResourceLocation texture) {
        if (texture != null) {
            TextureAtlasSprite sprite = UiTextureAtlasManager.resolve(texture);
            if (sprite != null) {
                return new DrawBinding(UiTextureAtlasManager.getAtlasLocation(), sprite);
            }
        }
        return new DrawBinding(texture, null);
    }

    /**
     * Begins a batched draw scope: binds the UI atlas once, subsequent atlas
     * draws only collect quads, {@code endBatch()} submits them in one draw.
     */
    public void beginBatch() {
        batch.clear();
        inBatch = true;
        bindAndPrepare(UiTextureAtlasManager.getAtlasLocation());
    }

    /**
     * Ends the batched draw scope and submits all collected quads in one draw.
     */
    public void endBatch() {
        if (!inBatch) {
            return;
        }
        inBatch = false;
        if (!batch.isEmpty()) {
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            for (BatchQuad q : batch) {
                GL11.glColor4f(1.0f, 1.0f, 1.0f, q.alpha);
                t.addVertexWithUV(q.x, q.y + q.h, 0.0D, q.u1, q.v2);
                t.addVertexWithUV(q.x + q.w, q.y + q.h, 0.0D, q.u2, q.v2);
                t.addVertexWithUV(q.x + q.w, q.y, 0.0D, q.u2, q.v1);
                t.addVertexWithUV(q.x, q.y, 0.0D, q.u1, q.v1);
            }
            t.draw();
            batch.clear();
        }
        cleanup();
    }

    /**
     * Non-atlas draw encountered during batch: flush collected atlas quads (one draw),
     * then let the draw proceed via its original path.
     */
    private void flushBatch() {
        boolean wasInBatch = inBatch;
        inBatch = false;
        if (!batch.isEmpty()) {
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            for (BatchQuad q : batch) {
                GL11.glColor4f(1.0f, 1.0f, 1.0f, q.alpha);
                t.addVertexWithUV(q.x, q.y + q.h, 0.0D, q.u1, q.v2);
                t.addVertexWithUV(q.x + q.w, q.y + q.h, 0.0D, q.u2, q.v2);
                t.addVertexWithUV(q.x + q.w, q.y, 0.0D, q.u2, q.v1);
                t.addVertexWithUV(q.x, q.y, 0.0D, q.u1, q.v1);
            }
            t.draw();
            batch.clear();
        }
        cleanup();
        inBatch = wasInBatch;
    }

    /**
     * Atlas sprite UV range mapping: normalized pixel coords [0,1] → sprite UV.
     */
    private float mapU(TextureAtlasSprite sprite, float u) {
        return sprite.getMinU() + (sprite.getMaxU() - sprite.getMinU()) * u;
    }

    private float mapV(TextureAtlasSprite sprite, float v) {
        return sprite.getMinV() + (sprite.getMaxV() - sprite.getMinV()) * v;
    }

    /**
     * Batch mode: collects a quad; non-batch mode: immediately addVertex to current Tessellator.
     * UV input is normalized pixels [0,1], mapped to atlas UV when sprite is non-null.
     */
    private void emitQuad(Tessellator t, int sx, int sy, int sw, int sh,
            float u1, float v1, float u2, float v2, float alpha,
            @Nullable TextureAtlasSprite sprite) {
        float uu1 = sprite != null ? mapU(sprite, u1) : u1;
        float uu2 = sprite != null ? mapU(sprite, u2) : u2;
        float vv1 = sprite != null ? mapV(sprite, v1) : v1;
        float vv2 = sprite != null ? mapV(sprite, v2) : v2;
        if (inBatch) {
            batch.add(new BatchQuad(sx, sy, sw, sh, uu1, vv1, uu2, vv2, alpha));
            return;
        }
        GL11.glColor4f(1.0f, 1.0f, 1.0f, alpha);
        t.addVertexWithUV(sx, sy + sh, 0.0D, uu1, vv2);
        t.addVertexWithUV(sx + sw, sy + sh, 0.0D, uu2, vv2);
        t.addVertexWithUV(sx + sw, sy, 0.0D, uu2, vv1);
        t.addVertexWithUV(sx, sy, 0.0D, uu1, vv1);
    }

    // ──── Strategy interface ────

    /**
     * Stretch strategy interface — implement to define custom stretching behaviour.
     */
    public interface StretchStrategy {
        /**
         * Draw the texture using this strategy.
         *
         * @param texture texture resource
         * @param x       screen X
         * @param y       screen Y
         * @param w       target width
         * @param h       target height
         */
        void draw(ResourceLocation texture, int x, int y, int w, int h);
    }

    /**
     * Stretch type enum, corresponds to the {@code type} field in mcmeta.
     */
    public enum StretchType {
        NINE_PATCH,
        THREE_PATCH,
        TILE,
        STATIC
    }

    // ──── Nine-patch (9-slice) ────

    /**
     * <p>
     * Nine-patch stretch — splits the texture into 9 regions: 4 fixed corners,
     * 4 tiled edges, and a tiled centre.
     * </p>
     *
     * @param texture texture resource
     * @param x       screen X
     * @param y       screen Y
     * @param w       target width
     * @param h       target height
     * @param edgeL   left edge width (texture pixels)
     * @param edgeT   top edge height (texture pixels)
     * @param edgeR   right edge width (texture pixels)
     * @param edgeB   bottom edge height (texture pixels)
     * @param texW    total texture width
     * @param texH    total texture height
     */
    public void drawNinePatch(ResourceLocation texture, int x, int y, int w, int h,
            int edgeL, int edgeT, int edgeR, int edgeB,
            int texW, int texH) {
        drawNinePatch(texture, x, y, w, h, edgeL, edgeT, edgeR, edgeB, texW, texH, false);
    }

    /**
     * Nine-patch stretch with explicit inner region control.
     * <p>
     * When {@code stretchInner} is {@code true}, the centre region is drawn as a single
     * stretched quad instead of tiled — aligns with 26.1.2 {@code NineSlice.stretchInner()}.
     * </p>
     *
     * @param stretchInner if {@code true}, stretch the centre region; if {@code false}, tile it
     */
    public void drawNinePatch(ResourceLocation texture, int x, int y, int w, int h,
            int edgeL, int edgeT, int edgeR, int edgeB,
            int texW, int texH, boolean stretchInner) {
        if (w <= 0 || h <= 0)
            return;

        int innerW = w - edgeL - edgeR;
        int innerH = h - edgeT - edgeB;
        int texInnerW = texW - edgeL - edgeR;
        int texInnerH = texH - edgeT - edgeB;

        if (innerW < 0 || innerH < 0) {
            // Target size smaller than edges — clamp right/bottom edges to fit
            if (w < edgeL + edgeR) {
                edgeR = Math.max(0, w - edgeL);
                innerW = 0;
            }
            if (h < edgeT + edgeB) {
                edgeB = Math.max(0, h - edgeT);
                innerH = 0;
            }
        }

        // [Render three-domain architecture] Atlas routing: catframe:gui textures resolve to atlas binding + sprite UV;
        // If in batch and non-atlas texture, flush collected quads first, then draw via original path.
        DrawBinding b = resolve(texture);
        if (inBatch && b.sprite == null) {
            flushBatch();
        }
        boolean batched = inBatch && b.sprite != null;
        if (!batched) {
            bindAndPrepare(b.bind);
        }
        Tessellator t = Tessellator.instance;
        if (!batched) {
            t.startDrawingQuads();
        }

        // Top-left corner
        emitQuad(t, x, y, edgeL, edgeT, 0, 0, (float) edgeL / texW, (float) edgeT / texH, 1.0F, b.sprite);
        // Top-right corner
        emitQuad(t, x + w - edgeR, y, edgeR, edgeT, (float) (texW - edgeR) / texW, 0, 1.0F, (float) edgeT / texH, 1.0F, b.sprite);
        // Bottom-left corner
        emitQuad(t, x, y + h - edgeB, edgeL, edgeB, 0, (float) (texH - edgeB) / texH, (float) edgeL / texW, 1.0F, 1.0F, b.sprite);
        // Bottom-right corner
        emitQuad(t, x + w - edgeR, y + h - edgeB, edgeR, edgeB,
                (float) (texW - edgeR) / texW, (float) (texH - edgeB) / texH, 1.0F, 1.0F, 1.0F, b.sprite);

        // Top edge (tiled horizontally)
        if (innerW > 0) {
            addTiledQuad(t, x + edgeL, y, innerW, edgeT, edgeL, 0, texInnerW, edgeT, texW, texH, b.sprite);
        }
        // Bottom edge (tiled horizontally)
        if (innerW > 0) {
            addTiledQuad(t, x + edgeL, y + h - edgeB, innerW, edgeB, edgeL, texH - edgeB, texInnerW, edgeB, texW, texH, b.sprite);
        }
        // Left edge (tiled vertically)
        if (innerH > 0) {
            addTiledQuad(t, x, y + edgeT, edgeL, innerH, 0, edgeT, edgeL, texInnerH, texW, texH, b.sprite);
        }
        // Right edge (tiled vertically)
        if (innerH > 0) {
            addTiledQuad(t, x + w - edgeR, y + edgeT, edgeR, innerH, texW - edgeR, edgeT, edgeR, texInnerH, texW, texH, b.sprite);
        }
        // Centre: stretch or tile depending on stretchInner flag
        if (innerW > 0 && innerH > 0) {
            if (stretchInner) {
                // Single stretched quad covering the entire centre region
                emitQuad(t, x + edgeL, y + edgeT, innerW, innerH,
                        (float) edgeL / texW, (float) edgeT / texH,
                        (float) (texW - edgeR) / texW, (float) (texH - edgeB) / texH,
                        1.0F, b.sprite);
            } else {
                addTiledQuad(t, x + edgeL, y + edgeT, innerW, innerH, edgeL, edgeT, texInnerW, texInnerH, texW, texH, b.sprite);
            }
        }

        if (!batched) {
            t.draw();
            cleanup();
        }
    }

    // ──── Two-end-fixed, middle-repeat (three-patch, horizontal) ────

    /**
     * <p>
     * Two-end-fixed middle-repeat — horizontally: left edgeL pixels fixed, right
     * edgeR pixels fixed, middle tileW pixels tiled.
     * </p>
     *
     * @param texture texture resource
     * @param x       screen X
     * @param y       screen Y
     * @param w       target width
     * @param h       target height
     * @param edgeL   left fixed width (texture pixels)
     * @param edgeR   right fixed width (texture pixels)
     * @param tileW   middle tile width (texture pixels)
     * @param texW    total texture width
     * @param texH    total texture height
     */
    public void drawFixedEndRepeat(ResourceLocation texture, int x, int y, int w, int h,
            int edgeL, int edgeR, int tileW,
            int texW, int texH) {
        if (w <= 0 || h <= 0)
            return;

        int middleW = w - edgeL - edgeR;
        if (middleW < 0) {
            // Target width smaller than edges — clamp right edge to fit
            edgeR = Math.max(0, w - edgeL);
            middleW = 0;
        }

        // [Render three-domain architecture] Atlas routing: same as drawNinePatch (flush non-atlas first in batch).
        DrawBinding b = resolve(texture);
        if (inBatch && b.sprite == null) {
            flushBatch();
        }
        boolean batched = inBatch && b.sprite != null;
        if (!batched) {
            bindAndPrepare(b.bind);
        }
        Tessellator t = Tessellator.instance;
        if (!batched) {
            t.startDrawingQuads();
        }

        // Left edge
        emitQuad(t, x, y, edgeL, h, 0, 0, (float) edgeL / texW, 1.0F, 1.0F, b.sprite);

        // Middle (tiled)
        if (middleW > 0 && tileW > 0) {
            addTiledQuad(t, x + edgeL, y, middleW, h, edgeL, 0, tileW, h, texW, texH, b.sprite);
        }

        // Right edge
        emitQuad(t, x + w - edgeR, y, edgeR, h, (float) (texW - edgeR) / texW, 0, 1.0F, 1.0F, 1.0F, b.sprite);

        if (!batched) {
            t.draw();
            cleanup();
        }
    }

    // ──── Static (integer-multiple upscale) ────

    /**
     * <p>
     * Static stretch — draws the whole texture (UV 0..1) scaled by an integer
     * factor over the target area.
     * </p>
     * <p>
     * The target size must be an integer multiple of the texture's original size
     * (e.g. a 16×16 texture may only draw 16×16, 32×32, 48×48…), guaranteeing
     * pixel-perfect upscaling; invalid sizes throw
     * {@link IllegalArgumentException}.
     * </p>
     *
     * @param texture texture resource
     * @param x       screen X
     * @param y       screen Y
     * @param w       target width (integer multiple of texW)
     * @param h       target height (integer multiple of texH)
     * @param texW    original texture width
     * @param texH    original texture height
     */
    public void drawStatic(ResourceLocation texture, int x, int y, int w, int h, int texW, int texH) {
        drawStatic(texture, x, y, w, h, texW, texH, 1.0F);
    }

    /**
     * Static stretch with alpha.
     *
     * @param alpha 0.0-1.0
     */
    public void drawStatic(ResourceLocation texture, int x, int y, int w, int h,
            int texW, int texH, float alpha) {
        if (w <= 0 || h <= 0)
            return;
        if (texW <= 0 || texH <= 0) {
            throw new IllegalArgumentException(
                    "Original texture size must be positive: " + texW + "x" + texH);
        }
        if (w % texW != 0 || h % texH != 0) {
            throw new IllegalArgumentException("Target size " + w + "x" + h
                    + " is not an integer multiple of texture size " + texW + "x" + texH);
        }

        // [Render three-domain architecture] Atlas routing: same as drawNinePatch (flush non-atlas first in batch).
        DrawBinding b = resolve(texture);
        if (inBatch && b.sprite == null) {
            flushBatch();
        }
        boolean batched = inBatch && b.sprite != null;
        if (!batched) {
            bindAndPrepare(b.bind, alpha);
        }
        Tessellator t = Tessellator.instance;
        if (!batched) {
            t.startDrawingQuads();
        }
        emitQuad(t, x, y, w, h, 0, 0, 1, 1, alpha, b.sprite);
        if (!batched) {
            t.draw();
            cleanup();
        }
    }

    // ──── General tiling ────

    /**
     * <p>
     * General tiling — tiles the texture in tileW×tileH pixel units across the
     * target area.
     * </p>
     *
     * @param texture texture resource
     * @param x       screen X
     * @param y       screen Y
     * @param w       target width
     * @param h       target height
     * @param tileW   tile width
     * @param tileH   tile height
     */
    public void drawTiled(ResourceLocation texture, int x, int y, int w, int h,
            int tileW, int tileH) {
        if (w <= 0 || h <= 0 || tileW <= 0 || tileH <= 0)
            return;

        // [Render three-domain architecture] Atlas routing: same as drawNinePatch (flush non-atlas first in batch).
        DrawBinding b = resolve(texture);
        if (inBatch && b.sprite == null) {
            flushBatch();
        }
        boolean batched = inBatch && b.sprite != null;
        if (!batched) {
            bindAndPrepare(b.bind);
        }
        Tessellator t = Tessellator.instance;
        if (!batched) {
            t.startDrawingQuads();
        }

        for (int offX = 0; offX < w; offX += tileW) {
            for (int offY = 0; offY < h; offY += tileH) {
                int drawW = Math.min(tileW, w - offX);
                int drawH = Math.min(tileH, h - offY);

                float u2 = (float) drawW / (float) tileW;
                float v2 = (float) drawH / (float) tileH;

                emitQuad(t, x + offX, y + offY, drawW, drawH, 0, 0, u2, v2, 1.0F, b.sprite);
            }
        }

        if (!batched) {
            t.draw();
            cleanup();
        }
    }

    // ──── Auto-draw from mcmeta ────

    /**
     * Draw a texture using parameters loaded from its {@code .mcmeta} file.
     * <p>
     * Falls back to the given type with hardcoded defaults if no metadata is found.
     * </p>
     *
     * @param texture      texture resource
     * @param x            screen X
     * @param y            screen Y
     * @param w            target width
     * @param h            target height
     * @param fallbackType fallback stretch type
     * @param fallbackW    fallback texture width
     * @param fallbackH    fallback texture height
     * @param fallbackL    fallback left edge
     * @param fallbackT    fallback top edge
     * @param fallbackR    fallback right edge
     * @param fallbackB    fallback bottom edge
     */
    public void drawAuto(ResourceLocation texture, int x, int y, int w, int h,
            StretchType fallbackType,
            int fallbackW, int fallbackH,
            int fallbackL, int fallbackT, int fallbackR, int fallbackB) {
        TextureStretchingMetadata meta = TextureStretchingMetadata.load(texture);

        if (meta != null) {
            switch (meta.getType()) {
                case NINE_PATCH:
                    drawNinePatch(texture, x, y, w, h,
                            meta.getEdgeLeft(), meta.getEdgeTop(),
                            meta.getEdgeRight(), meta.getEdgeBottom(),
                            meta.getDefaultWidth(), meta.getDefaultHeight(),
                            meta.isStretchInner());
                    return;
                case THREE_PATCH:
                    drawFixedEndRepeat(texture, x, y, w, h,
                            meta.getEdgeLeft(), meta.getEdgeRight(),
                            meta.getTileWidth(),
                            meta.getDefaultWidth(), meta.getDefaultHeight());
                    return;
                case TILE:
                    drawTiled(texture, x, y, w, h,
                            meta.getDefaultWidth(), meta.getDefaultHeight());
                    return;
                case STATIC:
                    drawStatic(texture, x, y, w, h,
                            meta.getDefaultWidth(), meta.getDefaultHeight());
                    return;
                default:
                    break;
            }
        }

        // Fallback with explicit type
        switch (fallbackType) {
            case THREE_PATCH:
                drawFixedEndRepeat(texture, x, y, w, h,
                        fallbackL, fallbackR,
                        fallbackW - fallbackL - fallbackR,
                        fallbackW, fallbackH);
                break;
            case TILE:
                drawTiled(texture, x, y, w, h, fallbackW, fallbackH);
                break;
            case STATIC:
                drawStatic(texture, x, y, w, h, fallbackW, fallbackH);
                break;
            case NINE_PATCH:
            default:
                drawNinePatch(texture, x, y, w, h,
                        fallbackL, fallbackT, fallbackR, fallbackB,
                        fallbackW, fallbackH);
                break;
        }
    }

    /**
     * Draw a texture using mcmeta metadata (nine-patch default fallback).
     * <p>
     * Convenience overload that assumes nine-patch with symmetric borders.
     * </p>
     */
    public void drawAutoNinePatch(ResourceLocation texture, int x, int y, int w, int h,
            int fallbackTexW, int fallbackTexH, int fallbackBorder) {
        drawAuto(texture, x, y, w, h,
                StretchType.NINE_PATCH,
                fallbackTexW, fallbackTexH,
                fallbackBorder, fallbackBorder, fallbackBorder, fallbackBorder);
    }

    /**
     * Draw a texture using mcmeta metadata (three-patch default fallback).
     * <p>
     * Convenience overload for horizontal three-patch with symmetric edges.
     * </p>
     */
    public void drawAutoThreePatch(ResourceLocation texture, int x, int y, int w, int h,
            int fallbackTexW, int fallbackTexH, int fallbackEdge) {
        drawAuto(texture, x, y, w, h,
                StretchType.THREE_PATCH,
                fallbackTexW, fallbackTexH,
                fallbackEdge, 0, fallbackEdge, 0);
    }

    // ──── Internal helpers ────

    /**
     * Bind texture and set up GL blend state.
     * <p>
     * If texture is null, skips binding (assumes texture already bound).
     * </p>
     */
    private void bindAndPrepare(ResourceLocation texture) {
        bindAndPrepare(texture, 1.0F);
    }

    private void bindAndPrepare(ResourceLocation texture, float alpha) {
        if (texture != null) {
            mc.getTextureManager().bindTexture(texture);
        }
        GL11.glColor4f(1.0f, 1.0f, 1.0f, alpha);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    /**
     * Restore GL state after drawing.
     */
    private void cleanup() {
        GL11.glDisable(GL11.GL_BLEND);
    }

    /**
     * Add a tiled textured quad — repeats the UV region across the screen area.
     */
    private void addTiledQuad(Tessellator t, int sx, int sy, int screenW, int screenH,
            float texU, float texV, float texTileW, float texTileH,
            int texW, int texH, @Nullable TextureAtlasSprite sprite) {
        for (int offX = 0; offX < screenW; offX += (int) texTileW) {
            for (int offY = 0; offY < screenH; offY += (int) texTileH) {
                int drawW = Math.min((int) texTileW, screenW - offX);
                int drawH = Math.min((int) texTileH, screenH - offY);

                emitQuad(t, sx + offX, sy + offY, drawW, drawH,
                        texU / texW, texV / texH,
                        (texU + drawW) / texW, (texV + drawH) / texH,
                        1.0F, sprite);
            }
        }
    }

    // ==================== Enchantment glint (single pass, driven per submit by pipeline) ====================

    /** Enchantment glint texture — consistent with the original {@code RenderItem.RES_ITEM_GLINT} */
    private static final ResourceLocation ENCHANTMENT_GLINT =
            new ResourceLocation("textures/misc/enchanted_item_glint.png");

    /**
     * Texture matrix UV scaling — aligns with 26.1.2 {@code GlintTexturingStateShard(8.0F)}.
     * Baked UVs are atlas coordinates (single sprite span ~0.03), flow pattern span is multiplied by 8
     * Equivalent in visual density to the original [0,1] UV × 0.125.
     */
    private static final float GLINT_UV_SCALE = 8.0F;

    /**
     * Single-cycle glint scroll amplitude (coordinate system before scale).
     * <p>
     * The texture matrix first {@code scale(GLINT_UV_SCALE)} then {@code translate(scroll)},
     * so the translation gets amplified by {@code GLINT_UV_SCALE}; we use {@code 1/GLINT_UV_SCALE}
     * to ensure each cycle scrolls exactly 1 texture unit (seamless loop at the end of the cycle),
     * matching the flow speed of the original 1.7.10 {@code ItemRenderer} (scale 0.125 × scroll 8.0 = 1.0/cycle).
     * Previously, just using amplitude 8.0 with scale 8 ended up making the glint 64× faster than intended (way too flickery).
     * Effective scroll per cycle = GLINT_UV_SCALE × amplitude = 1.0 texture unit,
     * matching vanilla glint flow speed (the old 8.0 amplitude ran 64× too fast).
     */
    private static final float GLINT_SCROLL_AMPLITUDE = 1.0F / GLINT_UV_SCALE;

    /**
     * Determine whether the submitted item needs to stack the enchantment glow effect.
     * <p>
     * Only applicable to item phases (GUI / hand-held / drop / display frame); block phases
     * (like BLOCK_WORLD) have no foil semantics.
     */
    public static boolean glintApplicable(RenderSubmit s) {
        return isItemGlintPhase(s.phase) && s.stack != null && hasFoil(s.stack);
    }

    /**
     * Determines whether an item should display the enchantment glint — corresponds to 26.1.2 {@code ItemStack.hasFoil()}.
     * <p>
     * Priority:
     * <ol>
     * <li>If it has the {@link DataComponents#ENCHANTMENT_GLINT} component, toggle according to the component value</li>
     * <li>Otherwise, use {@link ItemStack#hasEffect(int)} (default implementation is {@code isItemEnchanted()},
     * but items like golden apples override it as {@code damage > 0})</li>
     * </ol>
     */
    public static boolean hasFoil(ItemStack stack) {
        Boolean override = ItemStackComponents.get(stack).get(DataComponents.ENCHANTMENT_GLINT);
        if (override != null) {
            return override;
        }
        return stack.hasEffect(0);
    }

    /**
     * Render enchantment glint: replay the textured quad geometry of the submitted item (solidColor side quads
     * are skipped, keeping glint inside the opaque texel contour), and draw with the glint texture using two
     * layers of scrolling texture matrices stacked.
     * <p>
     * Background: Forge disables the original GUI glint in {@code RenderItem.renderItemAndEffectIntoGUI}
     * ({@code if (false && hasEffect()}), with the comment "modders must handle themselves"),
     * and custom {@code IItemRenderer} branches for dropped or held items also skip the original glint pass.
     * So for any items whose rendering is taken over by CatFrame, the enchantment glint must be drawn by this method.
     * <p>
     * Implementation aligns with two vanilla references:
     * <ul>
     * <li><b>1.7.10 {@code ItemRenderer} held item glint</b>: redraw the same geometry,
     * {@code GL_TEXTURE} matrix two-layer scrolling animation (periods 3000ms / 4873ms, rotation -50°/10°),
     * {@code glDepthFunc(GL_EQUAL)} to overlay precisely on model fragments with written depth,
     * {@code glBlendFunc(GL_SRC_COLOR, GL_ONE)} additive blending;</li>
     * <li><b>26.1.2 {@code GlintTexturingStateShard}</b>: glint sampling directly uses the mesh atlas UV,
     * enlarged via texture matrix (scale 8.0) to get the right streak span.</li>
     * </ul>
     * <p>
     * Call timing: after {@code FeatureRenderDispatcher} has drawn the normal pass for each submitted item,
     * but before {@code applyAfterPart()} — at this point, the beforePart state of the extension chain (like display matrix) is still valid,
     * and {@link QuadWriter#writeGlintQuads} replaying geometry can get vertex coordinates identical to the normal pass,
     * allowing {@code GL_EQUAL} depth testing.
     * <p>
     * GL state is fully protected via {@code glPushAttrib} (including texture bindings),
     * so the caller doesn’t need to rebind the atlas after this method returns.
     *
     * @param s The submitted item to render (must be checked via {@link #glintApplicable} first)
     * @param t Shared Tessellator instance
     */
    public static void renderEnchantmentGlint(RenderSubmit s, Tessellator t) {
        // ENABLE_BIT: depth/blend/lighting/alpha test bits; DEPTH_BUFFER_BIT: depthFunc + depthMask;
        // COLOR_BUFFER_BIT: blendFunc + alphaFunc; TEXTURE_BIT: texture binding; CURRENT_BIT: current color
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT);
        try {
            Minecraft.getMinecraft().getTextureManager().bindTexture(ENCHANTMENT_GLINT);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);

            // GL_EQUAL: only overlay on model fragments written in normal pass, glint precisely fits model contour
            GL11.glDepthFunc(GL11.GL_EQUAL);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            // Additive blend — matches original ItemRenderer held glint (OpenGlHelper.glBlendFunc(768, 1, ...))
            GL11.glBlendFunc(GL11.GL_SRC_COLOR, GL11.GL_ONE);

            // Two-layer scroll animation — periods / rotation aligned with 1.7.10 ItemRenderer held glint;
            // Scroll amplitude see GLINT_SCROLL_AMPLITUDE (1 texture unit per cycle, matches vanilla flow speed)
            GL11.glMatrixMode(GL11.GL_TEXTURE);
            for (int pass = 0; pass < 2; pass++) {
                GL11.glPushMatrix();
                GL11.glScalef(GLINT_UV_SCALE, GLINT_UV_SCALE, GLINT_UV_SCALE);
                if (pass == 0) {
                    float scroll = (float) (Minecraft.getSystemTime() % 3000L) / 3000.0F
                            * GLINT_SCROLL_AMPLITUDE;
                    GL11.glTranslatef(scroll, 0.0F, 0.0F);
                    GL11.glRotatef(-50.0F, 0.0F, 0.0F, 1.0F);
                } else {
                    float scroll = (float) (Minecraft.getSystemTime() % 4873L) / 4873.0F
                            * GLINT_SCROLL_AMPLITUDE;
                    GL11.glTranslatef(-scroll, 0.0F, 0.0F);
                    GL11.glRotatef(10.0F, 0.0F, 0.0F, 1.0F);
                }

                t.startDrawingQuads();
                QuadWriter.writeGlintQuads(s, t);
                t.draw();

                GL11.glPopMatrix();
            }
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
        } finally {
            GL11.glPopAttrib();
        }
    }

    /** Whether it is the rendering phase of an item holding an ItemStack (GUI / Handheld / Dropped / Display Frame). */
    private static boolean isItemGlintPhase(RenderPhase phase) {
        return phase != null
                && phase != RenderPhase.BLOCK_WORLD;
    }

    // ==================== Deferred state recording ====================

    /**
     * Pose stack applied to every state recorded from now on.
     * <p>Counterpart of 26.1.2 {@code GuiGraphicsExtractor.pose()}.</p>
     */
    public GuiPose pose() {
        return pose;
    }

    /**
     * Pushes a scissor region (GUI space) onto the scissor stack; the region follows the current
     * pose, exactly like 26.1.2 {@code enableScissor}.
     */
    public void enableScissor(int x0, int y0, int x1, int y1) {
        scissorStack.push(new ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformAxisAligned(pose));
    }

    /** Pops the innermost scissor region — counterpart of 26.1.2 {@code disableScissor}. */
    public void disableScissor() {
        scissorStack.pop();
    }

    /** Records a solid colour rectangle. */
    public void fill(int x0, int y0, int x1, int y1, int color) {
        fillGradient(x0, y0, x1, y1, color, color);
    }

    /** Records a vertical gradient rectangle ({@code color1} at the top edge, {@code color2} at the bottom). */
    public void fillGradient(int x0, int y0, int x1, int y1, int color1, int color2) {
        renderState.addElement(new ColoredRectangleRenderState(
                x0, y0, x1, y1, color1, color2, pose.copy(), scissorStack.peek()));
    }

    /** Records a textured blit with pixel-space UV origin, mirroring vanilla {@code drawTexturedModalRect}. */
    public void blit(ResourceLocation texture, int x, int y, float u, float v,
                     int width, int height, int textureWidth, int textureHeight) {
        blit(texture, x, y, u, v, width, height, textureWidth, textureHeight, 0xFFFFFFFF);
    }

    /** Records a tinted textured blit with pixel-space UV origin. */
    public void blit(ResourceLocation texture, int x, int y, float u, float v,
                     int width, int height, int textureWidth, int textureHeight, int color) {
        if (texture == null) {
            throw new IllegalArgumentException("Blit texture must not be null");
        }
        if (textureWidth <= 0 || textureHeight <= 0) {
            throw new IllegalArgumentException("Texture size must be positive: "
                    + textureWidth + "x" + textureHeight);
        }
        recordBlit(texture, x, y, x + width, y + height,
                u / textureWidth, (u + width) / textureWidth,
                v / textureHeight, (v + height) / textureHeight, color);
    }

    /**
     * Records a blit given already normalized UVs (0..1 inside the texture).
     * <p>Textures declared in the UI atlas are resolved to the atlas binding plus sprite UVs;
     * everything else keeps its own texture binding — the same routing the immediate draw methods use.</p>
     */
    private void recordBlit(ResourceLocation texture, float x0, float y0, float x1, float y1,
                            float u0, float u1, float v0, float v1, int color) {
        DrawBinding binding = resolve(texture);
        float uu0 = binding.sprite != null ? mapU(binding.sprite, u0) : u0;
        float uu1 = binding.sprite != null ? mapU(binding.sprite, u1) : u1;
        float vv0 = binding.sprite != null ? mapV(binding.sprite, v0) : v0;
        float vv1 = binding.sprite != null ? mapV(binding.sprite, v1) : v1;
        renderState.addElement(new BlitRenderState(GuiTextureRef.of(binding.bind),
                x0, y0, x1, y1, uu0, uu1, vv0, vv1, color, pose.copy(), scissorStack.peek()));
    }

    /** Records a text draw with drop shadow. */
    public void text(FontRenderer font, String str, int x, int y, int color) {
        text(font, str, x, y, color, true);
    }

    /** Records a text draw; the state is replayed through {@code FontRenderer} at flush time. */
    public void text(FontRenderer font, String str, int x, int y, int color, boolean shadow) {
        if (str == null || str.isEmpty()) {
            return;
        }
        renderState.addText(new TextRenderState(font, str, x, y, color, shadow,
                pose.copy(), scissorStack.peek()));
    }

    /**
     * Records a GUI item for the deferred pipeline.
     * <p>Items are drawn into the GUI item atlas by the renderer and then blitted as ordinary
     * quads; {@code oversized_in_gui} items keep the picture-in-picture path.</p>
     */
    public void addItemState(ItemStack stack, int x, int y) {
        if (stack == null || stack.getItem() == null) {
            return;
        }
        renderState.addItem(new ItemRenderState(stack, x, y, pose.copy(),
                ModelRegistry.isOversizedInGui(stack.getItem())));
    }

    // ==================== State access ====================

    /**
     * Gets the layered state collector.
     */
    public GuiRenderState getRenderState() {
        return renderState;
    }

    // ==================== Deferred Tooltip (mirrors 26.1.2 GuiGraphics.setTooltipForNextFrame) ====================

    /**
     * Set a simple text tooltip.
     */
    public void setTooltipForNextFrame(String text, int x, int y) {
        List<String> lines = new ArrayList<>();
        lines.add(text);
        setTooltipForNextFrame(lines, x, y);
    }

    /**
     * Set a multi-line text tooltip (using default positioner).
     */
    public void setTooltipForNextFrame(List<String> lines, int x, int y) {
        setTooltipForNextFrame(mc.fontRenderer, lines, DefaultTooltipPositioner.INSTANCE, x, y, false);
    }

    /**
     * Set a multi-line text tooltip (specifying positioner).
     */
    public void setTooltipForNextFrame(FontRenderer font, List<String> lines,
                                       ClientTooltipPositioner positioner,
                                       int xo, int yo, boolean replaceExisting) {
        setTooltipForNextFrame(font, lines, Optional.empty(), positioner, xo, yo, replaceExisting, null);
    }

    /**
     * Full-parameter tooltip setup.
     * <p>Mirrors 26.1.2 {@code setTooltipForNextFrame(Font, List, Optional, ClientTooltipPositioner, int, int, boolean, Identifier)}.</p>
     */
    public void setTooltipForNextFrame(
            FontRenderer font,
            List<String> lines,
            Optional<TooltipComponent> component,
            ClientTooltipPositioner positioner,
            int xo, int yo,
            boolean replaceExisting,
            @Nullable ResourceLocation style
    ) {
        List<ClientTooltipComponent> components = new ArrayList<>();
        for (String line : lines) {
            components.add(ClientTooltipComponent.create(line));
        }
        // Structured component inserted at line 2 position (line 1 if no text lines) — mirrors 26.1.2
        component.ifPresent(image -> components.add(components.isEmpty() ? 0 : 1, ClientTooltipComponent.create(image)));
        setTooltipForNextFrameInternal(font, components, xo, yo, positioner, style, replaceExisting);
    }

    /**
     * Set a multi-line text tooltip (with structured component, using default positioner).
     * <p>Mirrors 26.1.2 {@code setTooltipForNextFrame(Font, List, Optional, int, int)}.</p>
     */
    public void setTooltipForNextFrame(FontRenderer font, List<String> lines,
                                       Optional<TooltipComponent> component,
                                       int xo, int yo) {
        setTooltipForNextFrame(font, lines, component, xo, yo, null);
    }

    /**
     * Set a multi-line text tooltip (with structured component and style, using default positioner).
     * <p>Mirrors 26.1.2 {@code setTooltipForNextFrame(Font, List, Optional, int, int, Identifier)}.</p>
     */
    public void setTooltipForNextFrame(FontRenderer font, List<String> lines,
                                       Optional<TooltipComponent> component,
                                       int xo, int yo, @Nullable ResourceLocation style) {
        List<ClientTooltipComponent> components = new ArrayList<>();
        for (String line : lines) {
            components.add(ClientTooltipComponent.create(line));
        }
        // Structured component inserted at line 2 position (line 1 if no text lines) — mirrors 26.1.2
        component.ifPresent(image -> components.add(components.isEmpty() ? 0 : 1, ClientTooltipComponent.create(image)));
        setTooltipForNextFrameInternal(font, components, xo, yo, DefaultTooltipPositioner.INSTANCE, style, false);
    }

    /**
     * Set an item tooltip (using default positioner).
     * <p>Mirrors 26.1.2 {@code setTooltipForNextFrame(Font, ItemStack, int, int)}:
     * Text from {@link Screen#getTooltipFromItem}, image components from
     * {@link ItemTooltipImages}, style from {@link DataComponents#TOOLTIP_STYLE}.</p>
     */
    public void setTooltipForNextFrame(FontRenderer font, ItemStack stack, int xo, int yo) {
        String styleId = ItemStackComponents.get(stack).get(DataComponents.TOOLTIP_STYLE);
        setTooltipForNextFrame(font, Screen.getTooltipFromItem(this.mc, stack), ItemTooltipImages.get(stack),
                xo, yo, styleId != null ? new ResourceLocation(styleId) : null);
    }

    /**
     * Internal unified entry — mirrors 26.1.2 {@code setTooltipForNextFrameInternal()}.
     */
    private void setTooltipForNextFrameInternal(
            FontRenderer font,
            List<ClientTooltipComponent> components,
            int xo, int yo,
            ClientTooltipPositioner positioner,
            @Nullable ResourceLocation style,
            boolean replaceExisting
    ) {
        if (!components.isEmpty()) {
            if (this.deferredTooltip == null || replaceExisting) {
                this.deferredTooltip = () -> this.tooltip(font, components, xo, yo, positioner, style);
            }
        }
    }

    /**
     * Actually render tooltip — mirrors 26.1.2 {@code GuiGraphics.tooltip()}.
     * <p>
     * Calculate size → position → render background → render text → render images.
     */
    public void tooltip(
            FontRenderer font,
            List<ClientTooltipComponent> lines,
            int xo, int yo,
            ClientTooltipPositioner positioner,
            @Nullable ResourceLocation style
    ) {
        if (lines.isEmpty()) return;

        // Calculate tooltip size (same algorithm as 26.1.2)
        int textWidth = 0;
        int tempHeight = lines.size() == 1 ? -2 : 0;
        for (ClientTooltipComponent line : lines) {
            int lineWidth = line.getWidth(font);
            if (lineWidth > textWidth) textWidth = lineWidth;
            tempHeight += line.getHeight(font);
        }

        int w = textWidth;
        int h = tempHeight;

        // Get screen dimensions
        int screenWidth, screenHeight;
        if (mc.currentScreen != null) {
            screenWidth = mc.currentScreen.width;
            screenHeight = mc.currentScreen.height;
        } else {
            ScaledResolution res = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
            screenWidth = res.getScaledWidth();
            screenHeight = res.getScaledHeight();
        }

        // Position
        int[] pos = positioner.positionTooltip(screenWidth, screenHeight, xo, yo, w, h);
        int x = pos[0];
        int y = pos[1];

        // Save OpenGL state and render
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

        // Render background (with style support)
        TooltipRenderUtil.renderTooltipBackground(this, x, y, textWidth, tempHeight, style);

        // Render text lines
        int localY = y;
        for (int i = 0; i < lines.size(); i++) {
            ClientTooltipComponent line = lines.get(i);
            line.renderText(font, x, localY);
            localY += line.getHeight(font) + (i == 0 ? 2 : 0);
        }

        // Render image components
        localY = y;
        for (int i = 0; i < lines.size(); i++) {
            ClientTooltipComponent line = lines.get(i);
            line.renderImage(font, x, localY, w, h);
            localY += line.getHeight(font) + (i == 0 ? 2 : 0);
        }

        GL11.glPopAttrib();
    }

    // ==================== Deferred elements flush ====================

    /**
     * Flush deferred elements at end of frame — corresponds to 26.1.2
     * {@code GuiGraphics.extractDeferredElements()}.
     * <p>
     * Called at the end of screen rendering, drives the remaining deferred paths:
     * <ol>
     *   <li><b>PiP</b>: renders the content that requires deferred drawing — GUI entities and
     *       {@code oversized_in_gui} items, whose geometry must overflow its slot above everything
     *       drawn later in the frame.</li>
     *   <li><b>Tooltip</b>: rendered last in a new stratum, ensuring it's always on top.</li>
     * </ol>
     * Non-oversized item models are rendered immediately by {@link #item(ItemStack, int, int)} and
     * therefore never appear in the PiP queue.
     */
    public void extractDeferredElements() {
        try {
            // PiP: render 3D content that still requires deferred drawing
            flushPip();

            // Tooltip: always on top — rendered last in a new stratum
            if (this.deferredTooltip != null) {
                this.renderState.nextStratum();
                this.deferredTooltip.run();
                this.deferredTooltip = null;
            }
        } finally {
            this.frameActive = false;
        }
    }

    /**
     * Dispatches and drains the whole PiP queue (oversized GUI items, GUI entities).
     * <p>
     * Called by {@link #extractDeferredElements()} at the end of the frame — the only point where
     * every queued state is drawn at its intended layering. A draw that has to happen <b>earlier</b>
     * than the end of the frame uses {@link #flushOversizedGuiItems()} instead, so unrelated states
     * are never pulled ahead of their own layer.
     */
    public void flushPip() {
        for (PictureInPictureRenderState state : deferredPip) {
            dispatchPip(state);
        }
        deferredPip.clear();
    }

    /**
     * Dispatches and drains only the {@code oversized_in_gui} item states, leaving the GUI entity
     * states queued for {@link #flushPip()}.
     * <p>
     * Called before a vanilla tooltip is drawn: vanilla renders item tooltips inside
     * {@code drawScreen} ({@code GuiContainer.renderToolTip} → {@code GuiScreen.drawHoveringText}),
     * i.e. before the end-of-frame flush, so without this early drain the overflow of an oversized
     * item would paint over the tooltip. Entities deliberately keep their end-of-frame slot — moving
     * them here would change layering for any screen that combines an entity portrait with content
     * drawn later in the same frame.
     */
    public void flushOversizedGuiItems() {
        for (int i = 0; i < this.deferredPip.size(); ) {
            PictureInPictureRenderState state = this.deferredPip.get(i);
            if (state instanceof OversizedItemRenderState) {
                // Remove first: the queue must not still hold the state while it is being drawn
                this.deferredPip.remove(i);
                dispatchPip(state);
            } else {
                // Not ours — leave it in place and move on (do not skip the shifted neighbour)
                i++;
            }
        }
    }

    /**
     * Dispatch to PiP renderer based on runtime type of state.
     */
    @SuppressWarnings("unchecked")
    private void dispatchPip(PictureInPictureRenderState state) {
        PictureInPictureRenderer<PictureInPictureRenderState> renderer =
                (PictureInPictureRenderer<PictureInPictureRenderState>) pipDispatchTable.get(state.getClass());
        if (renderer != null) {
            renderer.prepare(state);
        }
    }

    /**
     * Reset state at frame start.
     */
    public void resetForNewFrame() {
        this.renderState.reset();
        this.deferredPip.clear();
        this.deferredTooltip = null;
        this.frameActive = true;
    }

    public static enum HoveredTextEffects {
        NONE(false, false),
        TOOLTIP_ONLY(true, false),
        TOOLTIP_AND_CURSOR(true, true);

        public final boolean allowTooltip;
        public final boolean allowCursorChanges;

        private HoveredTextEffects(final boolean allowTooltip, final boolean allowCursorChanges) {
            this.allowTooltip = allowTooltip;
            this.allowCursorChanges = allowCursorChanges;
        }

        public static GuiGraphicsExtractor.HoveredTextEffects notClickable(final boolean canTooltip) {
            return canTooltip ? TOOLTIP_ONLY : NONE;
        }
    }

    public static class ScissorStack {
        private final Deque<ScreenRectangle> stack = new ArrayDeque<>();

        private ScissorStack() {
        }

        public ScreenRectangle push(final ScreenRectangle rectangle) {
            ScreenRectangle lastRectangle = this.stack.peekLast();
            if (lastRectangle != null) {
                ScreenRectangle intersection = ObjectsUtil.requireNonNullElse(rectangle.intersection(lastRectangle), ScreenRectangle.empty());
                this.stack.addLast(intersection);
                return intersection;
            } else {
                this.stack.addLast(rectangle);
                return rectangle;
            }
        }

        @Nullable
        public ScreenRectangle pop() {
            if (this.stack.isEmpty()) {
                throw new IllegalStateException("Scissor stack underflow");
            } else {
                this.stack.removeLast();
                return this.stack.peekLast();
            }
        }

        @Nullable
        public ScreenRectangle peek() {
            return this.stack.peekLast();
        }

        public boolean containsPoint(final int x, final int y) {
            return this.stack.isEmpty() || (this.stack.peek()).containsPoint(x, y);
        }
    }
}
