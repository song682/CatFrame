package decok.dfcdvadstf.catframe.model;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.CatFrameConfig;
import decok.dfcdvadstf.catframe.model.state.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.BlockStateInheritance;
import decok.dfcdvadstf.catframe.model.state.IMetadataBlockstateRedirect;
import decok.dfcdvadstf.catframe.model.state.block.ResidentStateModel;
import decok.dfcdvadstf.catframe.utils.ResourceIds;
import net.minecraft.block.Block;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Unified block/item model registration facade (chainable API).
 * <p>
 * Centralizes the registration of "typed state definitions → resident block models",
 * replacing scattered {@code registerBlockstateRedirect} calls and manual model class instantiation.
 *
 * <h3>Usage</h3>
 * 
 * <pre>{@code
 * Models.register(Blocks.wool)
 *     .states(StateDefinitions colorDef)   // typed resident table
 *     .register();
 *
 * Models.register(Blocks.glass_pane)
 *     .states(paneDef)                     // connection flags + typed PANE updater
 *     .connectionMultipart()               // per-face merged baking
 *     .register();
 * }</pre>
 * <h3>Timing</h3>
 * {@link #register(Block)} only registers declarative {@link ModelSpec}s; actual blockstate JSON
 * materialization is deferred to {@link #materialize()} (invoked by
 * {@code VanillaModelManager.Baking.registerAllModels}
 * after blockstate loading completes).
 */
@SideOnly(Side.CLIENT)
public final class Models {

    private Models() {
    }

    /** preInit-registered specs (ordered for materialization traversal). */
    public static final Map<Block, ModelSpec> SPECS = new LinkedHashMap<>();

    /**
     * Start registering a block's model.
     *
     * @param block target block
     * @return chainable configurator
     */
    public static Spec register(Block block) {
        return new Spec(block);
    }

    /**
     * Start registering a block base class state definition fragment (automatic BlockState inheritance).
     * <p>
     * After registration, any block inheriting this base class automatically merges base properties /
     * MetaCodec / dynamic attributes at {@link Spec#register()}, no manual duplication needed.
     * Built-in vanilla base class table see {@code VanillaStateDefinitions.registerVanillaBaseClasses()}.
     *
     * @param clazz base class type (e.g. {@code BlockRotatedPillar.class})
     * @return chainable configurator
     */
    public static BlockStateInheritance.BaseSpec registerBase(Class<? extends Block> clazz) {
        return BlockStateInheritance.registerBase(clazz);
    }

    // ==================== Chainable configurator ====================

    public static final class Spec {
        private final ModelSpec spec;

        private Spec(Block block) {
            this.spec = new ModelSpec(block);
        }

        /** Set the typed resident state table (property-driven variant matching). */
        public Spec states(BlockStateDefinition<?> def) {
            spec.def = def;
            return this;
        }

        /** Set per-meta blockstate redirect (e.g. multi-file blocks split by color). */
        public Spec redirect(IMetadataBlockstateRedirect redirect, String namespace) {
            spec.redirect = redirect;
            spec.redirectNamespace = namespace;
            return this;
        }

        /** Enable pane connection multipart mode (per-face merged baking, isFullModel=false). */
        public Spec connectionMultipart() {
            spec.connectionMultipart = true;
            spec.fullModel = false;
            return this;
        }

        /** Complete registration: store in {@link #SPECS} and register typed state definition. */
        public void register() {
            // Auto inheritance: when no explicit typed def is set, merge base fragments
            // from the class hierarchy; materialize() retries for late-registered bases.
            applyInheritance(spec);
            SPECS.put(spec.block, spec);
            syncSpec(spec);
        }
    }

    // ==================== Materialization ====================

    /**
     * Apply inheritance resolution to spec (only fill unset fields; explicit config takes priority).
     * <p>
     * Inherited connectionMultipart and fullModel cannot distinguish "explicitly set" from "default",
     * so use conservative merge: base class enabling multipart / disabling fullModel overrides defaults,
     * reverse direction does not override.
     */
    private static void applyInherited(ModelSpec spec, BlockStateInheritance.Inherited inherited) {
        spec.def = inherited.def;
        if (spec.redirect == null && inherited.redirect != null) {
            spec.redirect = inherited.redirect;
            spec.redirectNamespace = inherited.redirectNamespace;
        }
        if (!spec.connectionMultipart && inherited.connectionMultipart) {
            spec.connectionMultipart = true;
            spec.fullModel = false;
        } else if (spec.fullModel && !inherited.fullModel) {
            spec.fullModel = false;
        }
    }

    /**
     * Single entry for the inheritance fallback: resolves the base-class chain for a spec that
     * carries no explicit typed definition and folds the fragments into it.
     * <p>
     * Shared by {@link Spec#register()} and {@link #materialize()} so the two paths cannot drift
     * apart; the materialize call site re-checks the table because base fragments may be declared
     * after {@code Spec.register()} ran.
     *
     * @return true when the inheritance table contributed fragments
     */
    private static boolean applyInheritance(ModelSpec spec) {
        if (spec.def != null) return false;
        BlockStateInheritance.Inherited inherited = BlockStateInheritance.resolve(spec.block);
        if (inherited == null) return false;
        applyInherited(spec, inherited);
        return true;
    }

    /**
     * Publish a spec's resolved fields into the global tables.
     * <p>
     * Both call paths go through the same null guards: an absent state definition or redirect
     * simply has nothing to register.
     */
    private static void syncSpec(ModelSpec spec) {
        if (spec.def != null) {
            ModelRegistry.registerStateDefinition(spec.block, spec.def);
        }
        // Register the redirect here as well: init()'s preload loop only walks
        // blockstateRedirects — without this, redirect targets (e.g. the 16
        // per-color stained glass panes) are never preloaded before the atlas
        // stitch, and lazy loads at render time are already too late.
        if (spec.redirect != null) {
            ModelManagerDataLoader.registerBlockstateRedirect(spec.block, spec.redirect);
        }
    }

    /**
     * Materialize all registered specs into resident block models.
     * <p>
     * Called after blockstate JSON loading completes ({@code registerAllModels}).
     * Registered model blocks are overridden with resident models.
     *
     * @return number of successfully materialized block models
     */
    public static int materialize() {
        int count = 0;
        for (ModelSpec spec : SPECS.values()) {
            // Fallback inheritance resolution: base fragments may be registered after Spec.register()
            // (e.g. mod preInit earlier than CatFrame's internal base class table), catch up here.
            if (applyInheritance(spec)) {
                syncSpec(spec);
                CatFrame.logger.info("Models: inherited state definition for {} from base class chain",
                        Block.blockRegistry.getNameForObject(spec.block));
            }
            Block block = spec.block;
            String[] segments = ResourceIds.split(ResourceIds.MINECRAFT,
                    Block.blockRegistry.getNameForObject(block));
            String namespace = segments[0];
            String name = segments[1];

            BlockstateJson bs = null;
            Map<String, BlockstateJson> nsMap = ModelManagerDataLoader.loadedBlockstates.get(namespace);
            if (nsMap != null && name != null)
                bs = nsMap.get(name);

            // Resident block model (redirect mode allows bs to be null). A state definition alone
            // does not provide geometry; registering it would make MixinRenderBlocks swallow the
            // vanilla render path and leave the block invisible.
            if (bs == null && spec.redirect == null) {
                CatFrame.logger.warn("Models: no blockstate JSON for {} ({}:{}); skipping resident model registration",
                        Block.blockRegistry.getNameForObject(block), namespace, name);
                continue;
            }

            ResidentStateModel model = spec.buildBlockModel(bs);
            ModelRegistry.registeredBlockModels.put(block, model);
            count++;
        }
        if (count > 0 && CatFrameConfig.shouldLogDebug()) {
            CatFrame.logger.info("Models: materialized {} resident block models", count);
        }
        return count;
    }
}
