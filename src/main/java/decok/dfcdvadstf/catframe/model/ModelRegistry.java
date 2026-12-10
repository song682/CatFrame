package decok.dfcdvadstf.catframe.model;


import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.core.component.DataComponents;
import decok.dfcdvadstf.catframe.model.render.RenderJsonItemModel;
import decok.dfcdvadstf.catframe.model.render.extension.tint.TintRegistry;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateDefinition;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModel;
import decok.dfcdvadstf.catframe.model.state.item.ItemStateModel;
import decok.dfcdvadstf.catframe.model.state.item.ItemStateNode;
import decok.dfcdvadstf.catframe.model.state.item.tint.ItemStateTintBridge;
import decok.dfcdvadstf.catframe.utils.ResourceIds;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraftforge.client.MinecraftForgeClient;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Model storage and lookup API extracted from {@link VanillaModelManager}.
 * <p>
 * Holds the registered BlockStateModels and ItemModels (the {@code registered*} maps are the
 * write side, used directly by the registration flows) and provides the public API for
 * looking up registered models.
 * <p>
 * Item-context rendering (hand / GUI / dropped) is driven exclusively
 * by registered {@link ItemStateModel}s loaded from {@code items/{name}.json}.
 * {@link #getRegisteredItemModel} never returns {@code null}: items without an
 * explicit model receive the {@code builtin/missing} model (purple-black MissingNo),
 * aligning with the modern design where the model system has no "fall back to vanilla"
 * path (see {@link decok.dfcdvadstf.catframe.model.core.BuiltinMissingModel}).
 * <p>
 * Use {@link #hasItemModel} to determine whether an item is explicitly in the
 * CatFrame pipeline before deciding to intercept vanilla rendering.
 */
@SideOnly(Side.CLIENT)
public class ModelRegistry {

    // ==================== Registry ====================

    /** builtin/missing singleton — mirrors modern BuiltinMissingModel, fallback for any item with no model. */
    private static final ItemStateModel MISSING_MODEL = new ItemStateModel("builtin/missing");

    public static final Map<Block, BlockStateModel> registeredBlockModels = new ConcurrentHashMap<>();
    public static final Map<Item, ItemStateModel> registeredItemModels = new ConcurrentHashMap<>();
    public static final Set<Item> persistentItemModels = ConcurrentHashMap.newKeySet();
    /** items with {@code oversized_in_gui=true} — GUI models may overflow slot (goes through PiP channel, no clip/clamp). */
    public static final Set<Item> oversizedItems = ConcurrentHashMap.newKeySet();
    static final Map<Block, BlockStateDefinition<?>> blockStateDefinitions = new ConcurrentHashMap<>();

    /**
     * Get the item model for rendering — never returns {@code null}.
     * <p>
     * Returns the explicitly registered model (from {@code items/{name}.json},
     * {@code model_mappings.json}, {@code IItemStateProvider} scan, or
     * {@code ITEM_MODEL} component override). If no model is registered,
     * returns the {@code builtin/missing} model (purple-black MissingNo).
     * <p>
     * Mirrors modern design ({@link decok.dfcdvadstf.catframe.model.core.BuiltinMissingModel}):
     * item model system has no "fall back to vanilla" path; item either has an explicit model
     * or renders MissingNo. Use {@link #hasItemModel} to check if item is in CatFrame pipeline.
     */
    public static ItemStateModel getRegisteredItemModel(Item item) {
        if (item == null) return MISSING_MODEL;
        ItemStateModel model = registeredItemModels.get(item);
        return model != null ? model : MISSING_MODEL;
    }

    /**
     * Registers an item's renderable model directly (code-delivered binding).
     * <p>
     * Marks the binding persistent by default: a model registered here is not re-derivable from the
     * {@code items/} data reload, so it must survive the incremental item-atlas rebuild (which drops
     * every non-persistent binding). This is the entry point a third party uses to bind an item to a
     * plain {@link ItemStateModel} built from a decision tree — including one that references a
     * {@code minecraft:special} render node — <em>without</em> subclassing {@link ItemStateModel}.
     *
     * @param item  the target item
     * @param model the renderable item model
     */
    public static void registerItemModel(Item item, ItemStateModel model) {
        registerItemModel(item, model, true);
    }

    /**
     * Registers an item's renderable model with explicit persistence control.
     * <p>
     * Wires the full render path in one call: stores the model, registers the tint bridge when the
     * decision tree declares tints, and routes the item to {@link RenderJsonItemModel} via Forge.
     *
     * @param item       the target item
     * @param model      the renderable item model
     * @param persistent when {@code true}, the binding survives the incremental item-atlas rebuild
     */
    public static void registerItemModel(Item item, ItemStateModel model, boolean persistent) {
        if (item == null || model == null) return;
        registeredItemModels.put(item, model);
        if (persistent) {
            persistentItemModels.add(item);
        }
        if (model.hasAnyTint()) {
            TintRegistry.registerItemTint(item, new ItemStateTintBridge(model));
        }
        MinecraftForgeClient.registerItemRenderer(item, RenderJsonItemModel.INSTANCE);
    }

    /**
     * Read item's {@code ITEM_MODEL} component override value (per-item default prototype).
     * <p>
     * Mirrors vanilla {@code DataComponents.ITEM_MODEL}: value is a model mapping ID
     * ({@code "namespace:path"}), resolves to {@code assets/<namespace>/items/<path>.json}.
     *
     * @return model mapping ID, or {@code null} if component not set
     */
    public static String getItemModelOverride(Item item) {
        if (item == null) return null;
        return DataComponents.getDefaults(item).get(DataComponents.ITEM_MODEL);
    }

    /**
     * Resolve item's {@code ITEM_MODEL} component override into a renderable item model.
     * <p>
     * Looks up {@code ns:path} in {@link ModelManagerDataLoader#loadedItemStates} for
     * the ItemState decision tree; value present but unresolvable returns {@code builtin/missing}
     * (mirrors vanilla item_model "unresolvable → missing model" semantics).
     *
     * @return override model; {@code null} if {@code ITEM_MODEL} component not set
     */
    public static ItemStateModel resolveItemModelOverride(Item item) {
        String modelId = getItemModelOverride(item);
        if (modelId == null) return null;

        String[] segments = ResourceIds.split(ResourceIds.MINECRAFT, modelId);
        String namespace = segments[0];
        String path = segments[1];

        Map<String, ItemStateNode> nsStates = ModelManagerDataLoader.loadedItemStates.get(namespace);
        ItemStateNode node = nsStates != null ? nsStates.get(path) : null;
        if (node != null) {
            return new ItemStateModel(node);
        }
        // Value present but unresolvable → missing model (builtin/missing)
        return new ItemStateModel("builtin/missing");
    }

    /**
     * Check if an item opts into oversized GUI rendering ({@code oversized_in_gui=true}).
     * <p>
     * When true, {@code GuiGraphicsExtractor.item()} routes the stack to the PiP
     * oversized channel (natural size, no slot scissor, no clamp).
     */
    public static boolean isOversizedInGui(Item item) {
        return item != null && oversizedItems.contains(item);
    }

    /**
     * Check if a block has a JSON model override (either registered model or dynamic state-provider)
     */
    public static boolean hasModel(Block block) {
        return registeredBlockModels.containsKey(block)
                || ModelManagerDataLoader.stateBlockData.containsKey(block);
    }

    /**
     * Check if an item has a JSON model override
     */
    public static boolean hasItemModel(Item item) {
        return registeredItemModels.containsKey(item);
    }

    // ==================== BlockStateDefinition API (v0.3.0) ====================

    /**
     * Register a type-safe BlockStateDefinition for a block. This enables property-based
     * model dispatch using CatBlockState instead of raw String maps.
     *
     * @param block the block
     * @param def   the BlockStateDefinition defining typed properties
     */
    public static void registerStateDefinition(Block block, BlockStateDefinition<?> def) {
        blockStateDefinitions.put(block, def);
    }

    /**
     * Check if a block has a registered BlockStateDefinition.
     */
    public static boolean hasStateDefinition(Block block) {
        return blockStateDefinitions.containsKey(block);
    }

    /**
     * Get the registered BlockStateDefinition for a block, or null.
     */
    public static BlockStateDefinition<?> getStateDefinition(Block block) {
        return blockStateDefinitions.get(block);
    }
}