package decok.dfcdvadstf.catframe.model.state;

import decok.dfcdvadstf.catframe.model.RenderDispatcher;
import decok.dfcdvadstf.catframe.model.state.property.Property;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Variants selector — the single source of truth for "state → variant" resolution.
 * <p>
 * Counterpart of 26.1.2's {@code VariantSelector}: given a blockstate file and the current
 * property table (or, without a typed definition, the block metadata), it picks the
 * {@link BlockstateJson.Variant} whose model should be used.
 * <p>
 * Extracted so the resident model ({@code ResidentStateModel}) and the unbaked layer
 * ({@code VariantsRootUnbaked}) cannot drift apart: the legacy key chain
 * ({@code props} → {@code "meta=N"} → numeric key → {@code "normal"}) is easy to get subtly
 * wrong twice.
 */
public final class VariantSelector {

    private VariantSelector() {
    }

    /**
     * Selects the variant for a state.
     *
     * @param target   the blockstate file (its {@code variants} table is consulted)
     * @param props    the resolved property table, or null when no typed definition applies
     * @param metadata the block metadata (used for the legacy key chain when {@code props} is null)
     * @param seed     selection seed for weighted variant arrays
     * @return the selected variant, or null when nothing matches
     */
    @Nullable
    public static BlockstateJson.Variant select(@Nullable BlockstateJson target,
                                                @Nullable Map<String, String> props,
                                                int metadata, int seed) {
        if (target == null || target.variants == null) return null;

        String variantKey;
        if (props != null) {
            variantKey = RenderDispatcher.buildVariantKey(props);
        } else if (hasMetaVariantKeys(target)) {
            variantKey = "meta=" + metadata;
        } else {
            variantKey = findNumberKeyForMeta(target, metadata);
        }

        BlockstateJson.VariantEntry entry = target.variants.get(variantKey);
        if (entry == null) entry = target.variants.get("normal");
        if (entry == null) return null;

        return entry.getVariant(seed);
    }

    /**
     * Whether the {@code variants} table uses this project's {@code "meta=<n>"} key convention.
     */
    public static boolean hasMetaVariantKeys(@Nullable BlockstateJson target) {
        if (target == null || target.variants == null) return false;
        for (String key : target.variants.keySet()) {
            if (key != null && key.startsWith("meta=")) {
                try {
                    Integer.parseInt(key.substring(5));
                    return true;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return false;
    }

    /**
     * Legacy key lookup for metadata without a typed definition: the numeric key for this metadata,
     * else {@code "normal"}, else the first declared key.
     */
    public static String findNumberKeyForMeta(@Nullable BlockstateJson target, int meta) {
        if (target == null || target.variants == null) return "normal";
        String metaStr = String.valueOf(meta);
        if (target.variants.containsKey(metaStr)) return metaStr;
        if (target.variants.containsKey("normal")) return "normal";
        return target.variants.keySet().stream().findFirst().orElse("normal");
    }

    /**
     * Reads the property table out of a resolved state (property name → serialized value name).
     * <p>
     * Uses {@link BlockState#getValueNames()} so the values are exactly the strings that appear in
     * blockstate variant keys; an empty map is returned when the state carries no definition.
     * <p>
     * This is the single conversion entry for both lanes — variant-key building and multipart
     * condition matching (see {@link MultipartSelector}) — so a state can never present two
     * different property tables to the same blockstate file.
     *
     * @param state the resolved state
     * @return a mutable name → value table (empty when the state has no definition)
     */
    public static Map<String, String> propsFromState(@Nullable BlockState state) {
        Map<String, String> props = new HashMap<>();
        if (state == null) return props;
        BlockStateDefinition<?> definition = state.getDefinition();
        if (definition != null) {
            Property<?>[] properties = definition.getProperties();
            List<String> valueNames = state.getValueNames();
            for (int i = 0; i < properties.length && i < valueNames.size(); i++) {
                props.put(properties[i].getName(), valueNames.get(i));
            }
        }
        return props;
    }
}
