package decok.dfcdvadstf.catframe.model;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.model.render.UniformRenderPipeline;
import decok.dfcdvadstf.catframe.model.render.api.RenderPhase;
import decok.dfcdvadstf.catframe.model.render.extension.BlockDestroyExtension;
import decok.dfcdvadstf.catframe.model.render.pipeline.FeatureRenderDispatcher;
import decok.dfcdvadstf.catframe.model.render.pipeline.RenderCommandBuffers;
import decok.dfcdvadstf.catframe.model.render.pipeline.RenderSubmit;
import decok.dfcdvadstf.catframe.model.render.pipeline.RenderTypeRegistry;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;
import decok.dfcdvadstf.catframe.model.state.item.ItemStateModel;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

import javax.vecmath.Matrix4d;
import javax.vecmath.Vector3d;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Rendering dispatch extracted from {@link VanillaModelManager}.
 * <p>
 * Responsible for rendering blocks and items using the appropriate model
 * (registered BlockStateModel resolution, baked quads, etc.). Block geometry selection
 * itself lives in the registered {@link BlockStateModel} (the resident pipeline backed
 * by the {@code UnbakedRoot} roots); this class only submits what that pipeline resolves.
 */
@SideOnly(Side.CLIENT)
public class RenderDispatcher {

    public static boolean renderBlock(IBlockAccess world, int x, int y, int z, Block block, RenderBlocks renderer) {
        int metadata = world.getBlockMetadata(x, y, z);
        ResolvedModel rm = resolveBlockModel(world, x, y, z, block, metadata);
        if (rm == null) return false;
        UniformRenderPipeline.renderBlockQuads(rm.part, world, x, y, z, block, rm.rot,
                RenderPhase.BLOCK_WORLD, metadata, rm.blockstateProps);
        return true;
    }

    /**
     * Resolve block's world-rendering model (shared by {@link #renderBlock} and {@link #renderBlockDestroy}).
     * <p>
     * Single lane since the legacy {@code stateBlockData} dispatch paths were retired: the
     * registered {@link BlockStateModel} (the resident pipeline backed by the {@code UnbakedRoot}
     * roots) is the only geometry source. It owns variant/multipart selection, the repaired
     * {@code BlockstateView} semantics and the {@code builtin/missing} terminal fallback, so a
     * state whose key is missing from the blockstate file now renders MissingNo instead of the
     * former invisible-block behaviour. Blocks whose blockstate only exists in
     * {@code ModelManagerDataLoader.stateBlockData} receive a resident registration from
     * {@code VanillaModelManager.Baking#registerAllModels} (coverage sweep step 2b), so this
     * lookup covers every block the retired paths used to serve.
     *
     * @return resolution result (part + Y-axis rotation), null if the registered model yields nothing
     */
    private static ResolvedModel resolveBlockModel(IBlockAccess world, int x, int y, int z,
                                                   Block block, int metadata) {
        BlockStateModel stateModel = ModelRegistry.registeredBlockModels.get(block);
        if (stateModel != null) {
            BlockStateModel.CollectedPart collected = stateModel.collectPartsWithProps(world, x, y, z, metadata);
            BlockStateModelPart part = collected != null ? collected.part : null;
            if (part != null && !part.isEmpty()) {
                // Registered models carry no runtime Y rotation: blockstate "y"/uvlock are baked
                // into the cache key, and the former per-meta rotation / random-rotation side
                // tables were never populated by any caller.
                return new ResolvedModel(part, 0, collected.blockstateProps);
            }
        }

        return null;
    }

    /**
     * Renders the block's destroy decal overlay.
     * <p>
     * Reuses the exact model resolution of {@link #renderBlock}, but submits under
     * {@link RenderPhase#BLOCK_DESTROY} phase: directly calls
     * {@link FeatureRenderDispatcher#flushInline} (same inline semantics as BLOCK_WORLD,
     * writes vertices only), never goes through {@link RenderCommandBuffers#submit} —
     * that path for non-BLOCK_WORLD enters flushGroup (startDrawingQuads/draw/bindTexture),
     * corrupting the vanilla {@code RenderGlobal.drawBlockDamageTexture}'s established
     * startDrawingQuads batch context.
     * <p>
     * Destroy icon (destroy_stage_0~9) injected as IIcon into
     * {@link BlockDestroyExtension#setCurrentIcon}, overwritten to each quad by extension
     * chain during BLOCK_DESTROY phase; GL state (multiplicative blend 774/768, polygon
     * offset, alpha test) all managed by vanilla drawBlockDamageTexture, this method
     * only writes vertices.
     *
     * @param world       world
     * @param x           block X coordinate
     * @param y           block Y coordinate
     * @param z           block Z coordinate
     * @param block       block instance
     * @param destroyIcon current destroy phase IIcon (destroy_stage_0~9)
     */
    public static void renderBlockDestroy(IBlockAccess world, int x, int y, int z,
                                          Block block, IIcon destroyIcon) {
        int metadata = world.getBlockMetadata(x, y, z);
        ResolvedModel rm = resolveBlockModel(world, x, y, z, block, metadata);
        if (rm == null) return;
        // Destroy decal brightness handled entirely by BlockDestroyExtension (always full-bright 15728880, cracks visible in dark);
        // submit side passes no brightness (-1 semantics see RenderSubmit).
        RenderSubmit s = new RenderSubmit(RenderPhase.BLOCK_DESTROY, rm.part,
                RenderTypeRegistry.BLOCK_ATLAS_DESTROY, x, y, z, rm.rot,
                block, null, world, metadata, null, null, false, false,
                rm.blockstateProps, null);
        BlockDestroyExtension.setCurrentIcon(destroyIcon);
        try {
            FeatureRenderDispatcher.flushInline(s);
        } finally {
            BlockDestroyExtension.clearCurrentIcon();
        }
    }

    /**
     * Model resolution result: render part + Y-axis rotation + per-position blockstate
     * properties computed during matching (nullable).
     */
    private static final class ResolvedModel {
        final BlockStateModelPart part;
        final float rot;
        /** Blockstate properties constructed during matching (immutable view), null when no properties. */
        final Map<String, String> blockstateProps;

        ResolvedModel(BlockStateModelPart part, float rot, Map<String, String> blockstateProps) {
            this.part = part;
            this.rot = rot;
            this.blockstateProps = blockstateProps;
        }
    }

    /**
     * Build a variant key string from properties map.
     * Properties are sorted alphabetically and joined as "key1=val1,key2=val2".
     */
    public static String buildVariantKey(Map<String, String> properties) {
        if (properties.isEmpty()) return "normal";
        List<String> keys = new ArrayList<>(properties.keySet());
        Collections.sort(keys);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(keys.get(i)).append('=').append(properties.get(keys.get(i)));
        }
        return sb.toString();
    }

    /**
     * Render an item using its JSON model (GUI / inventory context).
     */
    public static void renderItem(ItemStack stack) {
        if (stack == null) return;
        Item item = stack.getItem();
        if (item == null) return;

        // --- Query registered item model (block items without items/{name}.json fall back to builtin/missing) ---
        ItemStateModel itemModel = ModelRegistry.getRegisteredItemModel(item);
        if (itemModel != null) {
            // Open render scope: item's multiple sub-models (dual-model/composite/multi-layer) accumulate in scope,
            // batch flush at endScope sorted by registry key (solid→translucent, single texture bind).
            RenderCommandBuffers.beginScope();
            try {
                itemModel.render(stack, RenderPhase.ITEM_GUI);
            } finally {
                RenderCommandBuffers.endScope();
            }
        }
    }

    /**
     * Legacy interface compat thin wrapper: no NBT context, extensions only see item+damage.
     */
    public static void renderItem(Item item, int damage) {
        if (item == null) return;
        renderItem(new ItemStack(item, 1, damage));
    }

    /**
     * Render item in Item Frame.
     * <p>
     * Called by {@code RenderItemInFrameEvent} handler,
     * uses {@link RenderPhase#ITEM_FIXED} phase,
     * corresponds to JSON model's {@code display.fixed} transform.
     * <p>
     * GL context already set up by {@code RenderItemFrame.func_82402_b}
     * with frame facing rotation and item rotation, this method only draws the model.
     * <p>
     * Aligned with modern {@code ItemFrameRenderer.submit()}:
     * renderer-side extra {@code scale(0.5)}, combined with display.fixed's scale(0.5)
     * gives net scale 0.25, close to vanilla 1.7.10 RenderItem.renderInFrame path's
     * scale(1.25)×scale(0.25)=0.3125.
     *
     * @param stack item stack in frame
     */
    public static void renderItemInFrame(ItemStack stack) {
        if (stack == null) return;
        Item item = stack.getItem();
        if (item == null) return;

        // --- Renderer-side pre-transform, aligned with modern ItemFrameRenderer.submit() + 1.7.10 RenderItem.doRender renderInFrame offset ---
        // Vanilla RenderItem.doRender when renderInFrame=true:
        //   T(0, 0.05, 0) × RY(-90) × S(1.25) × S(0.25) × T(-0.5)
        // CatFrame display.fixed: S(0.5) × T(-0.5)
        // Delta: T(0, 0.05, 0) × S(0.5) [ignore RY(-90), func_82402_b handles facing]
        Matrix4d framePreTransform = new Matrix4d();
        framePreTransform.setIdentity();

        // (1) T(0, 0.05, 0) — vanilla renderInFrame Y-axis offset
        Matrix4d t = new Matrix4d();
        t.setIdentity();
        t.setTranslation(new Vector3d(0, 0.15, 0));
        framePreTransform.mul(t);

        // (2) S(0.5) — renderer-side scale
        Matrix4d s = new Matrix4d();
        s.setIdentity();
        s.m00 = 0.5; s.m11 = 0.5; s.m22 = 0.5;
        framePreTransform.mul(s);

        // --- Query registered item model (block items without items/{name}.json fall back to builtin/missing) ---
        ItemStateModel itemModel = ModelRegistry.getRegisteredItemModel(item);
        if (itemModel != null) {
            RenderCommandBuffers.beginScope();
            try {
                itemModel.render(stack, RenderPhase.ITEM_FIXED, framePreTransform);
            } finally {
                RenderCommandBuffers.endScope();
            }
        }
    }
}
