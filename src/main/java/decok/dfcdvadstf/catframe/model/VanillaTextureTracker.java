package decok.dfcdvadstf.catframe.model;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.model.core.AtlasPixelCache;
import decok.dfcdvadstf.catframe.model.core.ModelJson;
import decok.dfcdvadstf.catframe.model.core.ModelResolver;
import decok.dfcdvadstf.catframe.model.core.async.AsyncBakePipeline;
import decok.dfcdvadstf.catframe.model.state.block.BlockstateJson;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;
import decok.dfcdvadstf.catframe.model.state.block.unbaked.BlockstateUnbaked;
import decok.dfcdvadstf.catframe.model.state.item.ItemStateNode;
import decok.dfcdvadstf.catframe.utils.ResourceIds;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.IIcon;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Texture tracking and management extracted from {@link VanillaModelManager}.
 * <p>
 * Responsible for collecting texture paths from models/blockstates during loading,
 * registering them with the appropriate texture atlas, and stitching post-processing.
 */
@SideOnly(Side.CLIENT)
public class VanillaTextureTracker {

    // ==================== Texture tracking registry ====================

    /**
     * Vanilla atlas registration/lookup key: plain 1.7.10 base-path key transform
     * (strips namespace and {@code blocks/}/{@code items/} singular prefixes).
     * <p>
     * Only serves vanilla atlas (TextureMap) paths — 1.7.10 vanilla key semantics
     * is basePath (e.g. {@code minecraft:blocks/ladder} → {@code ladder}); CatFrame
     * data-driven atlas keys are full texture paths, managed independently by
     * {@code AtlasManager}, unrelated to this method.
     *
     * <p>[Hot Update rollback] Key strategy convergence: namespace stripping only for minecraft
     * (flat keys stay idempotent with {@code block.registerBlockIcons()} and OptiFine CTM
     * name matching); other namespaces keep {@code modid:name} (via {@code ResourceLocation}
     * domain parsing, resolves to {@code modid:textures/blocks/<name>.png}), avoiding
     * cross-mod collisions.
     *
     * @param itemAtlas true = items atlas (textures/items/), false = blocks atlas
     */
    public static String toVanillaKey(String texturePath, boolean itemAtlas) {
        if (texturePath == null) return null;
        String namespace = ResourceIds.namespace(texturePath);
        String pathPart = ResourceIds.path(texturePath);
        if (pathPart.startsWith("blocks/")) {
            pathPart = pathPart.substring("blocks/".length());
        } else if (pathPart.startsWith("items/")) {
            pathPart = pathPart.substring("items/".length());
        } else if (pathPart.startsWith("block/")) {
            pathPart = pathPart.substring("block/".length());
        } else if (pathPart.startsWith("item/")) {
            pathPart = pathPart.substring("item/".length());
        }
        // minecraft → flat key; other namespaces → "modid:name" (cross-mod collision-free)
        // minecraft → flat key; other namespaces → "modid:name" (collision-free)
        return "minecraft".equals(namespace) ? pathPart : namespace + ":" + pathPart;
    }

    static final Set<String> pendingTextures = new LinkedHashSet<>();
    static final Set<String> pendingItemTextures = new LinkedHashSet<>();
    public static final Map<String, IIcon> textureIcons = new ConcurrentHashMap<>();
    // [Hot Update rollback] Vanilla backend diagnostic compensation: keys CatFrame registered
    // TextureMap keys (model-driven + definition-driven), compared with upload
    // Diagnostics reclaimed: vanilla stitch silently copyFrom(missingImage) on failure,
    // Registered-key tracking for the vanilla backend: compared against the
    // upload results at Post so missing textures are reported explicitly.
    static final Set<String> registeredBlockKeys = new LinkedHashSet<>();
    static final Set<String> registeredItemKeys = new LinkedHashSet<>();

    /** Results prepared by the block-atlas stage and published after the item atlas is ready. */
    private static final Map<String, BlockStateModelPart> stagedBakes = new HashMap<>();
    @Nullable
    private static BakedModelCache.ReloadToken reloadToken;

    static void collectTexturesFromBlockstate(@Nonnull BlockstateJson bs) {
        // Dependency walk goes through the unbaked layer's root, so the set of model paths is the
        // same set a bake would touch.
        BlockstateUnbaked.resolveDependencies(bs, modelPath -> collectTexturesFromModel(modelPath, false));
    }

    /**
     * Internal: resolve a model and collect its textures into the appropriate
     * pending set based on model type.
     *
     * @param modelPath   model resource path
     * @param isItemModel true → item atlas, false → block atlas
     */
    static void collectTexturesFromModel(String modelPath, boolean isItemModel) {
        if (modelPath == null) return;
        ModelJson resolved = ModelResolver.resolve(modelPath);
        if (resolved != null) {
            Set<String> textures = ModelResolver.collectTextures(resolved);
            for (String tex : textures) {
                // Extract path after namespace for prefix checking
                // e.g., "minecraft:block/sapling_oak" → pathPart = "block/sapling_oak"
                String pathPart = ResourceIds.path(tex);
                // Block textures belong to block atlas regardless of calling model type
                // Item models (like items/oak_sapling.json) may reference block textures (layer0: "minecraft:block/sapling_oak")
                if (pathPart.startsWith("block/") || pathPart.startsWith("blocks/")) {
                    pendingTextures.add(tex);
                } else if (pathPart.startsWith("item/") || pathPart.startsWith("items/")) {
                    pendingItemTextures.add(tex);
                } else if (isItemModel) {
                    pendingItemTextures.add(tex);
                } else {
                    pendingTextures.add(tex);
                }
            }
        }
    }

    /**
     * Rebuilds texture registration sets from the effective resource-pack data before stitching.
     * This picks up newly referenced textures and drops references removed by a pack override.
     */
    public static void recollectTextures() {
        pendingTextures.clear();
        pendingItemTextures.clear();
        for (Map<String, BlockstateJson> namespaceStates : ModelManagerDataLoader.loadedBlockstates.values()) {
            for (BlockstateJson bs : namespaceStates.values()) {
                collectTexturesFromBlockstate(bs);
            }
        }
        for (Map.Entry<String, Map<String, ItemStateNode>> nsEntry :
                ModelManagerDataLoader.loadedItemStates.entrySet()) {
            for (ItemStateNode root : nsEntry.getValue().values()) {
                Set<String> modelPaths = new LinkedHashSet<>();
                root.collectModelPaths(modelPaths);
                for (String modelPath : modelPaths) {
                    collectTexturesFromModel(qualify(modelPath, nsEntry.getKey()), true);
                }
            }
        }
        for (Map.Entry<String, VanillaModelManager.ModelMappings> entry :
                ModelManagerDataLoader.loadedMappings.entrySet()) {
            VanillaModelManager.ModelMappings mappings = entry.getValue();
            if (mappings == null || mappings.state_mapping) continue;
            if (mappings.blocks != null) {
                for (String path : mappings.blocks.values()) {
                    collectTexturesFromModel(qualify(path, entry.getKey()), false);
                }
            }
            if (mappings.items != null) {
                for (String path : mappings.items.values()) {
                    collectTexturesFromModel(qualify(path, entry.getKey()), true);
                }
            }
        }
        for (IItemStateProvider provider : ModelManagerDataLoader.interfaceItemStates.values()) {
            for (String modelPath : provider.getDeclaredModelPaths()) {
                collectTexturesFromModel(modelPath, true);
            }
        }
    }

    private static String qualify(String path, String namespace) {
        return path == null ? null : ResourceIds.qualify(path, namespace);
    }

    // ==================== Texture Registration ====================

    /**
     * Register all block textures with the block texture map (type 0).
     * Call during TextureStitchEvent.Pre when getTextureType() == 0.
     */
    public static void registerTextures(TextureMap map) {
        registeredBlockKeys.clear(); // Rebuild diagnostic key set each stitch cycle
        for (String texturePath : pendingTextures) {
            String iconName = toVanillaKey(texturePath, false);
            if (iconName != null && !iconName.isEmpty() && !"missingno".equals(iconName)) {
                map.registerIcon(iconName);
                registeredBlockKeys.add(iconName);
            }
        }
    }

    /**
     * Register all item textures with the item texture map (type 1).
     * Call during TextureStitchEvent.Pre when getTextureType() == 1.
     */
    public static void registerItemTextures(TextureMap map) {
        registeredItemKeys.clear(); // Rebuild diagnostic key set each stitch cycle
        for (String texturePath : pendingItemTextures) {
            String iconName = toVanillaKey(texturePath, true);
            if (iconName != null && !iconName.isEmpty() && !"missingno".equals(iconName)) {
                map.registerIcon(iconName);
                registeredItemKeys.add(iconName);
            }
        }
    }

    /**
     * [Hot Update rollback] Register a key that was registered to the vanilla atlas
     * (for Post diagnostic comparison). Written by both {@code AtlasManager.registerDefinedSprites}
     * (definition-driven output) and {@link #registerTextures}/{@link #registerItemTextures}
     * (model-driven).
     */
    public static void trackRegisteredKey(String key, boolean itemAtlas) {
        if (key == null || key.isEmpty()) return;
        (itemAtlas ? registeredItemKeys : registeredBlockKeys).add(key);
    }

/**
     * [Hot Update rollback] Diagnostic compensation: compare this cycle's registered keys
     * with atlas upload results; warn on each key that failed to upload (fell back to
     * missingImage instance). Vanilla stitch silently copyFrom(missingImage) on failure;
     * this method recovers Stage 5 lookup diagnosability on the vanilla backend.
     */
    static void verifyUploaded(TextureMap map, Set<String> keys, String what) {
        if (keys.isEmpty()) return;
        net.minecraft.client.renderer.texture.TextureAtlasSprite missing = map.getAtlasSprite("missingno");
        int missed = 0;
        for (String key : keys) {
            if (map.getAtlasSprite(key) == missing) {
                missed++;
                CatFrame.logger.warn("[VTT-diag] texture error: registered '{}' not uploaded to {} atlas, "
                        + "renders missingno (file missing or decode failed)", key, what);
            }
        }
        if (missed == 0) {
            CatFrame.logger.info("[VTT-diag] {} atlas: all {} registered keys uploaded successfully",
                    what, keys.size());
        }
    }

    /**
     * Collect IIcon references after stitching and bake all models.
     * Call during TextureStitchEvent.Post when getTextureType() == 0.
     */
    public static void onTextureStitchPost(TextureMap map) {
        reloadToken = null;
        stagedBakes.clear();
        // Don't clear pendingTextures — resource-pack overrides are applied before Pre, and the
        // same sets are retained for the second startup stitch and the item-atlas pass.
        if (pendingTextures.isEmpty() && pendingItemTextures.isEmpty()) {
            CatFrame.logger.info("[VTT-diag] onStitchPost: pending sets empty, skip");
            return;
        }
        textureIcons.clear();
        AtlasPixelCache.clear(); // Clear previous cycle's pixel readback cache on resource reload

        // Block atlas icons only; item sprites are collected after the item atlas is stitched.
        CollectResult blockRes = resolveIcons(map, pendingTextures, false, true);
        java.util.List<IIcon> blockIcons = blockRes.icons;
        CatFrame.logger.info("[VTT-diag] onStitchPost: pendingBlk={} pendingItm={} | collected blk={} miss={} | textureIcons.size={}",
                pendingTextures.size(), pendingItemTextures.size(),
                blockRes.collected, blockRes.missed, textureIcons.size());

        // [Hot Update rollback] Diagnostic compensation: registered keys vs upload results (blocks atlas)
        verifyUploaded(map, registeredBlockKeys, "blocks");

        // Publish definition-backed sprites AFTER the vanilla collection loops (they would
        // overwrite Pre-stage results) and BEFORE the bake barrier below.
        // [Render three-domain architecture] Custom sprite publishing retired; no custom sprites to publish.

        // GPU readback: read atlas pixels on main thread once, for async bake threads to use pure CPU
        AtlasPixelCache.readAtlas(map, blockIcons);

        // Don't clear pendingTextures — retain data for second stitch after Forge refreshResources re-collection
        // ModelResolver was cleared before texture recollection, so its cache already belongs to this reload.
        // Particle texture cache invalidated same cycle as iconMap (avoids stale IIcon from previous cycle)
        ParticleIconResolver.clear();

        CatFrame.logger.info("[VTT-diag] staging block bake | textureIcons.size={}", textureIcons.size());
        // Register lazy models (no sync bake; bake handled by AsyncBakePipeline barrier; lazy bake as safety net only)
        VanillaModelManager.Baking.registerAllModels();
        reloadToken = BakedModelCache.INSTANCE.beginReload();
        stagedBakes.clear();
        AsyncBakePipeline.BakeRound round = AsyncBakePipeline.triggerBakeBlocking(
                textureIcons, AsyncBakePipeline.BakeScope.BLOCKS);
        stagedBakes.putAll(round.getResults());
        if (!round.isComplete()) {
            CatFrame.logger.warn("[VTT-diag] block bake incomplete; missing entries will use lazy baking");
        }
    }

/**
     * Update item texture IIcon refs and rebake after item atlas (type 1) stitch completes.
     * <p>
     * In 1.7.10, block atlas (type 0) {@link net.minecraftforge.client.event.TextureStitchEvent.Post}
     * fires before item atlas (type 1) Post. So at type 0 Post, item atlas may not be fully
     * stitched yet, {@link TextureMap#getAtlasSprite(String)} may return pre-stitch placeholder
     * sprite or even missingno.
     * This method is called at type 1 Post, when item atlas is fully stitched and correct
     * sprite UV coords are available.
     */
    public static void onTextureStitchPostItem(TextureMap itemMap) {
        // Retain pendingItemTextures — matches LegacyPreview behavior, supports multiple stitches after refreshResources
        if (!pendingItemTextures.isEmpty()) {
            // Update item texture IIcon refs (item atlas is fully stitched at this point)
            CollectResult itemRes = resolveIcons(itemMap, pendingItemTextures, true, false);
            java.util.List<IIcon> itemIcons = itemRes.icons;
            // [Hot Update rollback] Diagnostic compensation: registered keys vs upload results (items atlas)
            verifyUploaded(itemMap, registeredItemKeys, "items");
            // [Render three-domain architecture] Custom sprite publishing retired; no custom sprites to republish.
            // GPU readback of item atlas (UVs are now final, overwriting early data from onTextureStitchPost)
            AtlasPixelCache.readAtlas(itemMap, itemIcons);
        }
        // Don't clear pendingItemTextures — retain data for multiple stitch re-collection
        // [W2 fix] Incremental item model registration only (lazy models, no actual baking)
        VanillaModelManager.Baking.registerItemModels();
        if (reloadToken == null) {
            CatFrame.logger.warn("[VTT-diag] item stitch has no staged reload; skipping publish");
            return;
        }
        AsyncBakePipeline.BakeRound round = AsyncBakePipeline.triggerBakeBlocking(
                textureIcons, AsyncBakePipeline.BakeScope.ITEMS);
        stagedBakes.putAll(round.getResults());
        boolean published = BakedModelCache.INSTANCE.publishIfCurrent(reloadToken, textureIcons, stagedBakes);
        if (published) {
            CatFrame.logger.info("[VTT-diag] published staged reload | block+item models={} itemComplete={}",
                    stagedBakes.size(), round.isComplete());
        } else {
            CatFrame.logger.warn("[VTT-diag] staged reload superseded; discarding {} models", stagedBakes.size());
        }
        stagedBakes.clear();
        reloadToken = null;
    }

    /** Result of one pending-texture resolution pass (icons plus counters). */
    private static final class CollectResult {
        final java.util.List<IIcon> icons;
        final int collected;
        final int missed;

        CollectResult(java.util.List<IIcon> icons, int collected, int missed) {
            this.icons = icons;
            this.collected = collected;
            this.missed = missed;
        }
    }

    /**
     * Resolve pending texture paths against a stitched atlas and publish the refs
     * into {@link #textureIcons}.
     * <p>
     * Shared by both Post-stage passes: the block-atlas pass and the item-atlas pass
     * run the same lookup, only the atlas, the key form and the verbosity differ.
     *
     * @param source   atlas whose stitched sprites are looked up
     * @param paths    texture paths collected during the Pre stage
     * @param asItem   true → item atlas key form, false → block atlas key form
     * @param diagnose log one warning per unresolved path
     * @return resolved icons and their collected/missed counts
     */
    private static CollectResult resolveIcons(TextureMap source, Set<String> paths,
                                             boolean asItem, boolean diagnose) {
        java.util.List<IIcon> icons = new java.util.ArrayList<>();
        int collected = 0, missed = 0;
        for (String texturePath : paths) {
            String iconName = toVanillaKey(texturePath, asItem);
            if (iconName == null) continue;
            IIcon icon = source.getAtlasSprite(iconName);
            if (icon != null) {
                textureIcons.put(texturePath, icon);
                icons.add(icon);
                collected++;
            } else {
                missed++;
                if (diagnose) {
                    CatFrame.logger.warn("[VTT-diag] {} IIcon miss: texturePath='{}' → iconName='{}'",
                            asItem ? "item" : "block", texturePath, iconName);
                }
            }
        }
        return new CollectResult(icons, collected, missed);
    }
}
