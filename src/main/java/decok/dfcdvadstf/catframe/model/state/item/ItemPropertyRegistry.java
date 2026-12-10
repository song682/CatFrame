package decok.dfcdvadstf.catframe.model.state.item;

import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.utils.ResourceIds;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Item property static registry — the single entry point for property registration.
 * <p>
 * Internal properties are registered via {@link #register(String, ItemPropertyProvider)}
 * (bare name + {@code minecraft:} dual key); third-party mods register via
 * {@link #register(String, String, ItemPropertyProvider)} (enforced {@code modid:name} namespace).
 * <p>
 * {@link ItemProperties#registerDefaults()} is called once during mod initialization and registers all 33+
 * properties defined in the wiki spec. Unimplemented properties provide safe placeholder values
 * (false / 0 / ""), so the decision tree never crashes.
 */
public class ItemPropertyRegistry {

    private static final Map<String, ItemPropertyProvider> REGISTRY = new HashMap<>();

    /**
     * Registers a property provider. Writes both the bare name and the {@code minecraft:} prefix.
     *
     * @param name     the bare property name (without namespace)
     * @param provider the property computation logic
     */
    public static void register(String name, ItemPropertyProvider provider) {
        // Conflict detection: blind puts make "last loader wins" hard to debug,
        // so warn whenever an existing provider gets replaced
        ItemPropertyProvider previous = REGISTRY.put(name, provider);
        if (previous != null && previous != provider) {
            CatFrame.logger.warn("ItemPropertyRegistry: property '{}' provider replaced", name);
        }
        if (!ResourceIds.isQualified(name)) {
            REGISTRY.put(ResourceIds.qualify(name, ResourceIds.MINECRAFT), provider);
        }
    }

    /**
     * Gets the registered property provider.
     *
     * @param name the property name (supports bare name or minecraft: prefix)
     * @return the provider, or null if not registered
     */
    public static ItemPropertyProvider get(String name) {
        return REGISTRY.get(name);
    }

    /**
     * @return all registered property names (unmodifiable view)
     */
    public static Map<String, ItemPropertyProvider> getAll() {
        return Collections.unmodifiableMap(REGISTRY);
    }

    // ==================== Third-party registration API (formerly the CatItemProperties facade) ====================

    /**
     * Registers a namespaced third-party property under the key {@code modid:name}.
     *
     * @param modid    mod id (non-empty, no {@code :})
     * @param name     property name (non-empty, no {@code :})
     * @param provider the property computation logic
     * @throws IllegalArgumentException on empty args or embedded {@code :}
     */
    public static void register(String modid, String name, ItemPropertyProvider provider) {
        validatePart(modid, "modid");
        validatePart(name, "name");
        if (provider == null) {
            throw new IllegalArgumentException("ItemPropertyRegistry: provider must not be null");
        }
        // Materialize defaults first so external entries always land after them
        ItemProperties.registerDefaults();
        register(modid + ":" + name, provider);
    }

    /**
     * Overrides an existing property (including defaults such as {@code damage}).
     * <p>
     * Unlike {@code register}, this takes the full property name (bare or namespaced)
     * and requires the target to already exist — a typo won't silently create a new
     * property. Bare-name overrides refresh the {@code minecraft:} alias as well.
     *
     * @param propertyName full name of the target property
     * @param provider     the replacement computation logic
     * @throws IllegalArgumentException if the target is unknown or args are invalid
     */
    public static void override(String propertyName, ItemPropertyProvider provider) {
        if (propertyName == null || propertyName.isEmpty()) {
            throw new IllegalArgumentException("ItemPropertyRegistry: propertyName must not be empty");
        }
        if (provider == null) {
            throw new IllegalArgumentException("ItemPropertyRegistry: provider must not be null");
        }
        // Materialize defaults first: the target may not exist yet, and a later
        // lazy default registration would clobber the override
        ItemProperties.registerDefaults();
        if (REGISTRY.get(propertyName) == null) {
            throw new IllegalArgumentException(
                    "ItemPropertyRegistry: cannot override unknown property '" + propertyName + "'");
        }
        CatFrame.logger.info("ItemPropertyRegistry: property '{}' overridden by external provider", propertyName);
        register(propertyName, provider);
    }

    /**
     * Validates a namespace fragment: non-empty and without {@code :}.
     */
    private static void validatePart(String value, String label) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException("ItemPropertyRegistry: " + label + " must not be empty");
        }
        if (value.indexOf(':') >= 0) {
            throw new IllegalArgumentException(
                    "ItemPropertyRegistry: " + label + " must not contain ':' (got '" + value + "')");
        }
    }
}
