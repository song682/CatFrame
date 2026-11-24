package decok.dfcdvadstf.catframe.ui.components.toast;

import decok.dfcdvadstf.catframe.resources.TextureLocation;
import decok.dfcdvadstf.catframe.ui.GuiDrawing;
import decok.dfcdvadstf.catframe.ui.GuiGraphicsExtractor;
import decok.dfcdvadstf.catframe.ui.components.AbstractComponent;
import decok.dfcdvadstf.catframe.ui.util.TextureStretching;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;

/**
 * <p>
 * Base Toast implementation — extends {@link AbstractComponent} for common background
 * rendering and basic functionality.
 * </p>
 */
public abstract class BaseToast extends AbstractComponent implements Toast {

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
     * Icon drawn in the reserved left slot — a texture sprite, an item stack, or any custom
     * {@link ToastIcon}. Null = no icon slot and the content starts at {@link #CONTENT_INSET}.
     */
    @Nullable
    protected ToastIcon icon;

    /** Icon slot edge length (px) */
    protected int iconSize = ToastIcon.DEFAULT_SIZE;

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
     * Set the icon drawn in the reserved left slot. Accepts any {@link ToastIcon}; use
     * {@link #setIconTexture(ResourceLocation)} or {@link #setItemIcon(ItemStack)} for the two
     * built-in kinds.
     *
     * @param icon icon to draw, or null to drop the slot and reclaim its space
     * @return this instance for chaining
     */
    public BaseToast setIcon(@Nullable ToastIcon icon) {
        this.icon = icon;
        onLayoutChanged();
        return this;
    }

    /**
     * Set a texture (or {@code catframe:gui} atlas sprite) as the icon.
     *
     * @param texture icon texture, or null to drop the slot
     * @return this instance for chaining
     */
    public BaseToast setIconTexture(@Nullable ResourceLocation texture) {
        return setIcon(ToastIcon.of(texture));
    }

    /**
     * Set an item stack as the icon — drawn through the same GUI item pipeline (CatFrame models,
     * special renderers, vanilla fallback) as a container slot.
     *
     * @param stack icon item, or null to drop the slot
     * @return this instance for chaining
     */
    public BaseToast setItemIcon(@Nullable ItemStack stack) {
        return setIcon(ToastIcon.of(stack));
    }

    /**
     * Get the current icon.
     *
     * @return the icon, or null when no icon slot is reserved
     */
    @Nullable
    public ToastIcon getIcon() {
        return icon;
    }

    /**
     * Whether an icon slot is currently reserved.
     */
    public boolean hasIcon() {
        return icon != null;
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
        return icon != null ? ICON_PADDING + iconSize + ICON_GAP : CONTENT_INSET;
    }

    /**
     * Right inset, mirroring {@link #CONTENT_INSET}.
     */
    protected int getContentRight() {
        return CONTENT_INSET;
    }

    /**
     * Hook for subclasses that size themselves from their content: fired whenever the icon slot
     * changes ({@link #setIcon}, {@link #setIconSize}), so a self-sizing Toast can grow / shrink
     * instead of letting the icon overlap its text.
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
        renderBackground();
        renderIcon(graphics);

        renderContent(mc.fontRenderer, lastFullyVisibleForMs);
    }

    // ──── Icon rendering ────

    /**
     * Draw the icon in its reserved slot, vertically centred.
     * <p>Runs between the background and {@link #renderContent}, so every Toast gets the same icon
     * placement without subclass involvement.</p>
     */
    protected void renderIcon(GuiGraphicsExtractor graphics) {
        if (icon == null) {
            return;
        }
        icon.render(graphics, ICON_PADDING, (height - iconSize) / 2, iconSize);
    }

    // ──── Background rendering ────

    /**
     * Render the Toast background.
     * <p>Uses texture-based nine-patch when {@link #backgroundTexture} is set,
     * otherwise falls back to solid colour + border.</p>
     */
    protected void renderBackground() {
        if (backgroundTexture != null) {
            // Auto-load mcmeta, fallback to 4px border at 160x32
            TextureStretching.drawAutoNinePatch(backgroundTexture, 0, 0, width, height,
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
     * Draw a rectangle using the Tessellator.
     */
    protected void drawRect(int left, int top, int right, int bottom, int color) {
        GuiDrawing.drawRect(left, top, right, bottom, color);
    }

    // ──── Abstract content rendering ────

    /**
     * Render the Toast content (implemented by subclasses).
     *
     * @param fontRenderer      font renderer
     * @param fullyVisibleForMs fully visible duration
     */
    protected abstract void renderContent(FontRenderer fontRenderer, long fullyVisibleForMs);
}
