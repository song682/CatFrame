package decok.dfcdvadstf.catframe.model.impl;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.model.IItemStateProvider;
import decok.dfcdvadstf.catframe.model.VanillaModelManager;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;

import java.util.*;

/**
 * ModernItem — extended Item with one key feature over vanilla Item:
 *
 * <h3>Multi-layer texture rendering</h3>
 * Subclasses can specify any number (3+) of rendering passes via
 * {@link #setLayerCount(int)} / {@link #setLayerTextureNames(String...)}.
 * Vanilla only supports 1 or 2 passes; ModernItem supports N passes.
 * Each pass renders a separate full-brightness flat quad in the GUI.
 *
 * <h3>Model system compatibility</h3>
 * ModernItem is a plain {@link Item} subclass — it works transparently
 * with {@link VanillaModelManager} and the existing JSON model pipeline.
 * Which model to use per render stage is data, resolved from
 * {@code assets/<namespace>/items/<name>.json}; this class declares no model
 * and carries no rendering logic (the {@link IItemStateProvider} defaults
 * are left intact, so subclasses may override them when they need to).
 */
public class ModernItem extends Item implements IItemStateProvider {

    /**
     * Icons for each render layer, populated during {@link #registerIcons}.
     */
    @SideOnly(Side.CLIENT)
    protected IIcon[] layerIcons;

    /**
     * Texture name strings for each layer, set by subclasses before registration.
     */
    protected String[] layerIconNames;

    /**
     * Number of render passes (default 1).
     */
    protected int layerCount;

    // ==================== Constructors ====================

    public ModernItem() {
        this(1);
    }

    /**
     * @param layers number of render passes (≥ 1). Values &lt; 1 are clamped to 1.
     */
    public ModernItem(int layers) {
        this.layerCount = Math.max(1, layers);
        this.layerIcons = new IIcon[this.layerCount];
        this.layerIconNames = new String[this.layerCount];
        // Keep isFull3D = true. RenderJsonItemModel.computePreTransform() consumes it
        // in the
        // RenderBiped branch (EQUIPPED, non-player entity, non-ItemBlock): isFull3D
        // picks the
        // full3D counter-transform vs the 2D fallback. Player-held / item-frame /
        // dropped-item
        // phases never read it, so removing this looks safe but silently mis-positions
        // mob-held items.
        // Keep isFull3D = true: RenderJsonItemModel.computePreTransform() consumes it in
        // (third person, non-player entity, non-ItemBlock) depends on it to choose
        // Player-held / item-frame / dropped-item phases never read it — removing looks safe but silently mis-positions mob-held items.
        this.setFull3D();
    }

    // ==================== Layer configuration ====================

    /**
     * @return number of render passes (layers) this item uses.
     */
    public int getLayerCount() {
        return layerCount;
    }

    /**
     * Change the number of render passes at runtime.
     * Must be called <b>before</b> {@link #registerIcons} to have effect.
     */
    protected void setLayerCount(int layers) {
        if (layers < 1)
            layers = 1;
        this.layerCount = layers;
        this.layerIcons = new IIcon[this.layerCount];
        this.layerIconNames = new String[this.layerCount];
    }

    /**
     * Assign texture names for each layer and update the layer count.
     * Also forwards the first name to {@link #setTextureName(String)}
     * so vanilla tooling (e.g. missing-icon fallback) keeps working.
     *
     * @param names one texture name per layer, e.g.
     *              {@code "catframe:items/sword_blade", "catframe:items/sword_handle"}
     * @return this
     */
    public ModernItem setLayerTextureNames(String... names) {
        if (names == null || names.length == 0)
            return this;
        this.layerCount = names.length;
        this.layerIcons = new IIcon[this.layerCount];
        this.layerIconNames = names;
        this.setTextureName(names[0]); // compatibility with vanilla iconString
        return this;
    }

    // ==================== Vanilla Item overrides ====================

    @Override
    @SideOnly(Side.CLIENT)
    public boolean requiresMultipleRenderPasses() {
        return layerCount > 1;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderPasses(int metadata) {
        return layerCount;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIconFromDamageForRenderPass(int damage, int pass) {
        if (pass >= 0 && pass < layerIcons.length && layerIcons[pass] != null) {
            return layerIcons[pass];
        }
        return this.itemIcon;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(ItemStack stack, int pass) {
        if (pass >= 0 && pass < layerIcons.length && layerIcons[pass] != null) {
            return layerIcons[pass];
        }
        return this.itemIcon;
    }

    /**
     * Per-layer colour tint. Subclasses (e.g. dyed items) should override
     * this to return a different colour per pass. Default: opaque white.
     */
    @Override
    @SideOnly(Side.CLIENT)
    public int getColorFromItemStack(ItemStack stack, int pass) {
        return 0xFFFFFF;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister register) {
        for (int i = 0; i < layerCount; i++) {
            if (layerIconNames[i] != null && !layerIconNames[i].isEmpty()) {
                layerIcons[i] = register.registerIcon(layerIconNames[i]);
            }
        }
        // Keep vanilla itemIcon in sync with layer 0 for compatibility
        if (layerIcons[0] != null) {
            this.itemIcon = layerIcons[0];
        }
    }

    // ==================== Convenience ====================

    /**
     * Direct read access for a specific layer icon (client side only).
     */
    @SideOnly(Side.CLIENT)
    public IIcon getLayerIcon(int layer) {
        if (layer >= 0 && layer < layerIcons.length) {
            IIcon icon = layerIcons[layer];
            return icon != null ? icon : this.itemIcon;
        }
        return this.itemIcon;
    }

    // ==================== Creative tabs — multi-subtype support
    // ====================

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public void getSubItems(Item item, CreativeTabs tab, List list) {
        // Default: single sub-item. Subclasses with multiple damage values
        // should override this.
        list.add(new ItemStack(item, 1, 0));
    }
}
