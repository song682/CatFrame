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
import decok.dfcdvadstf.catframe.ui.render.GuiRenderer;
import decok.dfcdvadstf.catframe.ui.render.item.GuiItemAtlas;
import decok.dfcdvadstf.catframe.ui.render.pip.*;
import decok.dfcdvadstf.catframe.ui.render.state.BlitRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.ColoredRectangleRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.GuiElementRenderState;
import decok.dfcdvadstf.catframe.ui.render.state.GuiPose;
import decok.dfcdvadstf.catframe.ui.render.state.GuiRenderPipeline;
import decok.dfcdvadstf.catframe.ui.render.state.GuiTextureRef;
import decok.dfcdvadstf.catframe.ui.render.state.GuiVertexSink;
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
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderItem;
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
 * GUI rendering context — the 1.7.10 counterpart of 26.1.2 {@code GuiGraphicsExtractor}.
 * <p>
 * <b>Collection only.</b> Every draw method records a payload-carrying render state into
 * {@link GuiRenderState} together with the pose and scissor captured at the call site; no GL call
 * is issued here. {@link GuiRenderer} submits the collected frame in a single pass at the end of
 * the frame: batched 2D geometry through a vertex buffer, replayed text through the vanilla font
 * renderer, GUI items through the item atlas, and 3D content through the picture-in-picture
 * channels.
 *
 * <h3>Relationship with 26.1.2</h3>
 * <ul>
 * <li>pose stack → {@link GuiPose}, capturing a detached snapshot per state</li>
 * <li>{@code GuiItemRenderState} + {@code GuiItemAtlas} → {@link ItemRenderState} plus
 * {@code ui.render.item.GuiItemAtlas}</li>
 * <li>{@code GuiTextRenderState} → {@code TextRenderState}, replayed through {@code FontRenderer}
 * until a glyph-based text system replaces it</li>
 * <li>{@code RenderPipelines.GUI_ITEM} → item rendering still runs through the CatFrame model
 * pipeline, but now once per item into the atlas slot instead of per draw call</li>
 * <li>{@code PictureInPictureRenderState} → the same contract, collected into
 * {@link GuiRenderState} and drawn inside the frame pass</li>
 * </ul>
 *
 * <h3>Usage</h3>
 * <pre>{@code
 * GuiGraphicsExtractor gui = GuiGraphicsExtractor.getInstance();
 * gui.resetForNewFrame(); // Frame start (DrawScreenEvent.Pre)
 * gui.fill(...); gui.drawAutoNinePatch(...); gui.text(...); gui.item(stack, x, y);
 * gui.extractDeferredElements(); // Frame end (DrawScreenEvent.Post) — one render pass
 * }</pre>
 * <p>
 * {@code oversized_in_gui} items are the exception: their geometry has to overflow the 16x16 slot
 * above everything drawn later in the frame, so they are routed to the picture-in-picture channel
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

    /** Identity pose used by the immediate drawing helpers. */
    private static final GuiPose IDENTITY_POSE = new GuiPose();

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
     * Deferred frame renderer — the only place a recorded GUI frame touches GL.
     * <p>Shares the PiP dispatch table, so picture-in-picture states collected into
     * {@link #renderState} are drawn in the same pass as the batched 2D elements.</p>
     */
    private final GuiRenderer renderer;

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
        this.renderer = new GuiRenderer(pipDispatchTable, this::renderItemSlot);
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
     * Corresponds to 26.1.2 {@code GuiGraphics.item()}: the item is recorded as a state carrying the
     * slot transform captured at the call point, and drawn during the end-of-frame pass so that it
     * keeps its layer relative to the surrounding elements.
     * <p>
     * {@code oversized_in_gui=true} items leave through the PiP channel instead, so their geometry
     * can overflow the 16×16 slot above everything drawn later in the frame
     * (see {@link #deferOversizedGuiItem(ItemStack)}).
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

        boolean queuedForPip;
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, GUI_ITEM_Z);
            // Oversized items leave through the PiP channel
            queuedForPip = deferOversizedGuiItem(stack);
        } finally {
            GL11.glPopMatrix();
        }
        if (queuedForPip) return;

        recordItemDraw(stack, x, y);
    }

    /**
     * Records a vanilla item draw — items the CatFrame model pipeline does not own.
     * <p>
     * Replayed through {@code RenderItem} at flush time, so a non-CatFrame icon keeps its layer
     * relative to the surrounding elements instead of being painted during collection.
     * </p>
     */
    public void vanillaItem(ItemStack stack, int x, int y) {
        if (stack == null || stack.getItem() == null) return;
        recordItemDraw(stack, x, y);
    }

    /** Records (or, outside a frame, immediately draws) one GUI item. */
    private void recordItemDraw(ItemStack stack, int x, int y) {
        GuiPose snapshot = pose.copy();
        boolean vanilla = !ModelRegistry.hasItemModel(stack.getItem())
                && SpecialRenderRegistry.getProvider(stack.getItem()) == null;
        if (!this.frameActive) {
            // No end-of-frame pass on this path (draws outside a screen frame) — draw right here.
            drawItemAt(stack, snapshot, x, y, vanilla);
            return;
        }
        if (GuiItemAtlas.isSupported()) {
            // Atlas path: the renderer draws the item into a slot and blits it as an ordinary quad.
            renderState.addItem(new ItemRenderState(stack, x, y, snapshot, scissorStack.peek(), false));
            return;
        }
        // No framebuffer objects: keep the ordered replay so layering stays correct.
        renderState.addElement(new DeferredItemRenderState(
                stack, snapshot, x, y, vanilla, scissorStack.peek()));
    }

    /**
     * Draws one item into the current GUI item atlas slot.
     * <p>CatFrame-owned items go through the model pipeline, everything else through the vanilla
     * item renderer; the atlas projection already maps the draw onto a 16x16 slot.</p>
     */
    private void renderItemSlot(ItemStack stack) {
        if (ModelRegistry.hasItemModel(stack.getItem())
                || SpecialRenderRegistry.getProvider(stack.getItem()) != null) {
            drawItemModel(stack, null);
            return;
        }
        RenderHelper.enableGUIStandardItemLighting();
        try {
            RenderItem.getInstance().renderItemAndEffectIntoGUI(
                    mc.fontRenderer, mc.getTextureManager(), stack, 0, 0);
        } finally {
            RenderHelper.disableStandardItemLighting();
        }
    }

    /**
     * Immediately draws a GUI item with the current GL matrix.
     * <p>
     * <b>Bypasses the deferred pipeline</b> — intended for overlays that draw themselves with
     * vanilla immediate-mode calls (toasts), where the caller positions the slot through the GL
     * matrix. CatFrame-owned items go through the model pipeline, everything else through the
     * vanilla item renderer.
     * </p>
     */
    public void drawItemNow(ItemStack stack, int x, int y) {
        if (stack == null || stack.getItem() == null) return;
        boolean vanilla = !ModelRegistry.hasItemModel(stack.getItem())
                && SpecialRenderRegistry.getProvider(stack.getItem()) == null;
        drawItemAt(stack, IDENTITY_POSE, x, y, vanilla);
    }

    /**
     * Draws one item under {@code pose}, translated to the slot origin.
     * <p>The caller owns the GL state; only the modelview matrix is pushed here.</p>
     */
    private static void drawItemAt(ItemStack stack, GuiPose pose, int x, int y, boolean vanilla) {
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            pose.applyToModelView();
            GL11.glTranslatef(x, y, GUI_ITEM_Z);
            if (vanilla) {
                Minecraft mc = Minecraft.getMinecraft();
                RenderHelper.enableGUIStandardItemLighting();
                try {
                    RenderItem.getInstance().renderItemAndEffectIntoGUI(
                            mc.fontRenderer, mc.getTextureManager(), stack, 0, 0);
                } finally {
                    RenderHelper.disableStandardItemLighting();
                }
            } else {
                getInstance().drawItemModel(stack, null);
            }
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
        renderState.addPicturesInPictureState(new OversizedItemRenderState(stack, pose, bounds));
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

    /**
     * Immediately draws a filled rectangle with {@link GuiDrawing}.
     * <p>
     * <b>Bypasses the deferred pipeline</b> — the rectangle is painted while the frame is still being
     * collected and will therefore sit below every recorded element. Use {@link #fill(int, int, int, int, int)}
     * for anything that belongs to the frame.
     */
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
     * Deferred GUI item element — records the item together with the slot transform captured at the
     * call point and replays the model draw during the end-of-frame pass.
     * <p>
     * Interim element between the immediate item path and the GUI item atlas: it keeps items in the
     * same sorted element list as the surrounding quads, so item layering is decided by the state
     * tree instead of by draw order.
     * </p>
     */
    private static final class DeferredItemRenderState extends GuiElementRenderState {

        private final ItemStack stack;
        private final int x;
        private final int y;
        private final boolean vanilla;

        DeferredItemRenderState(ItemStack stack, GuiPose pose, int x, int y, boolean vanilla,
                                @Nullable ScreenRectangle scissorArea) {
            super(new ScreenRectangle(x, y, 16, 16).transformAxisAligned(pose), scissorArea, pose);
            this.stack = stack;
            this.x = x;
            this.y = y;
            this.vanilla = vanilla;
        }

        @Override
        public GuiRenderPipeline pipeline() {
            return GuiRenderPipeline.PIP;
        }

        @Nullable
        @Override
        public GuiTextureRef texture() {
            return null;
        }

        @Override
        public void buildVertices(GuiVertexSink sink) {
            // Replayed state — geometry comes from the item model inside replay().
        }

        @Override
        public boolean isReplayed() {
            return true;
        }

        @Override
        public void replay() {
            drawItemAt(stack, pose(), x, y, vanilla);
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
        renderState.addPicturesInPictureState(new GuiEntityRenderState(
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
     * Begins a batched draw scope.
     * <p>
     * Kept for API compatibility: batching is automatic now — the frame renderer groups every
     * recorded element sharing (pipeline, texture, scissor) into a single draw, so no manual scope
     * is required.
     * </p>
     */
    public void beginBatch() {
    }

    /**
     * Ends the batched draw scope started by {@link #beginBatch()}.
     * <p>Kept for API compatibility; see {@link #beginBatch()}.</p>
     */
    public void endBatch() {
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
     * Records a textured quad into the deferred frame.
     * <p>UV input is normalized pixels [0,1], mapped to atlas UV when the binding carries a sprite.</p>
     */
    private void recordQuad(DrawBinding binding, int sx, int sy, int sw, int sh,
                            float u1, float v1, float u2, float v2, float alpha) {
        if (binding.bind == null) {
            throw new IllegalArgumentException("Deferred GUI draw requires a texture");
        }
        float uu1 = binding.sprite != null ? mapU(binding.sprite, u1) : u1;
        float uu2 = binding.sprite != null ? mapU(binding.sprite, u2) : u2;
        float vv1 = binding.sprite != null ? mapV(binding.sprite, v1) : v1;
        float vv2 = binding.sprite != null ? mapV(binding.sprite, v2) : v2;
        int alphaByte = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));
        int color = (alphaByte << 24) | 0x00FFFFFF;
        renderState.addElement(new BlitRenderState(GuiTextureRef.of(binding.bind),
                sx, sy, sx + sw, sy + sh, uu1, uu2, vv1, vv2, color,
                pose.copy(), scissorStack.peek()));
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

    /** Receives one laid-out nine-patch slice with normalized UVs. */
    private interface SliceSink {
        void quad(int sx, int sy, int sw, int sh, float u0, float v0, float u1, float v1);
    }

    /**
     * Lays a nine-patch out into slices and hands each slice to {@code sink}.
     * <p>Single geometry source for the recording path and the legacy immediate path.</p>
     */
    private void layoutNinePatch(SliceSink sink, int x, int y, int w, int h,
                                 int edgeL, int edgeT, int edgeR, int edgeB,
                                 int texW, int texH, boolean stretchInner) {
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

        float uL = (float) edgeL / texW;
        float vT = (float) edgeT / texH;
        float uR = (float) (texW - edgeR) / texW;
        float vB = (float) (texH - edgeB) / texH;

        // Corners
        sink.quad(x, y, edgeL, edgeT, 0.0F, 0.0F, uL, vT);
        sink.quad(x + w - edgeR, y, edgeR, edgeT, uR, 0.0F, 1.0F, vT);
        sink.quad(x, y + h - edgeB, edgeL, edgeB, 0.0F, vB, uL, 1.0F);
        sink.quad(x + w - edgeR, y + h - edgeB, edgeR, edgeB, uR, vB, 1.0F, 1.0F);

        // Edges (tiled)
        if (innerW > 0) {
            tile(sink, x + edgeL, y, innerW, edgeT, uL, 0.0F, uR, vT, texInnerW, edgeT);
            tile(sink, x + edgeL, y + h - edgeB, innerW, edgeB, uL, vB, uR, 1.0F, texInnerW, edgeB);
        }
        if (innerH > 0) {
            tile(sink, x, y + edgeT, edgeL, innerH, 0.0F, vT, uL, vB, edgeL, texInnerH);
            tile(sink, x + w - edgeR, y + edgeT, edgeR, innerH, uR, vT, 1.0F, vB, edgeR, texInnerH);
        }
        // Centre: stretch or tile
        if (innerW > 0 && innerH > 0) {
            if (stretchInner) {
                sink.quad(x + edgeL, y + edgeT, innerW, innerH, uL, vT, uR, vB);
            } else {
                tile(sink, x + edgeL, y + edgeT, innerW, innerH, uL, vT, uR, vB, texInnerW, texInnerH);
            }
        }
    }

    /** Repeats a normalized UV region across a screen area. */
    private void tile(SliceSink sink, int sx, int sy, int screenW, int screenH,
                      float u0, float v0, float u1, float v1, int tileW, int tileH) {
        if (tileW <= 0 || tileH <= 0) {
            return;
        }
        float du = (u1 - u0) / tileW;
        float dv = (v1 - v0) / tileH;
        for (int offX = 0; offX < screenW; offX += tileW) {
            for (int offY = 0; offY < screenH; offY += tileH) {
                int drawW = Math.min(tileW, screenW - offX);
                int drawH = Math.min(tileH, screenH - offY);
                sink.quad(sx + offX, sy + offY, drawW, drawH,
                        u0, v0, u0 + drawW * du, v0 + drawH * dv);
            }
        }
    }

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

        DrawBinding b = resolve(texture);
        layoutNinePatch((sx, sy, sw, sh, u0, v0, u1, v1) ->
                        recordQuad(b, sx, sy, sw, sh, u0, v0, u1, v1, 1.0F),
                x, y, w, h, edgeL, edgeT, edgeR, edgeB, texW, texH, stretchInner);
    }

    /**
     * Immediately draws a nine-patch with the legacy immediate path.
     * <p>
     * <b>Bypasses the deferred pipeline</b> — used by overlays that draw themselves with vanilla
     * immediate-mode calls (toasts). Shares the slice layout with {@link #drawNinePatch}, so both
     * paths stay geometrically identical.
     * </p>
     */
    public void drawNinePatchNow(ResourceLocation texture, int x, int y, int w, int h,
                                 int edgeL, int edgeT, int edgeR, int edgeB,
                                 int texW, int texH, boolean stretchInner) {
        if (w <= 0 || h <= 0) {
            return;
        }
        DrawBinding b = resolve(texture);
        beginLegacyDraw(b);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        layoutNinePatch((sx, sy, sw, sh, u0, v0, u1, v1) ->
                        addLegacyQuad(t, b, sx, sy, sw, sh, u0, v0, u1, v1, 1.0F),
                x, y, w, h, edgeL, edgeT, edgeR, edgeB, texW, texH, stretchInner);
        t.draw();
        endLegacyDraw();
    }

    /**
     * Immediately draws a nine-patch using its {@code .mcmeta} stretching data, falling back to a
     * symmetric border when the texture declares none.
     * <p><b>Bypasses the deferred pipeline</b> — see {@link #drawNinePatchNow}.</p>
     */
    public void drawAutoNinePatchNow(ResourceLocation texture, int x, int y, int w, int h,
                                     int fallbackTexW, int fallbackTexH, int fallbackBorder) {
        TextureStretchingMetadata meta = TextureStretchingMetadata.load(texture);
        if (meta != null && meta.getType() == StretchType.NINE_PATCH) {
            drawNinePatchNow(texture, x, y, w, h,
                    meta.getEdgeLeft(), meta.getEdgeTop(), meta.getEdgeRight(), meta.getEdgeBottom(),
                    meta.getDefaultWidth(), meta.getDefaultHeight(), meta.isStretchInner());
            return;
        }
        drawNinePatchNow(texture, x, y, w, h,
                fallbackBorder, fallbackBorder, fallbackBorder, fallbackBorder,
                fallbackTexW, fallbackTexH, false);
    }

    /**
     * Immediately draws a whole texture over the target area.
     * <p><b>Bypasses the deferred pipeline</b> — see {@link #drawNinePatchNow}.</p>
     */
    public void drawStaticNow(ResourceLocation texture, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        DrawBinding b = resolve(texture);
        beginLegacyDraw(b);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        addLegacyQuad(t, b, x, y, w, h, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);
        t.draw();
        endLegacyDraw();
    }

    /** Saves GL state and binds the texture for a legacy immediate draw. */
    private void beginLegacyDraw(DrawBinding binding) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        if (binding.bind != null) {
            mc.getTextureManager().bindTexture(binding.bind);
        }
    }

    /** Restores the GL state saved by {@link #beginLegacyDraw}. */
    private void endLegacyDraw() {
        GL11.glPopAttrib();
    }

    /** Appends one textured quad to the running {@code Tessellator} batch. */
    private void addLegacyQuad(Tessellator t, DrawBinding binding, int sx, int sy, int sw, int sh,
                               float u0, float v0, float u1, float v1, float alpha) {
        float uu0 = binding.sprite != null ? mapU(binding.sprite, u0) : u0;
        float uu1 = binding.sprite != null ? mapU(binding.sprite, u1) : u1;
        float vv0 = binding.sprite != null ? mapV(binding.sprite, v0) : v0;
        float vv1 = binding.sprite != null ? mapV(binding.sprite, v1) : v1;
        GL11.glColor4f(1.0F, 1.0F, 1.0F, alpha);
        t.addVertexWithUV(sx, sy + sh, 0.0D, uu0, vv1);
        t.addVertexWithUV(sx + sw, sy + sh, 0.0D, uu1, vv1);
        t.addVertexWithUV(sx + sw, sy, 0.0D, uu1, vv0);
        t.addVertexWithUV(sx, sy, 0.0D, uu0, vv0);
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

        DrawBinding b = resolve(texture);

        // Left edge
        recordQuad(b, x, y, edgeL, h, 0, 0, (float) edgeL / texW, 1.0F, 1.0F);

        // Middle (tiled)
        if (middleW > 0 && tileW > 0) {
            recordTiledQuads(b, x + edgeL, y, middleW, h, edgeL, 0, tileW, h, texW, texH);
        }

        // Right edge
        recordQuad(b, x + w - edgeR, y, edgeR, h, (float) (texW - edgeR) / texW, 0, 1.0F, 1.0F, 1.0F);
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

        DrawBinding b = resolve(texture);
        recordQuad(b, x, y, w, h, 0, 0, 1, 1, alpha);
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

        DrawBinding b = resolve(texture);

        for (int offX = 0; offX < w; offX += tileW) {
            for (int offY = 0; offY < h; offY += tileH) {
                int drawW = Math.min(tileW, w - offX);
                int drawH = Math.min(tileH, h - offY);

                float u2 = (float) drawW / (float) tileW;
                float v2 = (float) drawH / (float) tileH;

                recordQuad(b, x + offX, y + offY, drawW, drawH, 0, 0, u2, v2, 1.0F);
            }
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
     * Records the tiled quads that repeat a UV region across the screen area.
     */
    private void recordTiledQuads(DrawBinding binding, int sx, int sy, int screenW, int screenH,
                                  float texU, float texV, float texTileW, float texTileH,
                                  int texW, int texH) {
        for (int offX = 0; offX < screenW; offX += (int) texTileW) {
            for (int offY = 0; offY < screenH; offY += (int) texTileH) {
                int drawW = Math.min((int) texTileW, screenW - offX);
                int drawH = Math.min((int) texTileH, screenH - offY);

                recordQuad(binding, sx + offX, sy + offY, drawW, drawH,
                        texU / texW, texV / texH,
                        (texU + drawW) / texW, (texV + drawH) / texH, 1.0F);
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
     * Records the tooltip into the current stratum — mirrors 26.1.2 {@code GuiGraphics.tooltip()}.
     * <p>
     * Calculate size → position → record background → record text → record images. No GL call is
     * issued here: the tooltip is collected into a new stratum by
     * {@link #extractDeferredElements()} and drawn by the frame renderer.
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

        // Background (with style support)
        TooltipRenderUtil.renderTooltipBackground(this, x, y, textWidth, tempHeight, style);

        // Text lines
        int localY = y;
        for (int i = 0; i < lines.size(); i++) {
            ClientTooltipComponent line = lines.get(i);
            line.extractText(this, font, x, localY);
            localY += line.getHeight(font) + (i == 0 ? 2 : 0);
        }

        // Image components
        localY = y;
        for (int i = 0; i < lines.size(); i++) {
            ClientTooltipComponent line = lines.get(i);
            line.extractImage(font, x, localY, w, h, this);
            localY += line.getHeight(font) + (i == 0 ? 2 : 0);
        }
    }

    // ==================== Deferred elements flush ====================

    /**
     * Flush deferred elements at end of frame — corresponds to 26.1.2
     * {@code GuiGraphics.extractDeferredElements()}.
     * <p>
     * Called at the end of screen rendering:
     * <ol>
     *   <li>the deferred <b>tooltip</b> is collected into a new stratum, so it always ends up on top;</li>
     *   <li>the whole collected frame — batched 2D elements, replayed text and picture-in-picture
     *       content — is submitted by {@link GuiRenderer} in a single pass.</li>
     * </ol>
     */
    public void extractDeferredElements() {
        try {
            // Tooltip: always on top — collected last in a new stratum
            if (this.deferredTooltip != null) {
                this.renderState.nextStratum();
                this.deferredTooltip.run();
                this.deferredTooltip = null;
            }
            this.renderer.render(this.renderState);
        } finally {
            // The frame is consumed: clearing it keeps a second flush (for example the barrier before
            // a legacy overlay) from drawing the same states twice.
            this.renderState.reset();
            this.frameActive = false;
        }
    }

    /**
     * Drains and draws only the {@code oversized_in_gui} item states, leaving every other
     * picture-in-picture state in the frame.
     * <p>
     * Called before a vanilla tooltip is drawn: vanilla renders item tooltips inside
     * {@code drawScreen} ({@code GuiContainer.renderToolTip} → {@code GuiScreen.drawHoveringText}),
     * i.e. before the end-of-frame pass, so without this early drain the overflow of an oversized
     * item would paint over the tooltip. GUI entities deliberately keep their end-of-frame slot —
     * moving them here would change layering for any screen that combines an entity portrait with
     * content drawn later in the same frame.
     */
    public void flushOversizedGuiItems() {
        for (PictureInPictureRenderState state : renderState.drainPicturesInPicture(
                pipState -> pipState instanceof OversizedItemRenderState)) {
            dispatchPip(state);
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
