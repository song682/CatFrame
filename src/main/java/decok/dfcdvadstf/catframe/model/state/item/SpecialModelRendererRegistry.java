package decok.dfcdvadstf.catframe.model.state.item;

import com.google.gson.JsonObject;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Registry of special model renderers, aligned with the modern {@code SpecialModelRenderer} registry.
 * <p>
 * A "special" renderer produces geometry that cannot be expressed as a static baked model — e.g. the
 * bundle that pulls its selected item out of NBT and appends that item's own model as a dynamic layer.
 * In the modern {@code items/} format such a renderer is declared as a decision-tree node:
 * <pre>{@code
 * { "type": "minecraft:special", "special": "dmod:bundle" }
 * }</pre>
 * The {@code special} id is resolved here to a {@link Factory} that materializes an
 * {@link ItemStateNode.SpecialNode}. This keeps a special render a first-class <em>node</em> in the
 * decision tree: a third party registers a renderer by id and references it from JSON, then the item
 * is bound to a plain {@link ItemStateModel} through the normal {@code items/} auto-registration —
 * there is no need to subclass {@link ItemStateModel}.
 * <p>
 * This is the tree-side counterpart of the node-type registry ({@link ItemStateNode#registerNodeType}).
 * Registering a whole custom node <em>type</em> still works; this registry additionally lets the
 * built-in {@code minecraft:special} type dispatch to a named renderer, matching modern packs.
 */
public final class SpecialModelRendererRegistry {

    /**
     * Factory that materializes the {@link ItemStateNode.SpecialNode} for a {@code minecraft:special}
     * node. The full JSON object is passed so a renderer can read its own extra fields.
     */
    public interface Factory {
        ItemStateNode.SpecialNode create(JsonObject obj);
    }

    private static final Map<String, Factory> REGISTRY = new HashMap<>();

    private SpecialModelRendererRegistry() {
    }

    /**
     * Registers a special model renderer under a namespaced id (e.g. {@code "dmod:bundle"}).
     *
     * @param id      the {@code special} id referenced from JSON
     * @param factory factory producing the special node
     */
    public static void register(String id, Factory factory) {
        if (id == null || factory == null) return;
        REGISTRY.put(id, factory);
    }

    /**
     * @param id the {@code special} id
     * @return the registered factory, or {@code null} when unknown
     */
    @Nullable
    public static Factory get(@Nullable String id) {
        return id == null ? null : REGISTRY.get(id);
    }

    /**
     * @return all registered special renderers (unmodifiable view)
     */
    public static Map<String, Factory> getAll() {
        return Collections.unmodifiableMap(REGISTRY);
    }
}
