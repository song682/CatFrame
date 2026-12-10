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
}
