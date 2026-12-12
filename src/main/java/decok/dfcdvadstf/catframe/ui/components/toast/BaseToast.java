package decok.dfcdvadstf.catframe.ui.components.toast;

import decok.dfcdvadstf.catframe.model.ModelRegistry;
import decok.dfcdvadstf.catframe.model.render.extension.special.SpecialRenderRegistry;
import decok.dfcdvadstf.catframe.resources.TextureLocation;
import decok.dfcdvadstf.catframe.ui.GuiDrawing;
import decok.dfcdvadstf.catframe.ui.GuiGraphicsExtractor;
import decok.dfcdvadstf.catframe.ui.components.AbstractWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;

/**
 * <p>
 * Base Toast implementation — extends {@link AbstractWidget} for common background
 * rendering and basic functionality.
 * </p>
 */
public abstract class BaseToast extends AbstractWidget implements Toast {

    /** Default display time (ms) */
    protected static final long DEFAULT_DISPLAY_TIME = 5000L;

    /** Background colour */
    protected static final int BACKGROUND_COLOR = 0xCC000000;

    /** Border colour */
    protected static final int BORDER_COLOR = 0xFF555555;

    /** Icon slot left inset (px) */
    protected static final int ICON_PADDING = 4;

    /** Gap between the icon slot and the content (px) */
    protected static final int ICON_GAP = 4;

    /** Plain content inset used when no icon is shown (px) */
    protected static final int CONTENT_INSET = 12;

    /** Default icon slot edge length (px) */
    private static final int DEFAULT_ICON_SIZE = 16;

    /** Edge length the GUI item pipelines draw at; larger slots are integer scalings of it. */
    private static final int UNIT_SIZE = 16;

    /** Default toast background texture */
    protected static final ResourceLocation DEFAULT_TOAST_TEXTURE =
            TextureLocation.set("catframe", "gui/sprites/toast/default").build();

    /**
     * Default slide-in sound — the {@code ui.toast.in} event of this mod's
     * {@code assets/catframe/sounds.json}.
     */
    protected static final ResourceLocation DEFAULT_SHOW_SOUND =
            new ResourceLocation("catframe", "ui.toast.in");

    /**
     * Default slide-out sound — the {@code ui.toast.out} event of this mod's
     * {@code assets/catframe/sounds.json}.
     */
    protected static final ResourceLocation DEFAULT_HIDE_SOUND =
            new ResourceLocation("catframe", "ui.toast.out");

    /**
     * Background texture for this toast. Null = use solid colour fallback.
     */
    protected ResourceLocation backgroundTexture = DEFAULT_TOAST_TEXTURE;

    /**
     * Texture (or {@code catframe:gui} atlas sprite) drawn in the reserved left slot.
     * Null = no texture icon; {@link #iconItem} then decides whether a slot is reserved at all.
     */
    @Nullable
    protected ResourceLocation iconTexture;

    /**
     * Item drawn in the reserved left slot. Mutually exclusive with {@link #iconTexture}:
     * {@link #setIconTexture} and {@link #setItemIcon} clear the other one.
     */
    @Nullable
    protected ItemStack iconItem;

    /** Icon slot edge length (px) */
    protected int iconSize = DEFAULT_ICON_SIZE;

    /** Minecraft instance */
    protected final Minecraft mc = Minecraft.getMinecraft();

    /** Current wanted visibility */
    protected Visibility wantedVisibility = Visibility.HIDE;

    /**
     * Slide-in sound. Defaults to {@link #DEFAULT_SHOW_SOUND}; null = silent.
     */
    protected ResourceLocation showSound = DEFAULT_SHOW_SOUND;

    /**
     * Slide-out sound. Defaults to {@link #DEFAULT_HIDE_SOUND}; null = silent.
     */
    protected ResourceLocation hideSound = DEFAULT_HIDE_SOUND;

    /** Slide-in corner */
    protected ToastCorner corner = ToastCorner.TOP_RIGHT;

    /** Last fully-visible duration from update() */
    private long lastFullyVisibleForMs;

    // ──── Texture API ────

    /**
     * Set the background texture for this Toast.
     *
     * @param texture background texture ResourceLocation, or null to use solid colour fallback
     * @return this instance for chaining
     */
    public BaseToast setBackgroundTexture(ResourceLocation texture) {
        this.backgroundTexture = texture;
        return this;
    }

    /**
     * Get the current background texture.
     */
    public ResourceLocation getBackgroundTexture() {
        return backgroundTexture;
    }

    // ──── Icon API ────

    /**
     * Set a texture (or {@code catframe:gui} atlas sprite) as the icon. Clears any item icon.
     *
     * @param texture icon texture, or null to drop the slot
     * @return this instance for chaining
     */
    public BaseToast setIconTexture(@Nullable ResourceLocation texture) {
        this.iconTexture = texture;
        this.iconItem = null;
        onLayoutChanged();
        return this;
    }

    /**
     * Set an item stack as the icon — drawn through the same GUI item pipeline (CatFrame models,
     * special renderers, vanilla fallback) as a container slot. Clears any texture icon.
     *
     * @param stack icon item, or null to drop the slot
     * @return this instance for chaining
     */
    public BaseToast setItemIcon(@Nullable ItemStack stack) {
        this.iconItem = stack;
        this.iconTexture = null;
        onLayoutChanged();
        return this;
    }

    /**
     * Get the current icon texture.
     *
     * @return the texture, or null when the slot holds an item or nothing
     */
    @Nullable
    public ResourceLocation getIconTexture() {
        return iconTexture;
    }

    /**
     * Get the current icon item.
     *
     * @return the item stack, or null when the slot holds a texture or nothing
     */
    @Nullable
    public ItemStack getIconItem() {
        return iconItem;
    }

    /**
     * Whether an icon slot is currently reserved.
     */
    public boolean hasIcon() {
        return iconTexture != null || iconItem != null;
    }

    /**
     * Set the icon slot edge length.
     *
     * @param size edge length in GUI pixels, must be positive
     * @return this instance for chaining
     */
    public BaseToast setIconSize(int size) {
        if (size <= 0) {
            throw new IllegalArgumentException("Icon size must be positive: " + size);
        }
        this.iconSize = size;
        onLayoutChanged();
        return this;
    }

    /**
     * Get the icon slot edge length.
     */
    public int getIconSize() {
        return iconSize;
    }

    // ──── Layout ────

    /**
     * Left edge of the content area: {@link #CONTENT_INSET} normally, pushed right past the icon
     * slot when an icon is set.
     */
    protected int getContentLeft() {
        return hasIcon() ? ICON_PADDING + iconSize + ICON_GAP : CONTENT_INSET;
    }

    /**
     * Right inset, mirroring {@link #CONTENT_INSET}.
     */
    protected int getContentRight() {
        return CONTENT_INSET;
    }

    /**
     * Hook for subclasses that size themselves from their content: fired whenever the icon slot
     * changes ({@link #setIconTexture}, {@link #setItemIcon}, {@link #setIconSize}), so a
     * self-sizing Toast can grow / shrink instead of letting the icon overlap its text.
     */
    protected void onLayoutChanged() {
    }

    // ──── Sound API ────

    /**
     * Set the sound played when this Toast slides in.
     *
     * @param sound sound ResourceLocation, or null for silence
     * @return this instance for chaining
     */
    public BaseToast setShowSound(ResourceLocation sound) {
        this.showSound = sound;
        return this;
    }

    /**
     * Set the sound played when this Toast slides out.
     *
     * @param sound sound ResourceLocation, or null for silence
     * @return this instance for chaining
     */
    public BaseToast setHideSound(ResourceLocation sound) {
        this.hideSound = sound;
        return this;
    }

    @Override
    public ResourceLocation getShowSound() {
        return showSound;
    }

    @Override
    public ResourceLocation getHideSound() {
        return hideSound;
    }

    // ──── Corner API ────

    /**
     * Set the screen corner this Toast slides in from and stacks at.
     *
     * @param corner the corner; null falls back to {@link ToastCorner#TOP_RIGHT}
     * @return this instance for chaining
     */
    public BaseToast setCorner(ToastCorner corner) {
        this.corner = corner != null ? corner : ToastCorner.TOP_RIGHT;
        return this;
    }

    @Override
    public ToastCorner getCorner() {
        return corner;
    }

    // ──── Constructors ────

    public BaseToast() {
        this.width = DEFAULT_WIDTH;
        this.height = SLOT_HEIGHT;
    }

    public BaseToast(int x, int y, int width, int height) {
        super(x, y, width, height);
    }

    // ──── Toast interface ────

    @Override
    public Visibility getWantedVisibility() {
        return wantedVisibility;
    }

    @Override
    public void update(ToastManager manager, long fullyVisibleForMs) {
        this.lastFullyVisibleForMs = fullyVisibleForMs;
    }

    /**
     * Draws the Toast background and content — the visibility check is already
     * handled by {@link #extractRenderState}.
     */
    @Override
    protected void renderWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        renderBackground(graphics);
        renderIcon(graphics);

        renderContent(mc.fontRenderer, lastFullyVisibleForMs);
    }

    // ──── Icon rendering ────

    /**
     * Draw the icon in its reserved slot, vertically centred.
     * <p>Runs between the background and {@link #renderContent}, so every Toast gets the same icon
     * placement without subclass involvement.</p>
     * <p>
     * A texture icon is stretched over the whole slot; {@link GuiGraphicsExtractor#drawStatic}
     * resolves the atlas UVs itself, so an atlas re-stitch / resource-pack theme swap is picked up
     * on the next frame without touching the Toast.
     * </p>
     * <p>
     * An item icon is drawn through {@link GuiGraphicsExtractor#drawItemNow(ItemStack, int, int)}
     * when the CatFrame model pipeline owns the item, so an {@code oversized_in_gui} item overflows
     * the icon slot exactly like it does in a container slot. Everything else falls back to the
     * vanilla icon renderer — that pipeline is what draws non-CatFrame items everywhere else in the
     * GUI, and the toast must show them too. Both pipelines draw at the fixed {@value #UNIT_SIZE}×
     * {@value #UNIT_SIZE} GUI slot, so a larger icon slot is realised with a modelview scale around
     * the slot origin (both pipelines honour the live matrix).
     * </p>
     */
    protected void renderIcon(GuiGraphicsExtractor graphics) {
        int y = (height - iconSize) / 2;

        if (iconTexture != null) {
            if (iconSize > 0) {
                graphics.drawStaticNow(iconTexture, ICON_PADDING, y, iconSize, iconSize);
            }
            return;
        }

        if (iconItem == null || iconSize <= 0 || iconItem.getItem() == null) {
            return;
        }

        float scale = (float) iconSize / UNIT_SIZE;
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(ICON_PADDING, y, 0.0F);
            GL11.glScalef(scale, scale, 1.0F);

            if (ModelRegistry.hasItemModel(iconItem.getItem())
                    || SpecialRenderRegistry.getProvider(iconItem.getItem()) != null) {
                graphics.drawItemNow(iconItem, 0, 0);
                return;
            }

            RenderHelper.enableGUIStandardItemLighting();
            RenderItem.getInstance().renderItemAndEffectIntoGUI(
                    mc.fontRenderer, mc.getTextureManager(), iconItem, 0, 0);
            RenderHelper.disableStandardItemLighting();
        } finally {
            GL11.glPopMatrix();
        }
    }

    // ──── Background rendering ────

    /**
     * Render the Toast background.
     * <p>Uses texture-based nine-patch when {@link #backgroundTexture} is set,
     * otherwise falls back to solid colour + border.</p>
     */
    protected void renderBackground(GuiGraphicsExtractor graphics) {
        if (backgroundTexture != null) {
            // Auto-load mcmeta, fallback to 4px border at 160x32
            graphics.drawAutoNinePatchNow(backgroundTexture, 0, 0, width, height,
                    DEFAULT_WIDTH, SLOT_HEIGHT, 4);
        } else {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

            drawRect(0, 0, width, height, BACKGROUND_COLOR);
            drawBorder();

            GL11.glDisable(GL11.GL_BLEND);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
        }
    }

    /**
     * Draw the border lines.
     */
    protected void drawBorder() {
        int borderColor = BORDER_COLOR;
        drawRect(0, 0, width, 1, borderColor);                     // top
        drawRect(0, height - 1, width, height, borderColor);       // bottom
        drawRect(0, 0, 1, height, borderColor);                    // left
        drawRect(width - 1, 0, width, height, borderColor);        // right
    }

    /**
     * Draw a filled rectangle with the legacy immediate path.
     */
    protected void drawRect(int left, int top, int right, int bottom, int color) {
        GuiDrawing.drawRect(left, top, right, bottom, color);
    }

    // ──── Abstract content rendering ────

    /**
     * Draw the Toast content (implemented by subclasses).
     *
     * @param fontRenderer      font renderer
     * @param fullyVisibleForMs fully visible duration
     */
    protected abstract void renderContent(FontRenderer fontRenderer, long fullyVisibleForMs);
}
