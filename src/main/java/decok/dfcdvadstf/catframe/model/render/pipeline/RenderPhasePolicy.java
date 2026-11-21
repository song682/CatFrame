package decok.dfcdvadstf.catframe.model.render.pipeline;

import decok.dfcdvadstf.catframe.model.render.api.RenderPhase;

/**
 * Render-phase to GL-lighting-mode judgment (pipeline-internal, used together with the
 * extension chain).
 * <p>
 * The per-{@link RenderPhase} brightness policy that used to live here (GUI is always 255,
 * attached-item phases use the attached entity's position light, dropped items use the
 * entity's position light, blocks use the world's mixed brightness — semantics replicated bit
 * for bit, a stateless pure function) has been moved to the built-in extension
 * {@code LightPolicyExtension}, which is its only consumer besides the
 * {@link QuadWriter} chain-missing safety net; that class now owns the single brightness
 * computation so the block-phase branch is no longer duplicated.
 * <p>
 * The GL-lighting mode judgment ({@link #isItemGlLit}) stays here because it is a rendering
 * mode decision (not a brightness value) and is called directly on this class by
 * {@link FeatureRenderDispatcher} / {@link QuadWriter}.
 * <p>
 * Timing premise (the basis for write-time sampling semantics): item render paths
 * always submit within RenderDispatcher's beginScope/endScope, endScope triggers a
 * flush on the same call stack, and this occurs within the context window of
 * RenderJsonItemModel's attached (hand / head slot) / dropped entity context — the
 * entity/player context read during the flush (extension write phase) is the same as
 * during submission (GUI scene brightness is always 255, entity positions are frozen
 * within a frame).
 */
public final class RenderPhasePolicy {

    private RenderPhasePolicy() {
    }

    /**
     * Whether the render phase uses the GL_LIGHTING + per-face-normal item lighting
     * mode (plan B).
     * <p>
     * Semantic baseline = FeatureRenderDispatcher's original private
     * isItemGlLitPhase: not BLOCK_WORLD, not ITEM_GUI, not an attached phase (i.e.
     * dropped items / item frames) — these phases enable GL_NORMALIZE and the emitters
     * write normals per face, handing directional lighting to GL instead of baking it
     * into vertex colors; GUI and attached-item phases keep baked shading (attached
     * matching 1.7.10 ItemRenderer glDisable(GL_LIGHTING)).
     */
    public static boolean isItemGlLit(RenderPhase phase) {
        return phase != null && phase != RenderPhase.BLOCK_WORLD
                && phase != RenderPhase.ITEM_GUI && !phase.isAttachedItemPhase();
    }
}
