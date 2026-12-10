package decok.dfcdvadstf.catframe.model.state.block;

import decok.dfcdvadstf.catframe.model.RenderDispatcher;
import decok.dfcdvadstf.catframe.world.level.block.state.property.Property;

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
     * Selects the variant for a state, reading the repaired {@link BlockstateView} rather than the
     * parsed file, so every lane sees the same (already validated) mapping.
     *
     * @param view     the repaired view of the blockstate file (its {@code variants} table is consulted)
     * @param props    the resolved property table, or null when no typed definition applies
     * @param metadata the block metadata (used for the legacy key chain when {@code props} is null)
     * @param seed     selection seed for weighted variant arrays
     * @return the selected variant, or null when nothing matches
     */
    @Nullable
    public static BlockstateJson.Variant select(@Nullable BlockstateView view,
                                                @Nullable Map<String, String> props,
                                                int metadata, int seed) {
        if (view == null || view.variants() == null) return null;

        String variantKey;
        if (props != null) {
            variantKey = RenderDispatcher.buildVariantKey(props);
        } else if (hasMetaVariantKeys(view)) {
            variantKey = "meta=" + metadata;
        } else {
            variantKey = findNumberKeyForMeta(view, metadata);
        }

        BlockstateJson.VariantEntry entry = view.variant(variantKey);
        if (entry == null) entry = view.variant("normal");
        if (entry == null) return null;

        return entry.getVariant(seed);
    }

    /**
     * Whether the {@code variants} table uses this project's {@code "meta=<n>"} key convention.
     */
    public static boolean hasMetaVariantKeys(@Nullable BlockstateView view) {
        if (view == null || view.variants() == null) return false;
        for (String key : view.variants().keySet()) {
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
    public static String findNumberKeyForMeta(@Nullable BlockstateView view, int meta) {
        if (view == null || view.variants() == null) return "normal";
        String metaStr = String.valueOf(meta);
        if (view.variant(metaStr) != null) return metaStr;
        if (view.variant("normal") != null) return "normal";
        return view.variants().keySet().stream().findFirst().orElse("normal");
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
