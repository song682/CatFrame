package decok.dfcdvadstf.catframe.model.state.block;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The repaired, read-only form of a parsed blockstate file — the single truth every bake and every
 * dependency walk reads.
 * <p>
 * The parsed {@link BlockstateJson} is mutable and shared: one file can back several blocks (redirect
 * targets, {@code state_mapping} references), each with its own typed property domain. Repairing such
 * a file in place therefore cannot be correct — a key invalid for one owner would be rewritten for
 * all of them, and an owner reached later would either skip validation (identity dedup) or inherit
 * another owner's repair. This view removes the whole class of problems: repair runs on a copy, and
 * the copy is immutable once built, so no consumer can observe a half-repaired file and no consumer
 * can capture an object that repair later replaces.
 *
 * @see BlockstateRepair
 */
public final class BlockstateView {

    @Nullable
    private final Map<String, BlockstateJson.VariantEntry> variants;
    @Nullable
    private final List<BlockstateJson.MultipartCase> multipart;
    /** Lazily computed: whether weighted arrays make the selection position-dependent. */
    @Nullable
    private Boolean positionDependentSelection;

    BlockstateView(@Nullable Map<String, BlockstateJson.VariantEntry> variants,
                   @Nullable List<BlockstateJson.MultipartCase> multipart) {
        this.variants = variants;
        this.multipart = multipart;
    }

    /**
     * Whether the file declared a {@code variants} table (an empty table still counts: it renders
     * {@code builtin/missing}, exactly as the parsed file's presence test did).
     *
     * @return true when a variants table was declared
     */
    public boolean hasVariants() {
        return variants != null;
    }

    /**
     * Whether the file declared a {@code multipart} list (an empty list still counts: it renders
     * nothing, but it is still a multipart file, not a file without a layout).
     *
     * @return true when a multipart list was declared
     */
    public boolean hasMultipart() {
        return multipart != null;
    }

    /**
     * @return the repaired variants table (never mutated after construction), or null
     */
    @Nullable
    public Map<String, BlockstateJson.VariantEntry> variants() {
        return variants;
    }

    /**
     * @return the repaired multipart case list (never mutated after construction), or null
     */
    @Nullable
    public List<BlockstateJson.MultipartCase> multipart() {
        return multipart;
    }

    /**
     * Variants-lane lookup by key.
     *
     * @param key the variant key
     * @return the entry, or null when absent
     */
    @Nullable
    public BlockstateJson.VariantEntry variant(String key) {
        return variants == null ? null : variants.get(key);
    }

    /**
     * Walk every model path this view references, in declaration order — variants first, then the
     * multipart {@code apply} entries, exactly like {@link BlockstateJson#forEachModelPath}.
     *
     * @param modelPathConsumer invoked once per non-null model path
     */
    public void forEachModelPath(Consumer<String> modelPathConsumer) {
        if (variants != null) {
            for (BlockstateJson.VariantEntry entry : variants.values()) {
                BlockstateJson.forEachEntryModelPath(entry, modelPathConsumer);
            }
        }
        if (multipart != null) {
            for (BlockstateJson.MultipartCase mpc : multipart) {
                if (mpc.apply != null) {
                    BlockstateJson.forEachEntryModelPath(mpc.apply, modelPathConsumer);
                }
            }
        }
    }

    /**
     * Whether any weighted variant array can pick a different entry per position.
     * <p>
     * Such a target must not be memoised by state alone: the position seed is part of the result.
     * Arrays whose weights sum to one always resolve to the same entry and stay memo-eligible.
     *
     * @return true when a state-keyed memo would be wrong for this file
     */
    public boolean hasPositionDependentSelection() {
        Boolean cached = positionDependentSelection;
        if (cached != null) return cached;
        boolean dependent = false;
        if (variants != null) {
            for (BlockstateJson.VariantEntry entry : variants.values()) {
                if (isWeightedArray(entry)) {
                    dependent = true;
                    break;
                }
            }
        }
        if (!dependent && multipart != null) {
            for (BlockstateJson.MultipartCase mpc : multipart) {
                if (isWeightedArray(mpc.apply)) {
                    dependent = true;
                    break;
                }
            }
        }
        positionDependentSelection = dependent;
        return dependent;
    }

    private static boolean isWeightedArray(@Nullable BlockstateJson.VariantEntry entry) {
        if (entry == null || !entry.isArray()) return false;
        int totalWeight = 0;
        for (BlockstateJson.Variant v : entry.list) {
            totalWeight += Math.max(v.weight, 1);
        }
        return totalWeight > 1;
    }
}
