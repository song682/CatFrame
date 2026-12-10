package decok.dfcdvadstf.catframe.model.render.extension;

import decok.dfcdvadstf.catframe.model.core.baking.JsonModelBake.BakedQuad;
import decok.dfcdvadstf.catframe.model.render.IModelRenderExtension;
import decok.dfcdvadstf.catframe.model.render.RenderJsonItemModel;
import decok.dfcdvadstf.catframe.model.render.api.RenderContext;
import decok.dfcdvadstf.catframe.model.render.api.RenderPhase;
import decok.dfcdvadstf.catframe.model.render.pipeline.RenderPhasePolicy;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import net.minecraft.world.IBlockAccess;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Built-in extension: phase-default brightness policy (light policy is centralized at the end
 * of the extension chain).
 * <p>
 * Takes over the original brightness resolution responsibility from the submission side
 * (UniformRenderPipeline / RenderDispatcher): the baseline brightness for each submit item
 * (GUI: always 255; held item: world light from the holder's position; dropped items and
 * item frames: world light from the entity's position; block-world AO-degenerate quads: block
 * mixed brightness) is written into {@link RenderContext#brightnessOverride} and consumed by
 * the emitter via {@link RenderContext#effectiveBrightness()}. The QuadWriter and submission
 * side no longer make any phase brightness decisions (DBF-oriented: policy moved to the
 * extension side).
 * <p>
 * <b>Relay protocol (why not compute directly in apply)</b>: Item-phase brightness is a
 * <b>per-submit-item constant</b> (shared by all quads in the same submission), whereas
 * {@code apply} runs per quad. Computing it in {@code apply} would repeat world-light lookups
 * N times for N quads of the same model. Therefore:
 * <ol>
 *   <li>{@code beforePart} (once per submit item) computes the item-phase brightness and stores
 *       it in a {@link ThreadLocal} (relay cache);</li>
 *   <li>{@code apply} (per quad) reads the cache and writes to
 *       {@code brightnessOverride} (integer assignment, no lookup);</li>
 *   <li>{@code afterPart} clears the cache (same cleanup protocol as GuiLightExtension to prevent
 *       cross-submit-item leakage).</li>
 * </ol>
 * ThreadLocal is used because the rendering path can enter from any thread (Beddium multithreaded
 * chunk compilation), and submit items alternate on the same thread (flushGroup:
 * beforePart→apply×N→afterPart); instance fields would overwrite each other (the extension chain
 * container's COW also requires extension instances to have no cross-thread shared mutable state).
 * <p>
 * <b>Phase branches</b>:
 * <ul>
 *   <li>Item phase (non-block, non-destroy) → write relay value in beforePart; if relay is
 *       missing (extreme edge path), do not write, fall back to ctx baseline;</li>
 *   <li>{@code BLOCK_WORLD} → only AO-degenerate quads ({@code aoBrightness[0] < 0}, non-vertex
 *       AO path) compute block mixed brightness on-the-fly (degenerate quads are few, cost
 *       negligible; overlaps with AOShadeExtension's {@code ambientOcclusion=false} branch are
 *       harmless); vertex-AO quads go through the aoBrightness channel from the emitter and do
 *       not pass through this extension;</li>
 *   <li>{@code BLOCK_DESTROY} → skip (block-destroy crack overlay full brightness is fully
 *       managed by BlockDestroyExtension).</li>
 * </ul>
 * Value source is {@link #baselineBrightness}, the single brightness computation of this class
 * (bit-for-bit semantic replica of the pre-migration QuadWriter branches; formerly hosted by
 * {@link RenderPhasePolicy}). Once this extension is
 * active, its override always takes precedence over {@code RenderSubmit.baselineBrightness}.
 * <p>
 * Built-in extension: the phase-default brightness policy, written into brightnessOverride per
 * quad from a beforePart-computed relay value.
 */
public final class LightPolicyExtension implements IModelRenderExtension {

    /** Full-bright packed brightness (sky=15, block=15). */
    private static final int FULL_BRIGHT = 15728880;

    /**
     * Relay cache for submit-item-level brightness computed in beforePart: null means this
     * submit item has no submit-level constant (block destroy / edge case skip), so apply
     * does not write override.
     */
    private final ThreadLocal<Integer> pending = new ThreadLocal<>();

    @Override
    public void beforePart(List<BakedQuad> allQuads, RenderPhase phase, BlockStateModelPart part) {
        if (isItemPhase(phase)) {
            // Item-phase brightness is a submit-level constant: GUI is always 255 (cheap);
            // held/dropped/item-frame brightness is determined inside baselineBrightness via
            // the Minecraft player singleton and RenderJsonItemModel's entity context (write-phase
            // flush and submit occur in the same entity context; see baselineBrightness).
            pending.set(baselineBrightness(phase, null, 0, 0, 0, null));
        } else {
            // BLOCK_WORLD / BLOCK_DESTROY / null: no submit-level constant (block brightness
            // requires coordinates and can only be computed per degenerate quad in apply;
            // destroy is fully managed by BlockDestroyExtension).
            pending.remove();
        }
    }

    @Override
    public void apply(RenderContext ctx) {
        if (ctx.phase == RenderPhase.BLOCK_WORLD) {
            // Vertex-AO quads (aoBrightness[0] >= 0) are consumed directly by the emitter
            // and do not go through this path; only degenerate/uncomputed quads need default
            // block brightness (same submit and same coordinates => same value; triggered only
            // in small quantities, equivalent to AOShadeExtension's ambientOcclusion=false branch).
            if (ctx.aoBrightness[0] < 0 && ctx.world != null && ctx.block != null) {
                ctx.brightnessOverride = baselineBrightness(
                        ctx.phase, ctx.world, ctx.x, ctx.y, ctx.z, ctx.block);
            }
            return;
        }
        if (!isItemPhase(ctx.phase)) {
            // BLOCK_DESTROY: block-destroy crack overlay full brightness is managed by
            // BlockDestroyExtension (constant 15728880).
            return;
        }
        Integer v = pending.get();
        if (v != null) {
            ctx.brightnessOverride = v;
        }
        // If pending is null (beforePart skipped due to edge case), do not write override;
        // brightness falls back to ctx baseline (QuadWriter's -1 fallback chain).
    }

    @Override
    public void afterPart() {
        pending.remove();
    }

    /**
     * Whether the render phase is an item render phase (not block world / not block destroy).
     * Unlike {@link RenderPhasePolicy#isItemGlLit}, GUI and held-item phases also require
     * default brightness (255 / holder light), so this is a full classification rather than a
     * GL lighting classification.
     */
    private static boolean isItemPhase(RenderPhase phase) {
        return phase != null
                && phase != RenderPhase.BLOCK_WORLD
                && phase != RenderPhase.BLOCK_DESTROY;
    }

    // ==================== Brightness computation (moved from RenderPhasePolicy) ====================

    /**
     * Resolves the base brightness for a render phase (packed sky&lt;&lt;20 | block&lt;&lt;4
     * format; the GUI phase uses 255 screen-light semantics).
     * <p>
     * Per-phase semantics (migrated from QuadWriter's original branches, bit for bit):
     * <ul>
     *   <li>{@code ITEM_GUI} → 255 (no ambient light in screen space, constant full-bright);</li>
     *   <li>attached phases ({@link RenderPhase#isAttachedItemPhase()}, hand / head slot) →
     *       world light at the attached entity's position: for the local player, the
     *       player-position light (matching 1.7.10 {@code ItemRenderer} semantics); for
     *       mobs / other players / snow golems, the attached entity's own light (matching
     *       the entity lightmap semantics of {@code RenderManager.renderEntityStatic});
     *       fully black when there is no external light, falling back to full-bright
     *       when context is missing;</li>
     *   <li>{@code BLOCK_WORLD} / {@code BLOCK_DESTROY} → the block position's world
     *       mixed brightness (falls back to 0 when there is no world context);</li>
     *   <li>remaining item phases (dropped items / item frames) → world light at the
     *       dropped-item entity's position (falls back to full-bright when there is no
     *       entity context, preserving the existing fallback behavior).</li>
     * </ul>
     * Stateless pure function: block phases are computed from the incoming
     * world/x/y/z/block arguments; item phases internally read the Minecraft player
     * singleton and the {@link RenderJsonItemModel} attached (hand / head slot) /
     * dropped entity context.
     *
     * @param phase the render phase
     * @param world world access (used by block phases; ignored by item phases)
     * @param x     block X (ignored by item phases)
     * @param y     block Y
     * @param z     block Z
     * @param block block instance (used by block phases)
     * @return packed brightness (15728880 = full-bright, 0 = fully black)
     */
    public static int baselineBrightness(RenderPhase phase,
                                         @Nullable IBlockAccess world, int x, int y, int z,
                                         @Nullable Block block) {
        // GUI: no ambient light in screen space, constant full-bright (matching 1.7.10 RenderItem GUI semantics)
        if (phase == RenderPhase.ITEM_GUI) {
            return 255;
        }
        if (phase != null && phase.isAttachedItemPhase()) {
            return holderBrightness();
        }
        if (phase == RenderPhase.BLOCK_WORLD || phase == RenderPhase.BLOCK_DESTROY) {
            // Block phase: original writeBlockQuads semantics — use mixed brightness
            // when there is a world context, otherwise 0. (Now computed on demand by
            // this extension for BLOCK_WORLD AO-degraded quads in apply;
            // BLOCK_DESTROY is superseded by the BlockDestroyExtension override, and
            // this path is only a fallback.)
            return (world != null && block != null)
                    ? block.getMixedBrightnessForBlock(world, x, y, z)
                    : 0;
        }
        // DROPPED_ITEM_GROUND / DROPPED_BLOCK_GROUND / ITEM_FIXED
        return droppedItemBrightness();
    }

    /**
     * Base brightness for attached-item phases (hand / head slot): the world light
     * (sky light + block light) at the position of the entity the item is attached to.
     * <p>
     * Two branches (matching 1.7.10's independent lighting semantics for the two kinds
     * of attached items):
     * <ul>
     *   <li><b>non-player attached entities</b> (mobs / other players / snow golems):
     *       the entity light at the attached entity's own position, matching the entity
     *       lightmap semantics of {@code RenderManager.renderEntityStatic}
     *       ({@code getBrightnessForRender}; burning entities are forced to full-bright)
     *       — the attached-entity context is provided by
     *       {@link RenderJsonItemModel#getCurrentHolderEntity()} within the attached
     *       render window. Fixes the mismatch where a mob's held item was rendered with
     *       the player's position light and looked oddly bright when viewed from afar:
     *       the item appeared highlighted while the mob was in shadow and the player in
     *       light, and only returned to "normal" after approaching;</li>
     *   <li><b>the local player</b> (first / third person / player helmet slot): the
     *       world light at the player's position, matching the
     *       {@code getLightBrightnessForSkyBlocks(player coords, 0)} semantics of
     *       {@code ItemRenderer.renderItemInFirstPerson} — returns 0 when there is no
     *       external light and the held item renders fully black; falls back to
     *       full-bright when the player or world context is missing.</li>
     * </ul>
     * Migrated from QuadWriter (DBF refactor: brightness policy moved out to submission
     * time).
     *
     * @return packed brightness (15728880 = full-bright, 0 = fully black)
     */
    private static int holderBrightness() {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = (mc != null) ? mc.thePlayer : null;

        // Non-player attached entities (mobs / other players / snow golems): the
        // entity's own lightmap semantics (attached-entity context within the render
        // window, see RenderJsonItemModel's attached entity window)
        EntityLivingBase holderEntity = RenderJsonItemModel.getCurrentHolderEntity();
        if (holderEntity != null && holderEntity != player) {
            if (holderEntity.worldObj == null) {
                // Abnormal window (entity has left the world): keep the full-bright fallback
                return FULL_BRIGHT;
            }
            // Matching RenderManager.renderEntityStatic: burning entities are forced to full-bright in the lightmap
            if (holderEntity.isBurning()) {
                return FULL_BRIGHT;
            }
            // partialTicks passed as 0: the vanilla implementation samples light by current tick coordinates and does not consume this parameter
            return holderEntity.getBrightnessForRender(0.0F);
        }

        // Local player (first / third person / player helmet slot): keep 1.7.10 ItemRenderer player-position light semantics
        if (player == null || player.worldObj == null) {
            return FULL_BRIGHT;
        }
        return player.worldObj.getLightBrightnessForSkyBlocks(
                MathHelper.floor_double(player.posX),
                MathHelper.floor_double(player.posY),
                MathHelper.floor_double(player.posZ), 0);
    }

    /**
     * Base brightness for dropped-item phases: the world light (sky light + block
     * light) at the dropped-item entity's position, isomorphic to the attached-item
     * {@link #holderBrightness()} — dropped items darken together with the environment
     * at night or in unlit places instead of staying constantly full-bright (fixing
     * "dropped items are highlighted relative to a dark environment and draw
     * attention"). The entity context is established by {@link RenderJsonItemModel}
     * during Forge ENTITY rendering (ForgeHooksClient.renderEntityItem passes the
     * EntityItem as data[1] to renderItem); with no entity context (custom calls not
     * going through the Forge dropped path) it falls back to full-bright, preserving
     * the existing fallback behavior. Migrated from QuadWriter (DBF refactor:
     * brightness policy moved out to submission time).
     *
     * @return packed brightness (15728880 = full-bright, 0 = fully black)
     */
    private static int droppedItemBrightness() {
        EntityItem e = RenderJsonItemModel.getCurrentDroppedEntity();
        if (e == null || e.worldObj == null) {
            return FULL_BRIGHT;
        }
        return e.worldObj.getLightBrightnessForSkyBlocks(
                MathHelper.floor_double(e.posX),
                MathHelper.floor_double(e.posY),
                MathHelper.floor_double(e.posZ), 0);
    }
}
