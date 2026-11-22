package decok.dfcdvadstf.catframe.model.state;

import com.google.gson.*;
import com.google.gson.annotations.SerializedName;

import javax.annotation.Nullable;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Data class for blockstate JSON files.
 * Supports both "variants" and "multipart" formats like Minecraft 1.8+.
 * <p>
 * === Variants format ===
 * {<br>
 * "variants": {<br>
 * "normal": { "model": "block/stone" },<br>
 * "facing=north": { "model": "block/furnace", "y": 0 },<br>
 * "facing=east":  { "model": "block/furnace", "y": 90 },<br>
 * "facing=south": { "model": "block/furnace", "y": 180 },<br>
 * "facing=west":  { "model": "block/furnace", "y": 270 }<br>
 * }
 * }
 * <p>
 * Variant value can also be an array for weighted random selection:
 * {<br>
 * "variants": {
 * "normal": [<br>
 * { "model": "block/stone", "weight": 1 },
 * { "model": "block/stone_mirrored", "weight": 1 }<br>
 * ]<br>
 * }<br>
 * }<br>
 * <p>
 * === Multipart format ===
 * {<br>
 * "multipart": [
 * { "apply": { "model": "block/fence_post" } },<br>
 * { "when": { "north": "true" }, "apply": { "model": "block/fence_side" } },<br>
 * { "when": { "south": "true" }, "apply": { "model": "block/fence_side", "y": 180 } }<br>
 * ]<br>
 * }<br>
 */
public class BlockstateJson {
    /**
     * Variants-based model mapping. Key is property combination (e.g., "facing=north,half=upper")
     */
    public Map<String, VariantEntry> variants;

    /**
     * Multipart model composition
     */
    public List<MultipartCase> multipart;

    // ==================== Variant ====================

    /**
     * Create a Gson instance configured with custom deserializers for blockstate parsing.
     */
    public static Gson createGson() {
        return new GsonBuilder()
                .registerTypeAdapter(VariantEntry.class, new VariantEntryDeserializer())
                .registerTypeAdapter(MultipartWhen.class, new MultipartWhenDeserializer())
                .registerTypeAdapter(Variant.class, new VariantDeserializer())
                .create();
    }

    /**
     * Walk every model path declared by this blockstate, in declaration order.
     * <p>
     * Covers both layout styles: {@code variants} (single object or weighted array per key)
     * and {@code multipart} ({@code apply} per case). Null model paths are skipped, so callers
     * only receive usable references. Shared by the namespace loader, the texture tracker and
     * the async pre-bake planner, which all need the same entry unwrapping but act on each
     * path differently.
     *
     * @param modelPathConsumer invoked once per non-null model path
     */
    public void forEachModelPath(Consumer<String> modelPathConsumer) {
        if (variants != null) {
            for (VariantEntry entry : variants.values()) {
                forEachEntryModelPath(entry, modelPathConsumer);
            }
        }
        if (multipart != null) {
            for (MultipartCase mpc : multipart) {
                if (mpc.apply != null) {
                    forEachEntryModelPath(mpc.apply, modelPathConsumer);
                }
            }
        }
    }

    /**
     * Deliver the single variant or every array variant of one entry.
     * <p>
     * Public so the unbaked layer can walk a sub-structure it holds
     * ({@code WeightedVariantsUnbaked} / {@code MultipartUnbaked}) through the same unwrapping the
     * whole-file walk uses — the {@code single} vs {@code list} duality is decided by
     * {@link VariantEntryDeserializer}, and re-deriving it on the consumer side is how the two
     * paths would drift apart.
     *
     * @param entry    the entry to unwrap (null is a no-op)
     * @param consumer invoked once per non-null model path
     */
    public static void forEachEntryModelPath(@Nullable VariantEntry entry, Consumer<String> consumer) {
        if (entry == null) return;
        if (entry.isArray()) {
            for (Variant v : entry.list) {
                if (v != null && v.model != null) consumer.accept(v.model);
            }
        } else if (entry.single != null && entry.single.model != null) {
            consumer.accept(entry.single.model);
        }
    }

    /**
     * A variant entry can be either a single Variant or an array of Variants (for weighted random).
     * Custom deserialization handles both cases.
     */
    public static class VariantEntry {
        /**
         * Single variant (if not an array)
         */
        public Variant single;
        /**
         * Multiple variants with weights (if array)
         */
        public List<Variant> list;

        public boolean isArray() {
            return list != null && !list.isEmpty();
        }

        /**
         * Get the effective variant (first or weighted random)
         */
        public Variant getVariant(int seed) {
            if (!isArray()) return single;
            if (list.isEmpty()) return null;

            // Weighted random selection
            int totalWeight = 0;
            for (Variant v : list) {
                totalWeight += Math.max(v.weight, 1);
            }
            int roll = Math.abs(seed) % totalWeight;
            int acc = 0;
            for (Variant v : list) {
                acc += Math.max(v.weight, 1);
                if (roll < acc) return v;
            }
            return list.get(0);
        }
    }

    // ==================== Multipart ====================

    public static class Variant {
        /**
         * Model path (e.g., "block/stone")
         */
        public String model;
        /**
         * Y-axis rotation in degrees (supports any float, e.g. 0, 22.5, 90, 180, 270).
         */
        public float y = 0;
        /**
         * X-axis rotation in degrees (supports any float, e.g. 0, 22.5, 90, 180, 270).
         */
        public float x = 0;
        /**
         * Z-axis rotation in degrees (supports any float, e.g. 0, 22.5, 90, 180, 270).
         */
        public float z = 0;
        /**
         * Whether to apply UV lock when rotating
         */
        public boolean uvlock = false;
        /**
         * Weight for random selection (default 1)
         */
        public int weight = 1;

        /**
         * Raw JSON object preserved for compatibility-layer extension fields.
         * <p>
         * Compat layers can inspect this to detect and parse extra fields
         * (e.g. {@code "transformation"}) beyond the standard set
         * (model, x, y, z, uvlock, weight). Null when the Variant was
         * constructed programmatically rather than deserialized from JSON.
         */
        public transient JsonObject rawJson;

        /**
         * Get the raw JSON object for extension-field access.
         *
         * @return the original JSON object, or null if not deserialized from JSON
         */
        public JsonObject getRawJson() {
            return rawJson;
        }
    }

    public static class MultipartCase {
        /**
         * Condition for this part to apply. Null means always apply.
         */
        @SerializedName("when")
        public MultipartWhen when;
        /**
         * The model(s) to apply when condition is met.
         * Supports both single object and weighted array format (like variants).
         */
        public VariantEntry apply;
    }

    // ==================== Custom Deserializer ====================

    /**
     * Condition for a multipart case.
     * Each key is a block property name, value is the required property value.
     * Supports OR logic with nested conditions.
     */
    public static class MultipartWhen {
        /**
         * Simple property conditions: key=property name, value=required value
         */
        public Map<String, String> conditions;
        /**
         * OR conditions: at least one must match
         */
        @SerializedName("OR")
        public List<Map<String, String>> or;

        /**
         * Precomputed pipe-split allowed values for {@link #conditions} (key = property name,
         * value = allowed value array). Filled by {@link MultipartWhenDeserializer} after parsing
         * so the per-position match loop never re-splits strings at render time. Null when the
         * instance was built programmatically — {@link #matchesAll} then falls back to splitting.
         */
        public transient Map<String, String[]> allowedByProp;
        /**
         * Precomputed allowed values per OR group, index-aligned with {@link #or}.
         */
        public transient List<Map<String, String[]>> allowedByOrGroup;

        /**
         * Precompute the pipe-split tables from the parsed condition maps (deserialization-time only).
         */
        void precomputeAllowed() {
            if (or != null && !or.isEmpty()) {
                allowedByOrGroup = new ArrayList<>(or.size());
                for (Map<String, String> group : or) {
                    allowedByOrGroup.add(splitAllowed(group));
                }
            }
            if (conditions != null && !conditions.isEmpty()) {
                allowedByProp = splitAllowed(conditions);
            }
        }

        private static Map<String, String[]> splitAllowed(Map<String, String> required) {
            Map<String, String[]> map = new HashMap<>(Math.max(16, required.size() * 2));
            for (Map.Entry<String, String> e : required.entrySet()) {
                map.put(e.getKey(), e.getValue().split("\\|"));
            }
            return map;
        }

        private static boolean matchesAll(Map<String, String> required, Map<String, String> actual,
                                          @Nullable Map<String, String[]> allowedTable) {
            for (Map.Entry<String, String> entry : required.entrySet()) {
                String actualValue = actual.get(entry.getKey());
                if (actualValue == null) return false;
                // Support pipe-separated values (e.g., "north|south"); prefer the precomputed
                // split table, fall back to splitting for programmatically built conditions
                // (no precompute phase ran).
                String[] allowedValues = allowedTable != null ? allowedTable.get(entry.getKey()) : null;
                if (allowedValues == null) allowedValues = entry.getValue().split("\\|");
                boolean found = false;
                for (String allowed : allowedValues) {
                    if (allowed.equals(actualValue)) {
                        found = true;
                        break;
                    }
                }
                if (!found) return false;
            }
            return true;
        }

        /**
         * Check if this condition matches the given block properties.
         */
        public boolean matches(Map<String, String> blockProperties) {
            if (or != null && !or.isEmpty()) {
                // OR mode: at least one group must fully match
                for (int i = 0; i < or.size(); i++) {
                    Map<String, String[]> allowedGroup =
                            (allowedByOrGroup != null && i < allowedByOrGroup.size())
                                    ? allowedByOrGroup.get(i) : null;
                    if (matchesAll(or.get(i), blockProperties, allowedGroup)) return true;
                }
                return false;
            }
            if (conditions != null) {
                return matchesAll(conditions, blockProperties, allowedByProp);
            }
            return true; // No condition = always matches
        }
    }

    /**
     * Custom deserializer for VariantEntry that handles both single object and array formats.
     */
    public static class VariantEntryDeserializer implements JsonDeserializer<VariantEntry> {
        @Override
        public VariantEntry deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context)
                throws JsonParseException {
            VariantEntry entry = new VariantEntry();
            if (json.isJsonArray()) {
                JsonArray arr = json.getAsJsonArray();
                entry.list = new ArrayList<>();
                for (JsonElement elem : arr) {
                    entry.list.add(context.deserialize(elem, Variant.class));
                }
            } else if (json.isJsonObject()) {
                entry.single = context.deserialize(json, Variant.class);
            }
            return entry;
        }
    }

    /**
     * Custom deserializer for MultipartWhen to handle the flexible condition format.
     */
    public static class MultipartWhenDeserializer implements JsonDeserializer<MultipartWhen> {
        @Override
        public MultipartWhen deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context)
                throws JsonParseException {
            MultipartWhen when = new MultipartWhen();
            if (!json.isJsonObject()) return when;

            JsonObject obj = json.getAsJsonObject();
            if (obj.has("OR")) {
                when.or = new ArrayList<>();
                JsonArray orArray = obj.getAsJsonArray("OR");
                for (JsonElement elem : orArray) {
                    Map<String, String> group = new HashMap<>();
                    for (Map.Entry<String, JsonElement> e : elem.getAsJsonObject().entrySet()) {
                        group.put(e.getKey(), e.getValue().getAsString());
                    }
                    when.or.add(group);
                }
            } else {
                when.conditions = new HashMap<>();
                for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                    when.conditions.put(e.getKey(), e.getValue().getAsString());
                }
            }
            // Precompute pipe-split tables once so the render-time match loop stays allocation-free
            when.precomputeAllowed();
            return when;
        }
    }

    /**
     * Custom deserializer for Variant to eliminate reflection mapping.
     */
    public static class VariantDeserializer implements JsonDeserializer<Variant> {
        @Override
        public Variant deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context)
                throws JsonParseException {
            if (!json.isJsonObject()) {
                throw new JsonParseException("Variant must be a JSON object");
            }
            JsonObject obj = json.getAsJsonObject();
            Variant variant = new Variant();

            variant.model = obj.has("model") ? obj.get("model").getAsString() : null;
            variant.y = obj.has("y") ? obj.get("y").getAsFloat() : 0;
            variant.x = obj.has("x") ? obj.get("x").getAsFloat() : 0;
            variant.z = obj.has("z") ? obj.get("z").getAsFloat() : 0;
            variant.uvlock = obj.has("uvlock") && obj.get("uvlock").getAsBoolean();
            variant.weight = obj.has("weight") ? obj.get("weight").getAsInt() : 1;

            // Preserve raw JSON for compat-layer extension field access
            variant.rawJson = obj;

            return variant;
        }
    }
}
