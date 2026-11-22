package decok.dfcdvadstf.catframe.model.state;

import decok.dfcdvadstf.catframe.core.Direction;
import decok.dfcdvadstf.catframe.model.core.baking.AtlasGuard;
import decok.dfcdvadstf.catframe.model.core.baking.BakingContext;
import decok.dfcdvadstf.catframe.model.core.baking.JsonModelBake.BakedQuad;
import decok.dfcdvadstf.catframe.model.core.baking.ModelBaker;
import decok.dfcdvadstf.catframe.model.state.block.StateProviderBlockModel;
import decok.dfcdvadstf.catframe.model.state.property.Property;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Multipart selector. Mirrors 26.1.2's multipart condition matching mechanism.
 * <p>
 * Encapsulates the selection logic that maps a property mapping to a matching Variant list.
 * Based on the {@link BlockstateJson.MultipartCase} list and the current block properties,
 * it returns all {@link BlockstateJson.Variant} entries whose conditions match.
 * <p>
 * Results are cached (keyed by the property mapping), returning in O(1) while the properties stay unchanged.
 *
 * <p>The currently scattered independent multipart merging logic
 * ({@link StateProviderBlockModel},
 *  VMM PublicRenderAPI) will all delegate here.
 */
public class MultipartSelector {

    private final List<BlockstateJson.MultipartCase> cases;

    /**
     * Selection result cache. key = property mapping (immutable copy), value = matching Variant list.
     */
    private final Map<Map<String, String>, List<BlockstateJson.Variant>> cache = new HashMap<>();

    /**
     * @param cases the multipart condition list (from {@link BlockstateJson#multipart})
     */
    public MultipartSelector(List<BlockstateJson.MultipartCase> cases) {
        this.cases = cases;
    }

    // ==================== Selection entry points ====================

    /**
     * Selects all matching Variants based on the property mapping.
     * Results are cached (returned in O(1) on a cache hit).
     *
     * @param properties the block property mapping (key = property name, value = string representation of the property value)
     * @return the matching Variant list, possibly empty
     */
    public List<BlockstateJson.Variant> select(Map<String, String> properties) {
        if (properties == null) properties = Collections.emptyMap();

        // Use an immutable key for the cache lookup
        Map<String, String> cacheKey = properties.isEmpty()
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new HashMap<>(properties));

        List<BlockstateJson.Variant> cached = cache.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        List<BlockstateJson.Variant> result = new ArrayList<>();
        for (BlockstateJson.MultipartCase mpc : cases) {
            // Resolve variant from VariantEntry (use seed 0 for deterministic cached selection)
            BlockstateJson.Variant v = selectVariant(mpc, properties, 0);
            if (v != null) {
                result.add(v);
            }
        }

        cache.put(cacheKey, Collections.unmodifiableList(result));
        return result;
    }

    // ==================== Shared merging collectors (single source of truth) ====================

    /**
     * Position-derived seed used by every blockstate path for weighted-variant selection.
     * Mirrors the vanilla block-position hash layout and must stay identical across all
     * callers, otherwise the resolved variant of a weighted {@code VariantEntry} would
     * differ per render path.
     */
    public static int positionSeed(int x, int y, int z) {
        return x * 3129871 ^ z * 116129781 ^ y;
    }

    /**
     * Evaluate a single multipart case: condition match, then variant resolution.
     *
     * @return the variant to apply, or {@code null} when the case does not apply or
     *         carries no resolvable model
     */
    @Nullable
    private static BlockstateJson.Variant selectVariant(BlockstateJson.MultipartCase mpc,
                                                        Map<String, String> props, int seed) {
        if (mpc.when != null && !mpc.when.matches(props)) return null;
        if (mpc.apply == null) return null;
        BlockstateJson.Variant v = mpc.apply.getVariant(seed);
        return (v != null && v.model != null) ? v : null;
    }

    /**
     * Flat merge: collect every matching case into a single general-quad list.
     * <p>
     * Used by the plain multipart paths (world render dispatch and the non-connection
     * {@code ResidentStateModel} lane). Sub-parts are taken from the central bake cache
     * without an atlas gate, and empty sub-parts are dropped, so the merged result may be
     * empty when no case produced geometry — callers treat {@link BlockStateModelPart#isEmpty()}
     * as "nothing to render".
     *
     * @param cases the multipart condition list (never null)
     * @param props property mapping for condition matching, null treated as empty
     * @param seed  position seed for weighted variant selection
     * @return merged part, {@link BlockStateModelPart#empty()} when nothing matched
     */
    public static BlockStateModelPart mergeFlat(List<BlockstateJson.MultipartCase> cases,
                                                @Nullable Map<String, String> props, int seed) {
        return mergeFlat(cases, props, seed, ModelBaker.DEFAULT_CONTEXT);
    }

    /**
     * Flat merge through an explicit baking context.
     * <p>
     * Added for the unbaked layer: {@code MultipartUnbaked} must resolve its leaves through the
     * context it was baked with, while keeping this single merge implementation so the resident
     * lane and the unbaked lane cannot diverge.
     *
     * @param cases   the multipart condition list (never null)
     * @param props   property mapping for condition matching, null treated as empty
     * @param seed    position seed for weighted variant selection
     * @param context the baking context supplying the leaf parts
     * @return merged part, {@link BlockStateModelPart#empty()} when nothing matched
     */
    public static BlockStateModelPart mergeFlat(List<BlockstateJson.MultipartCase> cases,
                                                @Nullable Map<String, String> props, int seed,
                                                BakingContext context) {
        Map<String, String> matchProps = (props != null) ? props : Collections.<String, String>emptyMap();
        List<BakedQuad> allQuads = new ArrayList<>();
        for (BlockstateJson.MultipartCase mpc : cases) {
            BlockstateJson.Variant v = selectVariant(mpc, matchProps, seed);
            if (v == null) continue;
            // [C1] Resolve through the bake cache (thread-safe + lazy bake)
            BlockStateModelPart bakedPart = context.bakeModel(v.model, v.x, v.y, v.z, v.uvlock);
            if (bakedPart != null && !bakedPart.isEmpty()) {
                allQuads.addAll(bakedPart.getAllQuads());
            }
        }
        if (allQuads.isEmpty()) return BlockStateModelPart.empty();
        return BlockStateModelPart.fromQuads(allQuads);
    }

    /**
     * Face-preserving merge: keep per-{@link Direction} bucketing instead of flattening,
     * and route each sub-part through the atlas gate.
     * <p>
     * Used by the connection/pane multipart paths ({@link StateProviderBlockModel} and the
     * connection lane of {@code ResidentStateModel}), where the face map must survive the
     * merge so that cullfaces and per-direction still render like the vanilla pane/fence model.
     *
     * @param cases the multipart condition list (never null)
     * @param props property mapping for condition matching, null treated as empty
     * @param seed  position seed for weighted variant selection
     * @return merged part, {@link BlockStateModelPart#empty()} when nothing matched
     */
    public static BlockStateModelPart mergeByFace(List<BlockstateJson.MultipartCase> cases,
                                                  @Nullable Map<String, String> props, int seed) {
        return mergeByFace(cases, props, seed, ModelBaker.DEFAULT_CONTEXT);
    }

    /**
     * Face-preserving merge through an explicit baking context (see
     * {@link #mergeFlat(List, Map, int, BakingContext)} for why the context is a parameter).
     *
     * @param cases   the multipart condition list (never null)
     * @param props   property mapping for condition matching, null treated as empty
     * @param seed    position seed for weighted variant selection
     * @param context the baking context supplying the leaf parts
     * @return merged part, {@link BlockStateModelPart#empty()} when nothing matched
     */
    public static BlockStateModelPart mergeByFace(List<BlockstateJson.MultipartCase> cases,
                                                  @Nullable Map<String, String> props, int seed,
                                                  BakingContext context) {
        Map<String, String> matchProps = (props != null) ? props : Collections.<String, String>emptyMap();
        Map<Direction, List<BakedQuad>> mergedFace = new EnumMap<>(Direction.class);
        List<BakedQuad> mergedGeneral = new ArrayList<>();

        for (BlockstateJson.MultipartCase mpc : cases) {
            BlockstateJson.Variant v = selectVariant(mpc, matchProps, seed);
            if (v == null) continue;
            // Route through the context's bake cache so rotations take effect; the atlas gate
            // still applies per part, so missingno replacement is unchanged.
            BlockStateModelPart part = AtlasGuard.gate(
                    context.bakeModel(v.model, v.x, v.y, v.z, v.uvlock), v.model);
            if (part == null) continue;
            for (Direction dir : Direction.values()) {
                mergedFace.computeIfAbsent(dir, k -> new ArrayList<>())
                        .addAll(part.getQuads(dir));
            }
            mergedGeneral.addAll(part.getGeneralQuads());
        }

        if (mergedGeneral.isEmpty() && mergedFace.isEmpty()) return BlockStateModelPart.empty();
        return BlockStateModelPart.fromFaceMap(mergedFace, mergedGeneral);
    }

    /**
     * Selects all matching Variants based on a {@link BlockState}.
     * Converts the CatBlockState into a property mapping and delegates to {@link #select(Map)}.
     *
     * @param state the CatBlockState instance
     * @return the matching Variant list, possibly empty
     */
    public List<BlockstateJson.Variant> select(BlockState state) {
        if (state == null) return Collections.emptyList();

        Map<String, String> propMap = buildPropertyMap(state);
        return select(propMap);
    }

    // ==================== Cache management ====================

    /**
     * Clears all cached selection results. Should be called on resource reload.
     */
    public void clearCache() {
        cache.clear();
    }

    // ==================== Helper methods ====================

    /**
     * Converts a CatBlockState into a Map used for multipart condition matching.
     */
    private static Map<String, String> buildPropertyMap(BlockState state) {
        BlockStateDefinition<?> def = state.getDefinition();
        if (def == null) return Collections.emptyMap();

        Property<?>[] properties = def.getProperties();
        if (properties.length == 0) return Collections.emptyMap();

        Map<String, String> result = new LinkedHashMap<>();
        for (Property<?> prop : properties) {
            result.put(prop.getName(), state.getValue(prop).toString());
        }
        return result;
    }
}
